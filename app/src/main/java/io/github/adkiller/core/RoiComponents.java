package io.github.adkiller.core;

/** Bounded four-connected luminance components. Descriptive only: never an ad/icon classifier. */
public final class RoiComponents {
    private static final int SIDE=64,MAX_COMPONENTS=256,DELTA=24,MIN_AREA=3;
    public enum Stage { VALIDATE, PREPARE, SAMPLE, THRESHOLD, COMPONENTS, COMPLETE }
    public enum Failure { NONE, READ, OPERATIONS, TIME, CLOCK, INTERRUPTED, CAPACITY }
    /** Counts refer to the sampled grid, NOT screen pixels. No boxes or action coordinates escape. */
    public static final class Result {
        public final Failure failure;
        public final RoiTemplate.Checkpoint checkpoint;
        public final Stage stage;
        public final int sampledWidth,sampledHeight,darkCount,lightCount,foregroundCells,largestCells;
        private Result(Failure failure,Stage stage,int width,int height,int dark,int light,int foreground,int largest,RoiTemplate.Checkpoint checkpoint){
            this.failure=failure;this.stage=stage;this.checkpoint=checkpoint;sampledWidth=width;sampledHeight=height;darkCount=dark;lightCount=light;
            foregroundCells=foreground;largestCells=largest;
        }
        public boolean complete(){return failure==Failure.NONE;}
    }
    private RoiComponents(){}
    private static final class Capacity extends RuntimeException {}
    private static Result failed(Failure failure,Stage stage,RoiTemplate.Checkpoint checkpoint){return new Result(failure,stage,0,0,0,0,0,0,checkpoint);}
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
            // One row-batched clock check still covers the whole sampling row, but the original
            // two ticks (row start and row end) charged identical logical work. Merge them into one
            // tick(2*width): same total charge, same row-granular deadline observation, half the
            // clock reads. Thresholding keeps its own row-granular check. No budget is widened.
            for(int y=0;y<height;y++){
                budget.tick(2*width);
                int sy=roi.top+(int)((2L*y+1)*(roi.bottom-roi.top)/(2*height));
                for(int x=0;x<width;x++){
                    int sx=roi.left+(int)((2L*x+1)*(roi.right-roi.left)/(2*width));
                    int argb=pixels.argb(sx,sy);
                    if((argb>>>24)!=255)throw new IllegalArgumentException("Transparent component ROI");
                    int value=(77*((argb>>>16)&255)+150*((argb>>>8)&255)+29*(argb&255)+128)>>8;
                    gray[y*width+x]=(byte)value;sum+=value;
                }
            }
            stage=Stage.THRESHOLD;double mean=(double)sum/size;
            for(int i=0;i<size;i++){
                if(i%width==0)budget.tick(width);
                int value=gray[i]&255;
                labels[i]=(byte)(value<=mean-DELTA?1:value>=mean+DELTA?2:0);
            }
            // Trim fully-empty side columns so the component scan only covers columns that carry a
            // foreground cell. Pure bounded-work reduction: no pixel is re-read, no threshold, polarity
            // or component result changes; the reported sampledWidth reflects the trimmed grid.
            budget.tick(1);
            if(width>1){
                int minCol=width,maxCol=-1;
                for(int x=0;x<width;x++){
                    boolean used=false;
                    for(int y=0;y<height && !used;y++)if(labels[y*width+x]!=0)used=true;
                    if(used){if(x<minCol)minCol=x;if(x>maxCol)maxCol=x;}
                }
                if(maxCol>=minCol && maxCol-minCol+1<width){
                    int tight=maxCol-minCol+1;byte[] tightLabels=new byte[height*tight];
                    for(int y=0;y<height;y++)for(int x=0;x<tight;x++)tightLabels[y*tight+x]=labels[y*width+minCol+x];
                    labels=tightLabels;width=tight;size=height*width;
                }
            }
            stage=Stage.COMPONENTS;int components=0,dark=0,light=0,foreground=0,largest=0;
            for(int start=0;start<size;start++){
                if(start%width==0)budget.tick(width);
                byte polarity=labels[start];if(polarity==0)continue;
                if(++components>MAX_COMPONENTS)throw new Capacity();
                int head=0,tail=1,area=claim(start,polarity,width,labels,queue,0,budget);
                while(head<tail){
                    budget.tick(1);int span=queue[head++],left=span>>>12,right=span&4095;
                    // A span is one already-cleared horizontal run. Only adjacent rows connect;
                    // claiming clears the entire run before enqueue, so cells are never queued twice.
                    for(int direction=-1;direction<=1;direction+=2){
                        int from=left+direction*width,to=right+direction*width;
                        if(from<0 || to>=size)continue;
                        budget.tick(width);
                        for(int at=from;at<=to;){
                            if(labels[at]!=polarity){at++;continue;}
                            area+=claim(at,polarity,width,labels,queue,tail,budget);
                            at=(queue[tail++]&4095)+1;
                        }
                    }
                }
                if(area>=MIN_AREA){
                    if(polarity==1)dark++;else light++;
                    foreground+=area;largest=Math.max(largest,area);
                }
            }
            budget.tick(1);return new Result(Failure.NONE,Stage.COMPLETE,width,height,dark,light,foreground,largest,budget.checkpoint());
        }catch(RuntimeException unavailable){
            return failed(unavailable instanceof Capacity?Failure.CAPACITY:Failure.valueOf(RoiTemplate.failureOf(unavailable).name()),stage,RoiTemplate.checkpointOf(unavailable,budget));
        }
    }
    /** Max 64 cells per row. Precharge both directional scans, fill and queue bookkeeping. */
    private static int claim(int at,byte polarity,int width,byte[] labels,int[] queue,int slot,RoiTemplate.Budget budget){
        budget.tick(3*width+1);
        if(slot>=queue.length)throw new Capacity();
        int left=at,right=at,start=at/width*width,end=start+width;
        while(left>start && labels[left-1]==polarity)left--;
        while(right+1<end && labels[right+1]==polarity)right++;
        java.util.Arrays.fill(labels,left,right+1,(byte)0);
        // Indices are <=4095 on the fixed 64x64 grid; one int encodes both inclusive endpoints.
        queue[slot]=(left<<12)|right;
        return right-left+1;
    }
}
