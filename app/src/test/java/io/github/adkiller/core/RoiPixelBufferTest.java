package io.github.adkiller.core;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Constant-clock functional/per-source-call tests, not emulator latency or scheduling claims. */
public final class RoiPixelBufferTest {
    private static final class Image implements RoiPixelBuffer.Source {
        final int width,height;final int[] data;int calls,transferred;int maxRows;
        RoiTemplate.Roi allowed;
        Image(int width,int height){this.width=width;this.height=height;data=new int[width*height];Arrays.fill(data,0xff808080);}
        public void read(int[] destination,int left,int top,int width,int height){
            assertTrue(left>=allowed.left && top>=allowed.top && left+width<=allowed.right && top+height<=allowed.bottom);
            calls++;transferred+=width*height;maxRows=Math.max(maxRows,height);
            for(int y=0;y<height;y++)System.arraycopy(data,(top+y)*this.width+left,destination,y*width,width);
        }
        RoiPixelBuffer buffer(RoiTemplate.Roi roi){allowed=roi;return new RoiPixelBuffer(width,height,this,()->true,new RoiTemplate.Budget(1000000,150000000L,()->0L));}
    }
    private RoiTemplate.Budget budget(){return new RoiTemplate.Budget(1000000,150000000L,()->0L);}
    private void same(RoiComponents.Result a,RoiComponents.Result b){
        assertEquals(a.failure,b.failure);assertEquals(a.sampledWidth,b.sampledWidth);assertEquals(a.sampledHeight,b.sampledHeight);
        assertEquals(a.darkCount,b.darkCount);assertEquals(a.lightCount,b.lightCount);
        assertEquals(a.foregroundCells,b.foregroundCells);assertEquals(a.largestCells,b.largestCells);
    }
    private RoiTemplate.Pixels direct(Image image){return new RoiTemplate.Pixels(){
        public int width(){return image.width;}public int height(){return image.height;}
        public int argb(int x,int y){return image.data[y*image.width+x];}
    };}
    private void refused(Runnable action){try{action.run();fail("Private pixel source should refuse");}catch(IllegalStateException|IllegalArgumentException expected){}}
    @Test public void actual150By60FixtureUsesOneRectangularReadWithoutExtraRows(){
        Image image=new Image(256,100);RoiTemplate.Roi roi=new RoiTemplate.Roi(50,10,200,70);
        for(int y=10;y<70;y++)for(int x=50;x<200;x++)image.data[y*256+x]=x<125?0xff000000:0xffffffff;
        RoiPixelBuffer pixels=image.buffer(roi);
        RoiComponents.Result result=RoiComponents.analyze(pixels,roi,pixels.budget);
        assertTrue(result.complete());assertEquals(64,result.sampledWidth);assertEquals(60,result.sampledHeight);
        assertEquals(1,result.darkCount);assertEquals(1,result.lightCount);assertEquals(3840,result.foregroundCells);assertEquals(1920,result.largestCells);
        assertEquals(1,image.calls);assertEquals(1,pixels.sourceReads());assertEquals(9000,image.transferred);assertEquals(9000,pixels.bufferedPixels());
        // Independent reconstruction of the previous source-row cache makes the reduction explicit.
        int[] oldReads={0},oldY={-1};RoiTemplate.Pixels old=new RoiTemplate.Pixels(){
            public int width(){return image.width;}public int height(){return image.height;}
            public int argb(int x,int y){if(y!=oldY[0]){oldReads[0]++;oldY[0]=y;}return image.data[y*256+x];}
        };
        RoiComponents.Result baseline=RoiComponents.analyze(old,roi,budget());same(result,baseline);assertEquals(60,oldReads[0]);
        assertEquals(baseline.checkpoint.chargedOperations+9001,result.checkpoint.chargedOperations);
    }
    @Test public void limitsChooseRowFallbackWithoutAllocatingOrReadingWholeLargeRoi(){
        for(int[] shape:new int[][]{{256,64},{257,64},{1,65},{512,96},{2,4096}}){
            Image image=new Image(shape[0],shape[1]);RoiTemplate.Roi roi=new RoiTemplate.Roi(0,0,image.width,image.height);
            RoiPixelBuffer pixels=image.buffer(roi);RoiComponents.Result result=RoiComponents.analyze(pixels,roi,pixels.budget);assertTrue(result.complete());
            boolean bulk=image.height<=64 && (long)image.width*image.height<=16384;
            assertEquals(bulk?1:Math.min(64,image.height),image.calls);
            assertEquals(bulk?image.width*image.height:image.width,pixels.bufferedPixels());
            assertTrue(pixels.bufferedPixels()<=16384);assertEquals(bulk?image.height:1,image.maxRows);
            assertEquals(image.width*Math.min(64,image.height),image.transferred);
        }
    }
    @Test public void seededRgbAlphaOffsetAndResamplingAgreeWithDirectSource(){
        Random random=new Random(1648460);
        for(int trial=0;trial<100;trial++){
            Image image=new Image(3+random.nextInt(300),3+random.nextInt(140));
            for(int i=0;i<image.data.length;i++)image.data[i]=0xff000000|random.nextInt(0x1000000);
            if(trial%7==0)Arrays.fill(image.data,0x00ffffff);
            int left=random.nextInt(image.width-1),top=random.nextInt(image.height-1);
            RoiTemplate.Roi roi=new RoiTemplate.Roi(left,top,left+1+random.nextInt(image.width-left),top+1+random.nextInt(image.height-top));
            RoiPixelBuffer pixels=image.buffer(roi);
            RoiComponents.Result baseline=RoiComponents.analyze(direct(image),roi,budget());
            RoiComponents.Result actual=RoiComponents.analyze(pixels,roi,pixels.budget);same(baseline,actual);
            assertEquals(baseline.checkpoint.chargedOperations+image.transferred+image.calls,actual.checkpoint.chargedOperations);
            assertTrue(pixels.bufferedPixels()<=16384);
        }
    }
    @Test public void everyCoordinateKeepsExactSourceArgbAndNeverInterpolates(){
        Image image=new Image(200,90);RoiTemplate.Roi roi=new RoiTemplate.Roi(31,13,181,73);
        for(int i=0;i<image.data.length;i++)image.data[i]=i*719;
        RoiPixelBuffer pixels=image.buffer(roi);pixels.prepare(roi);
        for(int y=roi.bottom-1;y>=roi.top;y--)for(int x=roi.right-1;x>=roi.left;x--)assertEquals(image.data[y*200+x],pixels.argb(x,y));
        assertEquals(1,image.calls);
    }
    @Test public void rowFallbackHandlesNonSequentialRowsAndOnlySelectedColumns(){
        Image image=new Image(600,130);RoiTemplate.Roi roi=new RoiTemplate.Roi(70,20,590,120);RoiPixelBuffer pixels=image.buffer(roi);pixels.prepare(roi);
        for(int y:new int[]{20,119,20,21}){
            assertEquals(0xff808080,pixels.argb(70,y));assertEquals(0xff808080,pixels.argb(589,y));
        }
        assertEquals(4,image.calls);assertEquals(4*520,image.transferred);assertEquals(520,pixels.bufferedPixels());
    }
    @Test public void prepareAnotherValidRoiInvalidatesCachedDataEvenWhenSameRow(){
        Image image=new Image(50,30);RoiTemplate.Roi first=new RoiTemplate.Roi(1,1,10,10),second=new RoiTemplate.Roi(20,1,40,10);
        RoiPixelBuffer pixels=image.buffer(first);pixels.prepare(first);assertEquals(0xff808080,pixels.argb(1,1));
        image.allowed=second;image.data[1*50+20]=0xff123456;pixels.prepare(second);assertEquals(0xff123456,pixels.argb(20,1));
        assertEquals(2,image.calls);assertEquals(180,pixels.bufferedPixels());
    }
    @Test public void invalidPrepareCannotFallBackToPreviouslyCachedRoi(){
        for(RoiTemplate.Roi bad:Arrays.asList(null,new RoiTemplate.Roi(-1,0,1,1),new RoiTemplate.Roi(0,0,11,10),new RoiTemplate.Roi(1,1,1,2))){
            Image image=new Image(10,10);RoiTemplate.Roi roi=new RoiTemplate.Roi(0,0,10,10);RoiPixelBuffer pixels=image.buffer(roi);
            pixels.prepare(roi);pixels.argb(0,0);refused(()->pixels.prepare(bad));assertEquals(0,pixels.bufferedPixels());
            refused(()->pixels.argb(0,0));refused(()->pixels.prepare(roi));assertEquals(1,image.calls);
        }
    }
    @Test public void outsideOrUnpreparedReadIsTerminalAndDoesNotReadSource(){
        Image image=new Image(10,10);RoiTemplate.Roi roi=new RoiTemplate.Roi(2,2,8,8);
        RoiPixelBuffer unprepared=image.buffer(roi);refused(()->unprepared.argb(2,2));assertEquals(0,image.calls);
        for(int[] at:new int[][]{{1,2},{2,1},{8,2},{2,8}}){RoiPixelBuffer pixels=image.buffer(roi);pixels.prepare(roi);
            refused(()->pixels.argb(at[0],at[1]));refused(()->pixels.argb(2,2));assertEquals(0,pixels.bufferedPixels());}
        assertEquals(0,image.calls);
    }
    @Test public void revocationDuringNativeReadDiscardsEvenFullyWrittenBuffer(){
        boolean[] current={true};int[] reads={0};RoiTemplate.Roi roi=new RoiTemplate.Roi(0,0,8,6);
        RoiPixelBuffer pixels=new RoiPixelBuffer(8,6,(destination,l,t,w,h)->{reads[0]++;Arrays.fill(destination,0xff000000);current[0]=false;},()->current[0],budget());
        pixels.prepare(roi);refused(()->pixels.argb(0,0));assertEquals(1,reads[0]);assertEquals(0,pixels.bufferedPixels());
        current[0]=true;refused(()->pixels.argb(0,0));refused(()->pixels.prepare(roi));
    }
    @Test public void cacheHitsStillCheckRevocationAndInterruptionOnEachSourceRow(){
        for(boolean interrupt:new boolean[]{false,true}){
            Image image=new Image(8,6);RoiTemplate.Roi roi=new RoiTemplate.Roi(0,0,8,6);image.allowed=roi;boolean[] current={true};
            RoiPixelBuffer pixels=new RoiPixelBuffer(8,6,image,()->current[0],budget());pixels.prepare(roi);pixels.argb(0,0);
            if(interrupt)Thread.currentThread().interrupt();else current[0]=false;
            try{refused(()->pixels.argb(0,1));assertEquals(1,image.calls);assertEquals(0,pixels.bufferedPixels());
                if(interrupt)assertTrue(Thread.currentThread().isInterrupted());}
            finally{Thread.interrupted();}
        }
    }
    @Test public void sourceFailureCannotExposePartiallyOverwrittenOrOldRows(){
        int[] calls={0};RoiTemplate.Roi roi=new RoiTemplate.Roi(0,0,8,65);
        RoiPixelBuffer pixels=new RoiPixelBuffer(8,65,(destination,l,t,w,h)->{
            Arrays.fill(destination,0xff000000);if(++calls[0]==2)throw new IllegalStateException("read failed");
        },()->true,budget());
        pixels.prepare(roi);pixels.argb(0,0);refused(()->pixels.argb(0,1));refused(()->pixels.argb(0,0));
        assertEquals(2,calls[0]);assertEquals(0,pixels.bufferedPixels());
    }
    @Test public void invalidDimensionsAndExpiredGenerationRefuseWithoutSourceReads(){
        for(int[] size:new int[][]{{0,1},{1,0},{8193,1},{4000,4000}})
            refused(()->new RoiPixelBuffer(size[0],size[1],(d,l,t,w,h)->fail("unexpected source read"),()->true,budget()));
        refused(()->new RoiPixelBuffer(1,1,null,()->true,budget()));refused(()->new RoiPixelBuffer(1,1,(d,l,t,w,h)->{},null,budget()));
        RoiPixelBuffer expired=new RoiPixelBuffer(1,1,(d,l,t,w,h)->fail("unexpected source read"),()->false,budget());
        refused(()->expired.prepare(new RoiTemplate.Roi(0,0,1,1)));assertEquals(0,expired.sourceReads());
    }
    @Test public void nativeReadTimeStillCountsTowardTheOriginalUnrenewedDeadline(){
        long[] now={0};RoiTemplate.Roi roi=new RoiTemplate.Roi(0,0,8,6);
        RoiTemplate.Budget budget=new RoiTemplate.Budget(1000000,150000000L,()->now[0]);
        RoiPixelBuffer pixels=new RoiPixelBuffer(8,6,(destination,l,t,w,h)->{Arrays.fill(destination,0xff000000);now[0]=150000000L;},()->true,budget);
        RoiComponents.Result report=RoiComponents.analyze(pixels,roi,budget);
        assertEquals(RoiComponents.Failure.TIME,report.failure);assertFalse(report.complete());assertEquals(1,pixels.sourceReads());
        assertEquals(0,report.sampledWidth+report.sampledHeight+report.darkCount+report.lightCount+report.foregroundCells+report.largestCells);
    }
    @Test public void exhaustedBudgetRefusesBeforeAnyNativeReadAndDoesNotRenew(){
        Image image=new Image(8,6);RoiTemplate.Roi roi=new RoiTemplate.Roi(0,0,8,6);image.allowed=roi;
        RoiTemplate.Budget budget=new RoiTemplate.Budget(2,150000000L,()->0L);
        RoiPixelBuffer pixels=new RoiPixelBuffer(8,6,image,()->true,budget);
        RoiComponents.Result report=RoiComponents.analyze(pixels,roi,budget);
        assertEquals(RoiComponents.Failure.OPERATIONS,report.failure);assertEquals(0,image.calls);
        assertEquals(2,report.checkpoint.chargedOperations);
    }
    @Test public void nativeTransferIsPrechargedAndPostReadCheckCanStillRefuse(){
        // After the equal row-tick merge, the first source read occurs after validate, prepare and
        // the full 2*width row charge, so 65 ops must refuse before the transfer and 66 ops must
        // allow the transfer and then refuse its post-read check. Total charge remains unchanged.
        for(int operations:new int[]{65,66}){
            Image image=new Image(8,6);RoiTemplate.Roi roi=new RoiTemplate.Roi(0,0,8,6);image.allowed=roi;
            RoiTemplate.Budget budget=new RoiTemplate.Budget(operations,150000000L,()->0L);
            RoiPixelBuffer pixels=new RoiPixelBuffer(8,6,image,()->true,budget);
            RoiComponents.Result report=RoiComponents.analyze(pixels,roi,budget);
            assertEquals(RoiComponents.Failure.OPERATIONS,report.failure);
            assertEquals(operations==65?0:1,image.calls);
            assertEquals(operations==65?2+2*8:operations,report.checkpoint.chargedOperations);
            assertEquals(0,report.sampledWidth+report.sampledHeight+report.darkCount+report.lightCount+report.foregroundCells+report.largestCells);
            assertEquals(0,pixels.bufferedPixels());
        }
        refused(()->new RoiPixelBuffer(1,1,(d,l,t,w,h)->{},()->true,null));
    }
}
