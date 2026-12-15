package io.github.adkiller.core;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public final class VisualReferenceTest {
    private static final String POLICY=String.join("",Collections.nCopies(64,"a")),OTHER=String.join("",Collections.nCopies(64,"b"));
    private LearningFrame.Target target(int left,int top,String id,boolean text){return new LearningFrame.Target(left,top,left+150,top+60,"跳过广告",id,text);}
    private LearningFrame.Target target(){return target(800,100,"com.example.video:id/skip",true);}
    private LearningFrame frame(LearningFrame.Target...targets){return new LearningFrame("com.example.video",0,0,1000,2000,1,Arrays.asList(targets));}
    private RoiTemplate.Budget budget(){return new RoiTemplate.Budget(1000000,150000000L,()->0L);}
    private RoiTemplate.Pixels pixels(LearningFrame.Target t){return new RoiTemplate.Pixels(){
        public int width(){return 1000;}public int height(){return 2000;}
        public int argb(int x,int y){int a=x-t.left,b=y-t.top,v=(a*47+b*89+a*b*13)&255;return 0xff000000|v*0x010101;}
    };}
    private RoiTemplate template(LearningFrame.Target t){return RoiTemplate.capture(pixels(t),new RoiTemplate.Roi(t.left,t.top,t.right,t.bottom),budget());}
    private VisualReference populated(){VisualReference slot=new VisualReference();LearningFrame.Target t=target();assertTrue(slot.publish(template(t),frame(t),t,POLICY,100,200,slot.generation()));return slot;}
    @Test public void independentFramesCompareMovedCandidateWithoutRetainingOriginalImage(){
        VisualReference slot=populated();LearningFrame.Target moved=target(820,140,"com.example.video:id/skip",true);LearningFrame second=frame(moved);
        VisualReference.Snapshot reference=slot.get(second,POLICY,300);assertNotNull(reference);
        List<RoiTemplate.Roi> rois=new ArrayList<>();for(LearningFrame.Target candidate:reference.candidates(second))rois.add(new RoiTemplate.Roi(candidate.left,candidate.top,candidate.right,candidate.bottom));
        RoiTemplate.Result result=reference.template.compare(pixels(moved),rois,budget());
        assertEquals(RoiTemplate.Status.COMPLETE,result.status);assertEquals(1,result.similarCount);
        assertEquals(100,reference.capturedAt);
    }
    @Test public void sourceCaptureDeadlineIsNotExtendedByPublishingOrRepeatedReads(){
        VisualReference slot=populated();LearningFrame.Target t=target();
        for(int now=201;now<60100;now+=900)assertNotNull(slot.get(frame(t),POLICY,now));
        assertTrue(slot.present(POLICY,60099));assertFalse(slot.present(POLICY,60100));assertNull(slot.get(frame(t),POLICY,60101));
    }
    @Test public void clearAndReplacementRejectLateWorkersWithoutDeletingNewReference(){
        VisualReference slot=new VisualReference();long stale=slot.generation();slot.clear();LearningFrame.Target t=target();
        assertFalse(slot.publish(template(t),frame(t),t,POLICY,100,200,stale));
        long fresh=slot.generation();assertTrue(slot.publish(template(t),frame(t),t,POLICY,200,300,fresh));
        assertFalse(slot.publish(template(t),frame(t),t,POLICY,100,301,fresh));
        assertNotNull(slot.get(frame(t),POLICY,302));assertEquals(200,slot.get(frame(t),POLICY,302).capturedAt);
    }
    @Test public void policyChangeRevokesAndCannotBeUndoneByRestoringOldFingerprint(){
        VisualReference slot=populated();long before=slot.generation();assertFalse(slot.present(OTHER,300));
        assertTrue(slot.generation()>before);assertFalse(slot.present(POLICY,301));
        VisualReference other=populated();assertFalse(other.present(null,300));assertFalse(other.present(POLICY,301));
    }
    @Test public void packageOrGeometryMismatchCannotAccessButDoesNotStealTheReference(){
        VisualReference slot=populated();LearningFrame.Target t=target();
        LearningFrame foreign=new LearningFrame("com.example.other",0,0,1000,2000,1,Collections.emptyList());
        LearningFrame rotated=new LearningFrame("com.example.video",0,0,2000,1000,1,Collections.emptyList());
        assertNull(slot.get(foreign,POLICY,300));assertNull(slot.get(rotated,POLICY,301));assertNotNull(slot.get(frame(t),POLICY,302));
    }
    @Test public void candidatesRequireAllNodeIdentityFieldsWithoutIdOrTextSourceFallback(){
        VisualReference slot=populated();LearningFrame.Target same=target(),wrongId=target(800,200,"com.example.video:id/other",true),noId=target(800,300,"",true),desc=target(800,400,"com.example.video:id/skip",false);
        LearningFrame.Target english=new LearningFrame.Target(800,500,950,560,"Skip ad","com.example.video:id/skip",true);
        LearningFrame next=frame(same,wrongId,noId,desc,english);VisualReference.Snapshot value=slot.get(next,POLICY,300);
        assertNotNull(value);assertEquals(Collections.singletonList(same),value.candidates(next));
        assertTrue(value.candidates(frame(wrongId,noId,desc,english)).isEmpty());
        try{value.candidates(next).clear();fail();}catch(UnsupportedOperationException expected){}
    }
    @Test public void malformedPoliciesAndUnconfirmedOrExpiredSourcesCannotPublish(){
        LearningFrame.Target t=target();LearningFrame frame=frame(t);
        for(String policy:Arrays.asList(null,"","a",POLICY.toUpperCase(Locale.ROOT),POLICY+"a")){
            VisualReference slot=new VisualReference();assertFalse(slot.publish(template(t),frame,t,policy,100,200,slot.generation()));assertFalse(slot.present(POLICY,201));
        }
        for(long captured:new long[]{-1,201,-60000}){
            VisualReference slot=new VisualReference();assertFalse(slot.publish(template(t),frame,t,POLICY,captured,200,slot.generation()));
        }
        VisualReference slot=new VisualReference();assertFalse(slot.publish(template(t),frame,target(),POLICY,100,200,slot.generation()));
        assertFalse(slot.publish(null,frame,t,POLICY,100,200,slot.generation()));
    }
    @Test public void clockRollbackRevokesRatherThanRestartingExpiry(){
        VisualReference slot=populated();assertTrue(slot.present(POLICY,1000));assertFalse(slot.present(POLICY,999));assertFalse(slot.present(POLICY,1001));
        VisualReference negative=populated();assertFalse(negative.present(POLICY,-1));assertFalse(negative.present(POLICY,300));
    }
    @Test public void oversizedCandidateSetRejectsWithoutPartialProposal(){
        VisualReference slot=populated();LearningFrame.Target t=target();
        LearningFrame many=new LearningFrame("com.example.video",0,0,1000,2000,1,Collections.nCopies(33,t));
        VisualReference.Snapshot value=slot.get(many,POLICY,300);assertNotNull(value);
        try{value.candidates(many);fail();}catch(IllegalArgumentException expected){}
    }
}
