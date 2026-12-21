package io.github.adkiller.core;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/**
 * JVM-only work accounting for the reference descriptor path. It compares the previous
 * row-at-a-time adapter with the RoiPixelBuffer batch reader on identical synthetic frames.
 * Counts are native source-read calls and transferred pixels, NOT device latency or battery use.
 */
public final class ReferenceBatchReadBenchmarkTest {
    /** Large enough that every reference/candidate ROI lies inside the frame (RoiTemplate rejects others). */
    private static final int FRAME_W=1080,FRAME_H=2800;
    /** Frame plus native-read counters; each read() models one Bitmap.getPixels call. */
    private static final class Frame implements RoiPixelBuffer.Source {
        final int width,height;final int[] data;int calls,transferred;
        Frame(int width,int height,long seed){
            this.width=width;this.height=height;data=new int[width*height];
            Random random=new Random(seed);
            for(int i=0;i<data.length;i++)data[i]=0xff000000|random.nextInt(0x1000000);
        }
        @Override public void read(int[] destination,int left,int top,int w,int h){
            calls++;transferred+=w*h;
            for(int y=0;y<h;y++)System.arraycopy(data,(top+y)*width+left,destination,y*w,w);
        }
    }
    /** Reconstruction of the previous LearningVisual.pixels(): one native read per changed sampled row. */
    private static final class LegacyRowPixels implements RoiTemplate.Pixels {
        final Frame frame;int[] row;int left,lastY=-1;
        LegacyRowPixels(Frame frame){this.frame=frame;}
        public int width(){return frame.width;}
        public int height(){return frame.height;}
        public void prepare(RoiTemplate.Roi roi){left=roi.left;row=new int[roi.right-roi.left];lastY=-1;}
        public int argb(int x,int y){
            if(y!=lastY){frame.read(row,left,y,row.length,1);lastY=y;}
            return row[x-left];
        }
    }
    private static RoiTemplate.Budget budget(){return new RoiTemplate.Budget(2000000,150000000L,()->0L);}
    private static void copy(Frame source,Frame target,RoiTemplate.Roi from,int toLeft,int toTop){
        for(int y=from.top;y<from.bottom;y++)for(int x=from.left;x<from.right;x++)
            target.data[(toTop+y-from.top)*target.width+toLeft+x-from.left]=source.data[y*source.width+x];
    }
    private static void assertSameResult(RoiTemplate.Result a,RoiTemplate.Result b){
        assertEquals(a.status,b.status);assertEquals(a.failure,b.failure);assertEquals(a.similarCount,b.similarCount);
        assertEquals(a.scores.size(),b.scores.size());
        for(int i=0;i<a.scores.size();i++){
            assertEquals(a.scores.get(i).similar,b.scores.get(i).similar);
            assertEquals(a.scores.get(i).hashDistance,b.scores.get(i).hashDistance);
            assertEquals(a.scores.get(i).meanError,b.scores.get(i).meanError,0.0);
        }
    }
    @Test public void batchReaderMatchesLegacyResultsAndReducesNativeCalls(){
        int[][] shapes={{150,60},{300,40},{120,20},{600,700},{1000,1200}};
        StringBuilder report=new StringBuilder("scenario frame roi legacyCalls batchCalls legacyPixels batchPixels\n");
        for(int[] shape:shapes){
            int w=shape[0],h=shape[1];
            Frame frame=new Frame(FRAME_W,FRAME_H,424242L+w*31+h);
            RoiTemplate.Roi reference=new RoiTemplate.Roi(10,300,10+w,300+h);
            // Place near-copies of the reference so the candidate path does real comparison work.
            RoiTemplate.Roi second=new RoiTemplate.Roi(20,900,20+w,900+h);
            RoiTemplate.Roi decoy=new RoiTemplate.Roi(40,1500,40+w,1500+h);
            copy(frame,frame,reference,20,900);
            List<RoiTemplate.Roi> candidates=Arrays.asList(second,decoy);

            Frame legacyFrame=new Frame(FRAME_W,FRAME_H,0L);System.arraycopy(frame.data,0,legacyFrame.data,0,frame.data.length);
            RoiTemplate.Result legacy=RoiTemplate.analyze(new LegacyRowPixels(legacyFrame),reference,candidates,budget());

            Frame batchFrame=new Frame(FRAME_W,FRAME_H,0L);System.arraycopy(frame.data,0,batchFrame.data,0,frame.data.length);
            RoiPixelBuffer buffer=new RoiPixelBuffer(batchFrame.width,batchFrame.height,batchFrame,()->true,budget());
            RoiTemplate.Result batch=RoiTemplate.analyze(buffer,reference,candidates,buffer.budget);

            assertSameResult(legacy,batch);
            assertEquals(RoiTemplate.Status.COMPLETE,batch.status);
            assertTrue(batchFrame.calls<=legacyFrame.calls);
            boolean bulk=h<=RoiPixelBuffer.MAX_BULK_ROWS && (long)w*h<=RoiPixelBuffer.MAX_BULK_PIXELS;
            if(bulk && h>=32)assertTrue("small ROI should use one bulk read",batchFrame.calls<legacyFrame.calls);
            report.append(String.format(Locale.ROOT,"reference %dx%d %dx%d %d %d %d %d%n",FRAME_W,FRAME_H,w,h,
                    legacyFrame.calls,batchFrame.calls,legacyFrame.transferred,batchFrame.transferred));
        }
        System.out.print(report);
    }
    @Test public void fullWidthCandidatesStayWithinSharedBudgetOnTypicalPhone(){
        Frame frame=new Frame(1080,2400,7L);
        RoiTemplate.Roi reference=new RoiTemplate.Roi(0,0,1080,40);
        List<RoiTemplate.Roi> candidates=new ArrayList<>();
        for(int i=0;i<32;i++)candidates.add(new RoiTemplate.Roi(0,50+i*2,1080,50+i*2+40));
        RoiPixelBuffer buffer=new RoiPixelBuffer(frame.width,frame.height,frame,()->true,budget());
        RoiTemplate.Result result=RoiTemplate.analyze(buffer,reference,candidates,buffer.budget);
        assertEquals("worst-case learned candidate set must complete on a 1080-wide frame",RoiTemplate.Status.COMPLETE,result.status);
        assertEquals(RoiTemplate.Failure.NONE,result.failure);
    }
}
