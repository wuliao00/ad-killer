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
    /** Reference contrast below the match threshold can never yield a similar candidate (see compare). */
    private static final double NO_MATCH_CONTRAST=10.0;
    private static final double[][] COS=cosines();
    private final byte[] gray;
    private final long hash;
    private final double contrast,edge;
    private final int width,height;
    private RoiTemplate(byte[] gray,long hash,double contrast,double edge,int width,int height){
        this.gray=gray;this.hash=hash;this.contrast=contrast;this.edge=edge;this.width=width;this.height=height;
    }
    /** Anonymous observations of an EXISTING budget clock read, never another clock or authority.
     * REFUSED_CHECK measures the gap since the last accepted check (or constructor baseline), not
     * thread suspension, GC, a phase duration, or time exclusively spent computing. Negative is unknown.
     * LAST_ACCEPTED/START deliberately do not pretend to measure a later read/capacity failure. */
    public static final class Checkpoint {
        public enum Basis { START, LAST_ACCEPTED, REFUSED_CHECK }
        public final Basis basis;
        public final long observedElapsedNanos,gapSinceAcceptedNanos;
        public final int chargedOperations,requestedOperations;
        private Checkpoint(Basis basis,long elapsed,long gap,int charged,int requested){
            this.basis=basis;observedElapsedNanos=elapsed;gapSinceAcceptedNanos=gap;
            chargedOperations=charged;requestedOperations=requested;
        }
        public String diagnostic(){
            return "checkpoint="+basis+" observedElapsedNs="+observedElapsedNanos+" gapSinceAcceptedNs="+gapSinceAcceptedNanos
                    +" chargedOps="+chargedOperations+" requestedOps="+requestedOperations;
        }
    }
    /** One budget spans sampling, descriptors and all candidates, including injected pixel reads. */
    public static final class Budget {
        private final LongSupplier clock;
        private final long started,timeout;
        private final int initialOperations;
        private int remaining;
        private long previous;
        public Budget(int operations,long timeoutNanos){this(operations,timeoutNanos,System::nanoTime);}
        public Budget(int operations,long timeoutNanos,LongSupplier clock){
            if(operations<1 || operations>2000000 || timeoutNanos<1 || timeoutNanos>150000000L || clock==null)throw new IllegalArgumentException("Invalid image budget");
            this.clock=clock;started=previous=clock.getAsLong();timeout=timeoutNanos;initialOperations=remaining=operations;
        }
        void tick(int operations){
            long now=clock.getAsLong();
            if(Thread.currentThread().isInterrupted())throw exhausted(Failure.INTERRUPTED,now,operations);
            if(now<previous || now-started<0)throw exhausted(Failure.CLOCK,now,operations);
            if(now-started>=timeout)throw exhausted(Failure.TIME,now,operations);
            if(operations<1 || remaining<operations)throw exhausted(Failure.OPERATIONS,now,operations);
            remaining-=operations;previous=now;
        }
        // Invoked only AFTER the original rejection condition. No extra clock reads, successful-tick
        // bookkeeping, retained samples, or changes to the budget's remaining/previous state.
        private Exhausted exhausted(Failure reason,long now,int requested){
            long elapsed=now-started,gap=now-previous;
            boolean valid=now>=previous && elapsed>=0 && gap>=0;
            return new Exhausted(reason,new Checkpoint(Checkpoint.Basis.REFUSED_CHECK,valid?elapsed:-1,valid?gap:-1,
                    initialOperations-remaining,requested));
        }
        Checkpoint checkpoint(){
            return new Checkpoint(remaining==initialOperations?Checkpoint.Basis.START:Checkpoint.Basis.LAST_ACCEPTED,
                    previous-started,-1,initialOperations-remaining,0);
        }
    }
    private static final class Exhausted extends RuntimeException {
        final Failure reason;
        final Checkpoint checkpoint;
        Exhausted(Failure reason,Checkpoint checkpoint){this.reason=reason;this.checkpoint=checkpoint;}
    }
    static Checkpoint checkpointOf(RuntimeException failure,Budget budget){
        return failure instanceof Exhausted?((Exhausted)failure).checkpoint:budget==null?null:budget.checkpoint();
    }
    static Failure failureOf(RuntimeException failure){
        return failure instanceof Exhausted?((Exhausted)failure).reason:Failure.READ;
    }
    private static Result failed(RuntimeException failure){
        return new Result(Status.INCOMPLETE,Collections.emptyList(),failureOf(failure));
    }
    public static Result analyze(Pixels pixels,Roi reference,List<Roi> candidates,Budget budget){
        try{
            RoiTemplate captured=capture(pixels,reference,budget);
            // A reference whose contrast is below the match threshold (compare's similar rule requires
            // contrast>=10) can never produce a similar candidate, so the per-candidate capture+compare
            // loop would only spend budget to produce zero matches. Skip it and return the equivalent
            // empty COMPLETE result. Candidate validation still runs through compare when not skipped.
            if(candidates!=null && candidates.size()<=MAX_ROIS && captured.contrast<NO_MATCH_CONTRAST)
                return new Result(Status.COMPLETE,Collections.emptyList());
            return captured.compare(pixels,candidates,budget);
        }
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
    public static RoiTemplate capture(Pixels pixels,Roi roi,Budget budget){ return capture(pixels,roi,budget,true); }
    private static RoiTemplate capture(Pixels pixels,Roi roi,Budget budget,boolean withHash){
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
        double contrast=Math.sqrt(Math.max(0,squares/gray.length-Math.pow(sum/gray.length,2))),edge=edges/(2*SIDE*(SIDE-1));
        if(!withHash)return new RoiTemplate(gray,0L,contrast,edge,roi.right-roi.left,roi.bottom-roi.top);
        long hash=hash(gray,budget);budget.tick(1);
        return new RoiTemplate(gray,hash,contrast,edge,roi.right-roi.left,roi.bottom-roi.top);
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
                // Cheap gate first: a candidate whose contrast/edge/aspect alone already fails the
                // match rule can never be similar. Sampling is still done exactly as before; only
                // the DCT hash and the dense mean/edge loop are skipped for such a candidate.
                RoiTemplate other=capture(pixels,rois.get(i),budget,false);double mean=0,edgeError=0;
                double aspect=Math.abs((double)width/height/((double)other.width/other.height)-1);
                if(!(contrast>=10 && other.contrast>=10 && edge>=3 && other.edge>=3 && aspect<=0.08)){
                    scores.add(new Score(i,-1,0,0,false));
                    continue;
                }
                other=new RoiTemplate(other.gray,hash(other.gray,budget),other.contrast,other.edge,other.width,other.height);
                budget.tick(1);
                for(int y=0;y<SIDE;y++)for(int x=0;x<SIDE;x++){
                    budget.tick(1);int n=y*SIDE+x,a=gray[n]&255,b=other.gray[n]&255;mean+=Math.abs(a-b);
                    if(x>0)edgeError+=Math.abs((a-(gray[n-1]&255))-(b-(other.gray[n-1]&255)));
                    if(y>0)edgeError+=Math.abs((a-(gray[n-SIDE]&255))-(b-(other.gray[n-SIDE]&255)));
                }
                mean/=gray.length;edgeError/=2*SIDE*(SIDE-1);
                int distance=Long.bitCount(hash^other.hash);
                // Uniform/low-detail regions and substantial aspect changes never count as a match.
                boolean similar=distance<=6 && mean<=12 && edgeError<=16;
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
