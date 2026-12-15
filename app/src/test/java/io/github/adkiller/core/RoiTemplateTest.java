package io.github.adkiller.core;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public final class RoiTemplateTest {
    private static final class Image implements RoiTemplate.Pixels {
        final int width,height;final int[] data;
        Image(int w,int h){width=w;height=h;data=new int[w*h];Arrays.fill(data,0xff808080);}
        public int width(){return width;}public int height(){return height;}public int argb(int x,int y){return data[y*width+x];}
        void pattern(int left,int top,int scale){
            for(int y=0;y<32*scale;y++)for(int x=0;x<32*scale;x++){
                int px=x/scale,py=y/scale,v=(px*47+py*89+px*py*13)&255;data[(top+y)*width+left+x]=0xff000000|v*0x010101;
            }
        }
    }
    private RoiTemplate.Budget budget(){return new RoiTemplate.Budget(1000000,150000000L,()->0L);}
    private final RoiTemplate.Roi roi=new RoiTemplate.Roi(0,0,32,32);
    private Image reference(){Image image=new Image(32,32);image.pattern(0,0,1);return image;}
    private RoiTemplate template(){return RoiTemplate.capture(reference(),roi,budget());}
    @Test public void identicalIndependentFrameMatchesWithZeroErrors(){
        RoiTemplate.Result result=template().compare(reference(),Collections.singletonList(roi),budget());
        assertEquals(RoiTemplate.Status.COMPLETE,result.status);assertEquals(1,result.similarCount);
        assertEquals(0,result.scores.get(0).hashDistance);assertEquals(0,result.scores.get(0).meanError,0);assertEquals(0,result.scores.get(0).edgeError,0);
    }
    @Test public void resizedSameAspectPatchMatchesAndSubstantialAspectChangeDoesNot(){
        Image scaled=new Image(64,64);scaled.pattern(0,0,2);
        assertEquals(1,template().compare(scaled,Collections.singletonList(new RoiTemplate.Roi(0,0,64,64)),budget()).similarCount);
        Image stretched=new Image(32,64),original=reference();
        for(int y=0;y<64;y++)for(int x=0;x<32;x++)stretched.data[y*32+x]=original.argb(x,y/2);
        assertEquals(0,template().compare(stretched,Collections.singletonList(new RoiTemplate.Roi(0,0,32,64)),budget()).similarCount);
    }
    @Test public void changedContentBrightnessOrEdgesDoesNotBecomeAnIdenticalMatch(){
        Image opposite=reference();for(int i=0;i<opposite.data.length;i++)opposite.data[i]=0xff000000|((255-(opposite.data[i]&255))*0x010101);
        assertEquals(0,template().compare(opposite,Collections.singletonList(roi),budget()).similarCount);
        Image brighter=reference();for(int i=0;i<brighter.data.length;i++)brighter.data[i]=0xff000000|(Math.min(255,(brighter.data[i]&255)+40)*0x010101);
        RoiTemplate.Result report=template().compare(brighter,Collections.singletonList(roi),budget());
        assertEquals(RoiTemplate.Status.COMPLETE,report.status);assertEquals(0,report.similarCount);assertTrue(report.scores.get(0).meanError>12);
    }
    @Test public void uniformOrLowContrastPatchesNeverMatchEvenThemselves(){
        Image blank=new Image(32,32);RoiTemplate flat=RoiTemplate.capture(blank,roi,budget());
        assertEquals(0,flat.compare(blank,Collections.singletonList(roi),budget()).similarCount);
        Image low=reference();for(int i=0;i<low.data.length;i++)low.data[i]=0xff000000|((127+(low.data[i]&1))*0x010101);
        assertEquals(0,RoiTemplate.capture(low,roi,budget()).compare(low,Collections.singletonList(roi),budget()).similarCount);
    }
    @Test public void multipleMatchesRemainAmbiguousAndResultIsImmutable(){
        Image image=new Image(96,32);image.pattern(0,0,1);image.pattern(64,0,1);
        List<RoiTemplate.Roi> candidates=new ArrayList<>(Arrays.asList(roi,new RoiTemplate.Roi(32,0,64,32),new RoiTemplate.Roi(64,0,96,32)));
        RoiTemplate.Result report=template().compare(image,candidates,budget());candidates.clear();
        assertEquals(3,report.scores.size());assertEquals(2,report.similarCount);assertEquals(2,report.scores.get(2).index);
        try{report.scores.clear();fail();}catch(UnsupportedOperationException expected){}
    }
    @Test public void descriptorDoesNotRetainSourcePixels(){
        Image image=reference();RoiTemplate snapshot=RoiTemplate.capture(image,roi,budget());Arrays.fill(image.data,0xff000000);
        assertEquals(1,snapshot.compare(reference(),Collections.singletonList(roi),budget()).similarCount);
        assertEquals(0,snapshot.compare(image,Collections.singletonList(roi),budget()).similarCount);
    }
    @Test public void invalidTransparentUnreadableOrTruncatedCandidateDiscardsAllPartialHits(){
        Image image=reference();List<RoiTemplate.Roi> candidates=Arrays.asList(roi,new RoiTemplate.Roi(0,0,33,32));
        incomplete(template().compare(image,candidates,budget()));
        Image transparent=reference();transparent.data[0]=0x00808080;incomplete(template().compare(transparent,Collections.singletonList(roi),budget()));
        RoiTemplate.Pixels unreadable=new RoiTemplate.Pixels(){public int width(){return 32;}public int height(){return 32;}public int argb(int x,int y){throw new IllegalStateException();}};
        incomplete(template().compare(unreadable,Collections.singletonList(roi),budget()));
        for(RoiTemplate.Roi invalid:Arrays.asList(new RoiTemplate.Roi(-1,0,31,32),new RoiTemplate.Roi(0,0,0,32),new RoiTemplate.Roi(0,0,Integer.MAX_VALUE,32),null)){
            incomplete(template().compare(image,Collections.singletonList(invalid),budget()));
        }
    }
    @Test public void operationTimeoutRollbackAndInterruptAllFailClosed(){
        incomplete(template().compare(reference(),Collections.singletonList(roi),new RoiTemplate.Budget(1,150000000L,()->0L)));
        final long[] now={0};incomplete(template().compare(reference(),Collections.singletonList(roi),new RoiTemplate.Budget(1000000,50,()->now[0]++)));
        final long[] backwards={100};incomplete(template().compare(reference(),Collections.singletonList(roi),new RoiTemplate.Budget(1000000,100,()->backwards[0]--)));
        RoiTemplate ready=template();Thread.currentThread().interrupt();
        try{incomplete(ready.compare(reference(),Collections.singletonList(roi),budget()));}finally{Thread.interrupted();}
        // The actual-clock path used by production is also checked; no semantic test depends on CI speed.
        incomplete(template().compare(reference(),Collections.singletonList(roi),new RoiTemplate.Budget(1000000,1)));
    }
    @Test public void exhaustedSecondCandidateDoesNotLeakFirstSuccessfulHit(){
        final int[] reads={0};Image image=reference();
        RoiTemplate.Pixels limited=new RoiTemplate.Pixels(){public int width(){return 32;}public int height(){return 32;}
            public int argb(int x,int y){if(++reads[0]>1024)throw new IllegalStateException();return image.argb(x,y);}};
        incomplete(template().compare(limited,Arrays.asList(roi,roi),budget()));assertEquals(1025,reads[0]);
    }
    @Test public void candidateAndImageBudgetsRejectWithoutUnboundedPixelReads(){
        try{template().compare(reference(),Collections.nCopies(33,roi),budget());fail();}catch(IllegalArgumentException expected){}
        for(int[] size:new int[][]{{0,32},{8193,32},{4000,4000}}){
            RoiTemplate.Pixels oversized=new RoiTemplate.Pixels(){public int width(){return size[0];}public int height(){return size[1];}public int argb(int x,int y){throw new AssertionError();}};
            try{RoiTemplate.capture(oversized,roi,budget());fail();}catch(IllegalArgumentException expected){}
        }
        for(int n:new int[]{0,-1,2000001})try{new RoiTemplate.Budget(n,150000000L);fail();}catch(IllegalArgumentException expected){}
        for(long n:new long[]{0,-1,150000001L})try{new RoiTemplate.Budget(1,n);fail();}catch(IllegalArgumentException expected){}
        assertEquals(RoiTemplate.Status.COMPLETE,template().compare(reference(),Collections.emptyList(),budget()).status);
    }
    @Test public void failuresHaveCategoryOnlyReasonsAndPrepareCannotBypassValidatedRoi(){
        RoiTemplate ready=template();
        assertEquals(RoiTemplate.Failure.OPERATIONS,ready.compare(reference(),Collections.singletonList(roi),new RoiTemplate.Budget(1,150000000L,()->0L)).failure);
        final long[] now={0};
        assertEquals(RoiTemplate.Failure.TIME,RoiTemplate.analyze(reference(),roi,Collections.singletonList(roi),new RoiTemplate.Budget(1000000,100,()->now[0]++)).failure);
        final int[] prepared={0};Image original=reference();
        RoiTemplate.Pixels batched=new RoiTemplate.Pixels(){
            RoiTemplate.Roi active;
            public int width(){return 32;}public int height(){return 32;}
            public void prepare(RoiTemplate.Roi roi){active=roi;prepared[0]++;}
            public int argb(int x,int y){assertNotNull(active);assertTrue(x>=active.left && x<active.right && y>=active.top && y<active.bottom);return original.argb(x,y);}
        };
        RoiTemplate.Result success=RoiTemplate.analyze(batched,roi,Collections.singletonList(roi),budget());
        assertEquals(RoiTemplate.Failure.NONE,success.failure);assertEquals(1,success.similarCount);assertEquals(2,prepared[0]);
        RoiTemplate.Result invalid=RoiTemplate.analyze(batched,new RoiTemplate.Roi(-1,0,32,32),Collections.singletonList(roi),budget());
        assertEquals(RoiTemplate.Failure.READ,invalid.failure);assertEquals(2,prepared[0]);
    }
    @Test public void extractionNeverPublishesPartialDescriptor(){
        RoiTemplate.Extraction good=RoiTemplate.extract(reference(),roi,budget());assertNotNull(good.template);assertEquals(RoiTemplate.Failure.NONE,good.failure);
        RoiTemplate.Extraction exhausted=RoiTemplate.extract(reference(),roi,new RoiTemplate.Budget(1,150000000L,()->0L));
        assertNull(exhausted.template);assertEquals(RoiTemplate.Failure.OPERATIONS,exhausted.failure);
        final long[] clock={0};RoiTemplate.Extraction timeout=RoiTemplate.extract(reference(),roi,new RoiTemplate.Budget(1000000,50,()->clock[0]++));
        assertNull(timeout.template);assertEquals(RoiTemplate.Failure.TIME,timeout.failure);
    }
    private void incomplete(RoiTemplate.Result report){assertEquals(RoiTemplate.Status.INCOMPLETE,report.status);assertTrue(report.scores.isEmpty());assertEquals(0,report.similarCount);}
}
