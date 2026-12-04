package io.github.adkiller.core;

/** Bounded four-connected luminance components. Descriptive only: never an ad/icon classifier. */
public final class RoiComponents {
    private static final int SIDE=64,MAX_COMPONENTS=256,DELTA=24,MIN_AREA=3;
    public enum Stage { VALIDATE, PREPARE, SAMPLE, THRESHOLD, COMPONENTS, COMPLETE }
    public enum Failure { NONE, READ, OPERATIONS, TIME, CLOCK, INTERRUPTED, CAPACITY }
    /** Counts refer to the sampled grid, NOT screen pixels. No boxes or action coordinates escape. */
    public static final class Result {
        public final Failure failure;
        public final Stage stage;
        public final int sampledWidth,sampledHeight,darkCount,lightCount,foregroundCells,largestCells;
        private Result(Failure failure,Stage stage,int width,int height,int dark,int light,int foreground,int largest){
            this.failure=failure;this.stage=stage;sampledWidth=width;sampledHeight=height;darkCount=dark;lightCount=light;
            foregroundCells=foreground;largestCells=largest;
        }
        public boolean complete(){return failure==Failure.NONE;}
    }
    private RoiComponents(){}
    private static final class Capacity extends RuntimeException {}
    private static Result failed(Failure failure,Stage stage){return new Result(failure,stage,0,0,0,0,0,0);}
    /** One caller-owned budget covers pixel reads, thresholding and both polarities, without retry. */
    public static Result analyze(RoiTemplate.Pixels pixels,RoiTemplate.Roi roi,RoiTemplate.Budget budget){
        Stage stage=Stage.VALIDATE;
        try{
            if(pixels==null || roi==null || budget==null || pixels.width()<1 || pixels.height()<1
                    || pixels.width()>8192 || pixels.height()>8192 || (long)pixels.width()*pixels.height()>8000000
                    || roi.left<0 || roi.top<0 || roi.right<=roi.left || roi.bottom<=roi.top
                    || roi.right>pixels.width() || roi.bottom>pixels.height())throw new IllegalArgumentException("Invalid component ROI");
            budget.tick(1);stage=Stage.PREPARE;pixels.prepare(roi);budget.tick(1);stage=Stage.SAMPLE;
            int width=Math.min(SIDE,roi.right-roi.left),height=Math.min(SIDE,roi.bottom-roi.top),size=width*height;
            byte[] gray=new byte[size],labels=new byte[size];int[] queue=new int[size];int sum=0;
            // Clock checks are row-batched (at most 64 reads), but every read is charged.
            for(int y=0;y<height;y++){
                budget.tick(width);
                for(int x=0;x<width;x++){
                    int sx=roi.left+(int)((2L*x+1)*(roi.right-roi.left)/(2*width));
                    int sy=roi.top+(int)((2L*y+1)*(roi.bottom-roi.top)/(2*height));
                    int argb=pixels.argb(sx,sy);
                    if((argb>>>24)!=255)throw new IllegalArgumentException("Transparent component ROI");
                    int value=(77*((argb>>>16)&255)+150*((argb>>>8)&255)+29*(argb&255)+128)>>8;
                    gray[y*width+x]=(byte)value;sum+=value;
                }
                budget.tick(width);
            }
            stage=Stage.THRESHOLD;double mean=(double)sum/size;
            for(int i=0;i<size;i++){
                if(i%width==0)budget.tick(width);
                int value=gray[i]&255;
                labels[i]=(byte)(value<=mean-DELTA?1:value>=mean+DELTA?2:0);
            }
            stage=Stage.COMPONENTS;int components=0,dark=0,light=0,foreground=0,largest=0;
            for(int start=0;start<size;start++){
                if(start%width==0)budget.tick(width);
                byte polarity=labels[start];if(polarity==0)continue;
                if(++components>MAX_COMPONENTS)throw new Capacity();
                int head=0,tail=1;queue[0]=start;labels[start]=0;
                while(head<tail){
                    // At most 32 pure-Java expansions between clock/interrupt checks. Charge
                    // all 32 cells and 128 possible neighbors up front, even for a short batch.
                    budget.tick(160);
                    for(int batch=0;batch<32 && head<tail;batch++){
                        int at=queue[head++],x=at%width,y=at/width;
                        // Mark on enqueue: a cell occupies at most one queue slot.
                        if(x>0)tail=enqueue(at-1,polarity,labels,queue,tail);
                        if(x+1<width)tail=enqueue(at+1,polarity,labels,queue,tail);
                        if(y>0)tail=enqueue(at-width,polarity,labels,queue,tail);
                        if(y+1<height)tail=enqueue(at+width,polarity,labels,queue,tail);
                    }
                }
                if(tail>=MIN_AREA){
                    if(polarity==1)dark++;else light++;
                    foreground+=tail;largest=Math.max(largest,tail);
                }
            }
            budget.tick(1);return new Result(Failure.NONE,Stage.COMPLETE,width,height,dark,light,foreground,largest);
        }catch(RuntimeException unavailable){
            return failed(unavailable instanceof Capacity?Failure.CAPACITY:Failure.valueOf(RoiTemplate.failureOf(unavailable).name()),stage);
        }
    }
    private static int enqueue(int at,byte polarity,byte[] labels,int[] queue,int tail){
        if(labels[at]==polarity){labels[at]=0;queue[tail++]=at;}
        return tail;
    }
}
