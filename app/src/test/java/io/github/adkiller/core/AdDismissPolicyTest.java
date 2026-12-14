package io.github.adkiller.core;

import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public final class AdDismissPolicyTest {
    private String rule(String text,String desc,boolean builtin) {
        return Policy.matchingNodeRule("com.example.app",text,desc,null,builtin,Collections.emptyList());
    }
    @Test public void strictCountdownFormats() {
        for(String label:new String[]{"5s 跳过","（５秒）跳过广告","跳过\u00a0５s","Skip ad (5s)","5 Skip ad","跳过\n5秒","跳过\u3000（３秒）"})
            assertTrue(label,Policy.builtInMatches(label));
        for(String label:new String[]{"摇动手机跳过","点击跳过详情","跳过 123","跳过 -1","5.5s 跳过","跳过 5s 领取","跳过\u200b","skip payment","跳过（5)","跳过(5）","跳过"+new String(new char[100]).replace('\0',' ')})
            assertFalse(label,Policy.builtInMatches(label));
    }
    @Test public void explicitCloseOnlyAndConsistentChannels() {
        for(String label:new String[]{"关闭广告","关闭此广告","关闭弹窗广告","关闭此","关闭弹窗",
                "Close ad","Dismiss ad","稍后","稍后再看","Later"}) {
            assertTrue(label,AdClosePolicy.label(label,null));
            assertTrue(AdClosePolicy.label(null,label));
            assertEquals("builtin.ad_close",rule(null,label,true));
            assertNull(rule(label,null,false));
            assertFalse(Policy.builtInMatches(label)); // no L2/reference/memo geometry expansion
        }
        for(String label:new String[]{"×","X","关闭","取消","全部收下","关闭并领取","关闭广告详情","Close","Dismiss","","ad_close"})
            assertFalse(label,AdClosePolicy.label(label,null));
        assertFalse(AdClosePolicy.label("关闭广告","领取优惠"));
        assertFalse(AdClosePolicy.label("全部收下","关闭广告"));
        assertFalse(AdClosePolicy.label("X","关闭广告"));
        assertNull(rule("跳过","立即购买",true));
        assertNull(rule("关闭广告","领取优惠",true));
    }
    @Test public void smallWindowRelativeRegionsNoGeneralBottomExpansion() {
        assertTrue(AdClosePolicy.bounds(460,1450,540,1530,0,0,1000,2000));
        assertTrue(AdClosePolicy.bounds(850,80,950,160,0,0,1000,2000));
        assertTrue(AdClosePolicy.bounds(560,1650,640,1730,100,200,1100,2200));
        assertFalse(Policy.safeBounds(460,1450,540,1530,0,0,1000,2000));
        int[][] rejected={{0,0,1000,2000},{200,1450,280,1530},{460,300,540,380},
                {300,1450,700,1700},{460,1900,540,1980},{540,1450,460,1530},
                {460,1450,460,1530},{-10,1450,70,1530}};
        for(int[] r:rejected)assertFalse(AdClosePolicy.bounds(r[0],r[1],r[2],r[3],0,0,1000,2000));
        assertFalse(AdClosePolicy.bounds(1,1,2,2,0,0,0,2000));
        assertFalse(AdClosePolicy.bounds(1,1,2,2,Integer.MIN_VALUE,0,Integer.MAX_VALUE,2000));
    }
    @Test public void nativeRulesCannotBorrowCloseRegion() {
        RuleIndex index=new RuleIndex("com.example.app",Collections.singletonList(
                new Rule("custom","com.example.app","关闭广告","",true)));
        assertEquals("custom",index.local("com.example.app","关闭广告",null,null,true));
        assertEquals("builtin.ad_close",new RuleIndex("com.example.app",Collections.emptyList())
                .local("com.example.app",null,"关闭广告",null,true));
    }
}
