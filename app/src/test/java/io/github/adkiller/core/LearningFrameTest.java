package io.github.adkiller.core;

import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public final class LearningFrameTest {
    private final LearningFrame.Target skip=new LearningFrame.Target(800,100,950,160,"跳过广告","com.example.video:id/skip",true);
    private LearningFrame frame() { return new LearningFrame("com.example.video",0,50,1000,2000,7,Collections.singletonList(skip)); }
    private void rejects(Runnable r) { try{r.run();fail("Expected rejection");}catch(IllegalArgumentException expected){} }
    @Test public void letterboxAndEdgeMapping() {
        LearningFrame f=frame();
        assertNull(f.point(10,500,1000,1000));
        assertNull(f.point(750,500,1000,1000));
        LearningFrame.Point p=f.point(675,50,1000,1000);
        assertNotNull(p);assertEquals(850,p.x);assertEquals(150,p.y);assertSame(skip,f.hit(p));
        assertNull(f.point(Float.NaN,20,1000,1000));assertNull(f.point(20,Float.POSITIVE_INFINITY,1000,1000));
        assertNull(f.point(20,20,0,1000));assertNull(f.point(20,20,-1,1000));
    }
    @Test public void immutableTargetsAndDisabledExactDraft() {
        List<LearningFrame.Target> list=new ArrayList<>();list.add(skip);
        LearningFrame f=new LearningFrame("com.example.video",0,0,1000,2000,9,list);list.clear();
        assertEquals(1,f.targets.size());
        try{f.targets.clear();fail();}catch(UnsupportedOperationException expected){}
        Rule r=f.draft(skip,"learn-1");assertFalse(r.enabled);assertTrue(r.textOnly);
        assertEquals(skip.label,r.label);assertEquals(skip.viewId,r.viewId);assertEquals(f.packageName,r.packageName);
        rejects(()->f.draft(new LearningFrame.Target(800,100,950,160,"跳过广告","",true),"fake"));
    }
    @Test public void unsafeTargetsAndHugeFramesAreRejected() {
        for(String label:new String[]{"领取奖励","确认购买","关闭","跳过并下载"})rejects(()->new LearningFrame("com.example.video",0,0,1000,2000,0,
                Collections.singletonList(new LearningFrame.Target(800,100,950,160,label,"",true))));
        rejects(()->new LearningFrame("com.example.video",0,0,1000,2000,0,
                Collections.singletonList(new LearningFrame.Target(0,100,950,160,"跳过","",true))));
        rejects(()->new LearningFrame("com.example.video",0,0,1000,2000,0,
                Collections.singletonList(new LearningFrame.Target(800,100,950,160,"跳过","other.app:id/skip",true))));
        rejects(()->new LearningFrame("com.example.video",0,0,9000,2000,0,Collections.emptyList()));
        rejects(()->new LearningFrame("bad",0,0,1000,2000,0,Collections.emptyList()));
        rejects(()->new LearningFrame("com.example.video",0,0,1000,2000,0,Collections.nCopies(301,skip)));
    }
    @Test public void authorizationRequiresEveryGateAndWhitelistWins() {
        Set<String> enabled=new HashSet<>(Arrays.asList("com.example.video","com.android.settings","io.github.adkiller"));
        Set<String> excluded=new HashSet<>();
        assertTrue(LearningGuard.allowed("com.example.video","io.github.adkiller",enabled,excluded,true,true,true,true,true));
        for(int i=0;i<5;i++){
            boolean[] flags={true,true,true,true,true};flags[i]=false;
            assertFalse(LearningGuard.allowed("com.example.video","io.github.adkiller",enabled,excluded,flags[0],flags[1],flags[2],flags[3],flags[4]));
        }
        for(String pkg:new String[]{null,"com.android.settings","io.github.adkiller","not.selected"})
            assertFalse(LearningGuard.allowed(pkg,"io.github.adkiller",enabled,excluded,true,true,true,true,true));
        excluded.add("com.example.video");
        assertFalse(LearningGuard.allowed("com.example.video","io.github.adkiller",enabled,excluded,true,true,true,true,true));
    }
    @Test public void smallestCandidateAndMonotonicExpiry() {
        LearningFrame.Target small=new LearningFrame.Target(850,110,900,140,"跳过","",false);
        LearningFrame f=new LearningFrame("com.example.video",0,0,1000,2000,0,Arrays.asList(skip,small));
        assertSame(small,f.hit(new LearningFrame.Point(870,120)));assertNull(f.hit(new LearningFrame.Point(0,0)));
        assertTrue(LearningFrame.fresh(100,100));assertTrue(LearningFrame.fresh(60099,100));
        assertFalse(LearningFrame.fresh(60100,100));assertFalse(LearningFrame.fresh(99,100));
        assertFalse(LearningFrame.fresh(Long.MAX_VALUE,-1));assertFalse(LearningFrame.fresh(-1,-1));
    }
}
