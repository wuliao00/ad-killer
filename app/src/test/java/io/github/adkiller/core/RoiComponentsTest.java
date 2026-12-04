package io.github.adkiller.core;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class RoiComponentsTest {
    private static final class Image implements RoiTemplate.Pixels {
        final int w,h;final int[] data;int reads,prepares;
        Image(int w,int h){this.w=w;this.h=h;data=new int[w*h];Arrays.fill(data,0xff808080);}
        public int width(){return w;}public int height(){return h;}
        public void prepare(RoiTemplate.Roi roi){prepares++;}
        public int argb(int x,int y){reads++;return data[y*w+x];}
        void put(int x,int y,int gray){data[y*w+x]=0xff000000|gray*0x010101;}
    }
    private RoiTemplate.Budget budget(){return new RoiTemplate.Budget(1000000,150000000L,()->0L);}
    private RoiComponents.Result analyze(Image image){return RoiComponents.analyze(image,new RoiTemplate.Roi(0,0,image.w,image.h),budget());}
    private Image blocks(){
        Image image=new Image(8,6);
        for(int y=1;y<3;y++)for(int x=1;x<3;x++)image.put(x,y,0);
        for(int y=3;y<5;y++)for(int x=5;x<7;x++)image.put(x,y,255);
        return image;
    }
    private void failed(RoiComponents.Result result,RoiComponents.Failure reason){
        assertFalse(result.complete());assertEquals(reason,result.failure);
        assertEquals(0,result.sampledWidth+result.sampledHeight+result.darkCount+result.lightCount+result.foregroundCells+result.largestCells);
    }
    @Test public void twoPolaritiesAndSampleAreasAreDeterministic(){
        Image image=blocks();RoiComponents.Result result=analyze(image);
        assertTrue(result.complete());assertEquals(8,result.sampledWidth);assertEquals(6,result.sampledHeight);
        assertEquals(1,result.darkCount);assertEquals(1,result.lightCount);assertEquals(8,result.foregroundCells);assertEquals(4,result.largestCells);
        assertEquals(48,image.reads);assertEquals(1,image.prepares);
    }
    @Test public void diagonalTouchDoesNotJoinFourConnectedRegions(){
        Image image=new Image(10,10);
        for(int i=1;i<=3;i++)image.put(i,1,0);
        for(int i=4;i<=6;i++)image.put(i,2,0);
        RoiComponents.Result result=analyze(image);assertTrue(result.complete());
        assertEquals(2,result.darkCount);assertEquals(0,result.lightCount);assertEquals(6,result.foregroundCells);assertEquals(3,result.largestCells);
    }
    @Test public void isolatedNoiseAndUniformRegionsDoNotCount(){
        Image image=new Image(10,10);image.put(1,1,0);image.put(2,1,0);image.put(8,8,255);
        RoiComponents.Result result=analyze(image);assertTrue(result.complete());assertEquals(0,result.foregroundCells);
        for(int gray:new int[]{0,128,255}){
            Arrays.fill(image.data,0xff000000|gray*0x010101);result=analyze(image);
            assertTrue(result.complete());assertEquals(0,result.darkCount+result.lightCount+result.largestCells);
        }
    }
    @Test public void thresholdIsInclusiveAndNotATextOrIconClassifier(){
        for(int delta:new int[]{23,24}){
            Image image=new Image(4,2);
            for(int y=0;y<2;y++)for(int x=0;x<4;x++)image.put(x,y,x<2?128-delta:128+delta);
            RoiComponents.Result result=analyze(image);assertTrue(result.complete());
            assertEquals(delta==24?2:0,result.darkCount+result.lightCount);
            assertEquals(delta==24?8:0,result.foregroundCells);
        }
    }
    @Test public void componentLimitIncludesDiscardedNoiseAndLeaksNoPartialCounts(){
        Image image=new Image(64,64);
        for(int y=0;y<64;y++)for(int x=0;x<64;x++)image.put(x,y,(x+y)%2==0?0:255);
        failed(analyze(image),RoiComponents.Failure.CAPACITY);
    }
    @Test public void downsampleAndOffsetNeverReadOutsideValidatedRoi(){
        final int[] reads={0},prepared={0};
        RoiTemplate.Pixels image=new RoiTemplate.Pixels(){
            public int width(){return 256;}public int height(){return 100;}
            public void prepare(RoiTemplate.Roi roi){assertEquals(10,roi.left);prepared[0]++;}
            public int argb(int x,int y){assertTrue(x>=10 && x<210 && y>=20 && y<25);reads[0]++;return 0xff808080;}
        };
        RoiComponents.Result result=RoiComponents.analyze(image,new RoiTemplate.Roi(10,20,210,25),budget());
        assertTrue(result.complete());assertEquals(64,result.sampledWidth);assertEquals(5,result.sampledHeight);
        assertEquals(320,reads[0]);assertEquals(1,prepared[0]);
    }
    @Test public void invalidOrOversizedImagesRejectBeforePreparingOrReading(){
        Image image=new Image(4,4);
        for(RoiTemplate.Roi roi:new RoiTemplate.Roi[]{null,new RoiTemplate.Roi(-1,0,4,4),new RoiTemplate.Roi(0,0,5,4),new RoiTemplate.Roi(0,0,0,1),new RoiTemplate.Roi(0,0,Integer.MAX_VALUE,4)})
            failed(RoiComponents.analyze(image,roi,budget()),RoiComponents.Failure.READ);
        assertEquals(0,image.reads+image.prepares);
        for(int[] size:new int[][]{{0,1},{8193,1},{4000,4000}}){
            RoiTemplate.Pixels oversized=new RoiTemplate.Pixels(){public int width(){return size[0];}public int height(){return size[1];}
                public void prepare(RoiTemplate.Roi roi){throw new AssertionError();}public int argb(int x,int y){throw new AssertionError();}};
            failed(RoiComponents.analyze(oversized,new RoiTemplate.Roi(0,0,1,1),budget()),RoiComponents.Failure.READ);
        }
    }
    @Test public void transparentAndReadFailureReturnNoPartialCounts(){
        Image image=blocks();image.data[47]=0;failed(analyze(image),RoiComponents.Failure.READ);
        RoiTemplate.Pixels unreadable=new RoiTemplate.Pixels(){public int width(){return 8;}public int height(){return 6;}
            public int argb(int x,int y){if(x==7 && y==5)throw new IllegalStateException();return 0xff000000;}};
        failed(RoiComponents.analyze(unreadable,new RoiTemplate.Roi(0,0,8,6),budget()),RoiComponents.Failure.READ);
    }
    @Test public void operationTimeClockAndInterruptionAreDistinctRefusals(){
        Image image=blocks();RoiTemplate.Roi roi=new RoiTemplate.Roi(0,0,8,6);
        // Sampling (2+96 operations) succeeds; thresholding is interrupted, no partial output.
        failed(RoiComponents.analyze(image,roi,new RoiTemplate.Budget(100,150000000L,()->0L)),RoiComponents.Failure.OPERATIONS);
        long[] now={0};failed(RoiComponents.analyze(image,roi,new RoiTemplate.Budget(1000000,25,()->now[0]++)),RoiComponents.Failure.TIME);
        long[] backwards={100};failed(RoiComponents.analyze(image,roi,new RoiTemplate.Budget(1000000,100,()->backwards[0]--)),RoiComponents.Failure.CLOCK);
        Thread.currentThread().interrupt();
        try{failed(analyze(image),RoiComponents.Failure.INTERRUPTED);}finally{Thread.interrupted();}
    }
    @Test public void sourceMutationCannotChangeCompletedNumericReport(){
        Image image=blocks();RoiComponents.Result result=analyze(image);Arrays.fill(image.data,0xff808080);
        assertEquals(8,result.foregroundCells);assertEquals(0,analyze(image).foregroundCells);
    }
    @Test public void bothPolaritiesUseOneCallerOwnedBudget(){
        Image image=blocks();RoiTemplate.Budget shared=budget();
        assertTrue(RoiComponents.analyze(image,new RoiTemplate.Roi(0,0,8,6),shared).complete());
        // Consume the same object rather than secretly renewing a per-phase allowance.
        shared.tick(990000);
        Image big=new Image(64,64);failed(RoiComponents.analyze(big,new RoiTemplate.Roi(0,0,64,64),shared),RoiComponents.Failure.OPERATIONS);
    }
    @Test public void spanFloodMatchesIndependentCellBfsAcrossSeededMasks(){
        java.util.Random random=new java.util.Random(61544);
        for(int sample=0;sample<240;sample++){
            int width=1+random.nextInt(32),height=1+random.nextInt(24);Image image=new Image(width,height);
            for(int i=0;i<image.data.length;i++){
                int value=new int[]{0,48,128,208,255}[random.nextInt(5)];image.data[i]=0xff000000|value*0x010101;
            }
            int[] expected=cellBfs(image);RoiComponents.Result actual=analyze(image);
            if(expected[0]>256){failed(actual,RoiComponents.Failure.CAPACITY);continue;}
            assertTrue("sample="+sample+" failure="+actual.failure,actual.complete());
            assertEquals(expected[1],actual.darkCount);assertEquals(expected[2],actual.lightCount);
            assertEquals(expected[3],actual.foregroundCells);assertEquals(expected[4],actual.largestCells);
        }
    }
    /** Independent per-cell BFS oracle, deliberately not the production span algorithm. */
    private int[] cellBfs(Image image){
        int n=image.w*image.h,total=0;for(int argb:image.data)total+=argb&255;
        double mean=(double)total/n;int[] labels=new int[n],queue=new int[n],counts=new int[5];
        for(int i=0;i<n;i++){int value=image.data[i]&255;labels[i]=value<=mean-24?1:value>=mean+24?2:0;}
        for(int start=0;start<n;start++){
            int polarity=labels[start];if(polarity==0)continue;counts[0]++;
            int head=0,tail=1;queue[0]=start;labels[start]=0;
            while(head<tail){
                int at=queue[head++],x=at%image.w,y=at/image.w;
                int[] neighbors={x>0?at-1:-1,x+1<image.w?at+1:-1,y>0?at-image.w:-1,y+1<image.h?at+image.w:-1};
                for(int other:neighbors)if(other>=0 && labels[other]==polarity){labels[other]=0;queue[tail++]=other;}
            }
            if(tail>=3){counts[polarity]++;counts[3]+=tail;counts[4]=Math.max(counts[4],tail);}
        }
        return counts;
    }

}
