package io.github.adkiller.core;

import java.util.*;
import java.util.function.LongSupplier;

/** Recognition-only bounded local image descriptor. A visual match never grants action permission. */
public final class RoiTemplate {
    public interface Pixels {
        int width(); int height(); int argb(int x,int y);
        /** Optional bounded row-read setup; called only after the full ROI was validated. */
        default void prepare(Roi roi){}
    }
    public static final class Roi {
        public final int left,top,right,bottom;
        public Roi(int left,int top,int right,int bottom){this.left=left;this.top=top;this.right=right;this.bottom=bottom;}
        private boolean valid(Pixels pixels){return left>=0 && top>=0 && right>left && bottom>top && right<=pixels.width() && bottom<=pixels.height();}
    }
    public enum Status { COMPLETE, INCOMPLETE }
    public enum Failure { NONE, READ, OPERATIONS, TIME, CLOCK, INTERRUPTED }
    public static final class Score {
        public final int index,hashDistance;
        public final double meanError,edgeError;
        public final boolean similar;
        private Score(int index,int distance,double mean,double edge,boolean similar){
            this.index=index;hashDistance=distance;meanError=mean;edgeError=edge;this.similar=similar;
        }
    }
    public static final class Result {
        public final Status status;
        public final List<Score> scores;
        public final int similarCount;
        public final Failure failure;
        private Result(Status status,List<Score> scores){this(status,scores,Failure.NONE);}
        private Result(Status status,List<Score> scores,Failure failure){
            this.failure=failure;this.status=status;this.scores=Collections.unmodifiableList(new ArrayList<>(scores));
            int count=0;for(Score score:scores)if(score.similar)count++;similarCount=count;
        }
    }
    private static final int SIDE=32,MAX_ROIS=32;
    private static final double[][] COS=cosines();
    private final byte[] gray;
    private final long hash;
    private final double contrast,edge;
    private final int width,height;
    private RoiTemplate(byte[] gray,long hash,double contrast,double edge,int width,int height){
        this.gray=gray;this.hash=hash;this.contrast=contrast;this.edge=edge;this.width=width;this.height=height;
    }
    /** One budget spans sampling, descriptors and all candidates, including injected pixel reads. */
    public static final class Budget {
        private final LongSupplier clock;
        private final long started,timeout;
        private int remaining;
        private long previous;
        public Budget(int operations,long timeoutNanos){this(operations,timeoutNanos,System::nanoTime);}
        public Budget(int operations,long timeoutNanos,LongSupplier clock){
            if(operations<1 || operations>2000000 || timeoutNanos<1 || timeoutNanos>150000000L || clock==null)throw new IllegalArgumentException("Invalid image budget");
            this.clock=clock;started=previous=clock.getAsLong();timeout=timeoutNanos;remaining=operations;
        }
        void tick(int operations){
            long now=clock.getAsLong();
            if(Thread.currentThread().isInterrupted())throw new Exhausted(Failure.INTERRUPTED);
            if(now<previous || now-started<0)throw new Exhausted(Failure.CLOCK);
            if(now-started>=timeout)throw new Exhausted(Failure.TIME);
            if(operations<1 || remaining<operations)throw new Exhausted(Failure.OPERATIONS);
            remaining-=operations;previous=now;
        }
    }
    private static final class Exhausted extends RuntimeException {
        final Failure reason;
        Exhausted(Failure reason){this.reason=reason;}
    }
    static Failure failureOf(RuntimeException failure){
        return failure instanceof Exhausted?((Exhausted)failure).reason:Failure.READ;
    }
    private static Result failed(RuntimeException failure){
        return new Result(Status.INCOMPLETE,Collections.emptyList(),failureOf(failure));
    }
    public static Result analyze(Pixels pixels,Roi reference,List<Roi> candidates,Budget budget){
        try{return capture(pixels,reference,budget).compare(pixels,candidates,budget);}
        catch(RuntimeException unavailable){return failed(unavailable);}
    }
    public static final class Extraction {
        public final RoiTemplate template;
        public final Failure failure;
        private Extraction(RoiTemplate template,Failure failure){this.template=template;this.failure=failure;}
    }
    public static Extraction extract(Pixels pixels,Roi roi,Budget budget){
        try{return new Extraction(capture(pixels,roi,budget),Failure.NONE);}
        catch(RuntimeException unavailable){return new Extraction(null,failed(unavailable).failure);}
    }
    public static RoiTemplate capture(Pixels pixels,Roi roi,Budget budget){
        if(pixels==null || roi==null || budget==null || pixels.width()<1 || pixels.height()<1
                || pixels.width()>8192 || pixels.height()>8192 || (long)pixels.width()*pixels.height()>8000000 || !roi.valid(pixels))
            throw new IllegalArgumentException("Invalid image ROI");
        budget.tick(1);pixels.prepare(roi);budget.tick(1);
        byte[] gray=new byte[SIDE*SIDE];double sum=0,squares=0,edges=0;
        for(int y=0;y<SIDE;y++)for(int x=0;x<SIDE;x++){
            budget.tick(1);
            int sx=roi.left+(int)((2L*x+1)*(roi.right-roi.left)/(2*SIDE));
            int sy=roi.top+(int)((2L*y+1)*(roi.bottom-roi.top)/(2*SIDE));
            int argb=pixels.argb(sx,sy);budget.tick(1);
            if((argb>>>24)!=255)throw new IllegalArgumentException("Transparent image ROI");
            int value=(77*((argb>>>16)&255)+150*((argb>>>8)&255)+29*(argb&255)+128)>>8;
            gray[y*SIDE+x]=(byte)value;sum+=value;squares+=(double)value*value;
            if(x>0)edges+=Math.abs(value-(gray[y*SIDE+x-1]&255));
            if(y>0)edges+=Math.abs(value-(gray[(y-1)*SIDE+x]&255));
        }
        long hash=hash(gray,budget);budget.tick(1);
        return new RoiTemplate(gray,hash,Math.sqrt(Math.max(0,squares/gray.length-Math.pow(sum/gray.length,2))),edges/(2*SIDE*(SIDE-1)),roi.right-roi.left,roi.bottom-roi.top);
    }
    /** Invalid/read-failed/exhausted comparisons return NO partial hits, especially for exclusions. */
    public Result compare(Pixels pixels,List<Roi> candidates,Budget budget){
        if(candidates==null || candidates.size()>MAX_ROIS || budget==null)throw new IllegalArgumentException("Invalid image candidate budget");
        List<Roi> rois=new ArrayList<>(candidates);
        if(rois.size()>MAX_ROIS)throw new IllegalArgumentException("Invalid image candidate budget");
        List<Score> scores=new ArrayList<>();
        try{
            budget.tick(1);
            if(pixels==null || pixels.width()<1 || pixels.height()<1 || pixels.width()>8192 || pixels.height()>8192
                    || (long)pixels.width()*pixels.height()>8000000)throw new IllegalArgumentException("Invalid comparison image");
            for(int i=0;i<rois.size();i++){
                RoiTemplate other=capture(pixels,rois.get(i),budget);double mean=0,edgeError=0;
                for(int y=0;y<SIDE;y++)for(int x=0;x<SIDE;x++){
                    budget.tick(1);int n=y*SIDE+x,a=gray[n]&255,b=other.gray[n]&255;mean+=Math.abs(a-b);
                    if(x>0)edgeError+=Math.abs((a-(gray[n-1]&255))-(b-(other.gray[n-1]&255)));
                    if(y>0)edgeError+=Math.abs((a-(gray[n-SIDE]&255))-(b-(other.gray[n-SIDE]&255)));
                }
                mean/=gray.length;edgeError/=2*SIDE*(SIDE-1);
                int distance=Long.bitCount(hash^other.hash);
                double aspect=Math.abs((double)width/height/((double)other.width/other.height)-1);
                // Uniform/low-detail regions and substantial aspect changes never count as a match.
                boolean similar=contrast>=10 && other.contrast>=10 && edge>=3 && other.edge>=3
                        && aspect<=0.08 && distance<=6 && mean<=12 && edgeError<=16;
                scores.add(new Score(i,distance,mean,edgeError,similar));
            }
            budget.tick(1);return new Result(Status.COMPLETE,scores);
        }catch(RuntimeException unreadable){return failed(unreadable);}
    }
    private static long hash(byte[] pixels,Budget budget){
        double[][] rows=new double[SIDE][8];double[] values=new double[63];int at=0;
        for(int y=0;y<SIDE;y++)for(int u=0;u<8;u++){
            budget.tick(SIDE);double value=0;for(int x=0;x<SIDE;x++)value+=(pixels[y*SIDE+x]&255)*COS[u][x];rows[y][u]=value;
        }
        for(int v=0;v<8;v++)for(int u=0;u<8;u++){
            if(u==0 && v==0)continue;
            budget.tick(SIDE);double value=0;for(int y=0;y<SIDE;y++)value+=rows[y][u]*COS[v][y];values[at++]=value;
        }
        double[] sorted=values.clone();Arrays.sort(sorted);double median=sorted[31];long result=0;
        for(int i=0;i<values.length;i++)if(values[i]>median)result|=1L<<i;
        return result;
    }
    private static double[][] cosines(){
        double[][] result=new double[8][SIDE];for(int u=0;u<8;u++)for(int x=0;x<SIDE;x++)result[u][x]=Math.cos(Math.PI*(2*x+1)*u/(2*SIDE))*(u==0?Math.sqrt(0.5):1);return result;
    }
}
