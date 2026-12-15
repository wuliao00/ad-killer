package io.github.adkiller.core;

import org.junit.Test;
import static org.junit.Assert.*;

/** Typed errors must not relax validation or translate persisted matcher data. */
public final class RuleValidationTest {
    private static void rejects(Rule.InvalidField field,String id,String pkg,String text,String view){
        try{new Rule(id,pkg,text,view,false,true);fail("Invalid rule accepted");}
        catch(Rule.ValidationException invalid){assertEquals(field,invalid.field);assertNotNull(invalid.getMessage());}
    }
    @Test public void identityAndPackageStillRejectInvalidInputs(){
        rejects(Rule.InvalidField.ID,"","com.example.video","跳过广告","");
        rejects(Rule.InvalidField.ID,null,"com.example.video","跳过广告","");
        rejects(Rule.InvalidField.PACKAGE,"id","*","跳过广告","");
        rejects(Rule.InvalidField.PACKAGE,"id",null,"跳过广告","");
    }
    @Test public void sensitiveEmptyAndLongTextStillRefused(){
        for(String text:new String[]{null,"", "  ","支付","授权","下载","a".repeat(33)})
            rejects(Rule.InvalidField.TEXT,"id","com.example.video",text,"");
    }
    @Test public void resourceIdMustRemainScopedAndLiteral(){
        for(String view:new String[]{null,"com.example.other:id/skip","com.example.video:id/*","com.example.video:id/../skip"})
            rejects(Rule.InvalidField.VIEW_ID,"id","com.example.video","跳过广告",view);
    }
    @Test public void originalMatchingAndDisabledSemanticsAreUnchanged(){
        Rule disabled=new Rule("id","com.example.video"," 跳过广告 ","com.example.video:id/skip",false,true);
        assertEquals("跳过广告",disabled.label);assertTrue(disabled.textOnly);assertFalse(disabled.enabled);
        assertFalse(disabled.matches("com.example.video","跳过广告","com.example.video:id/skip"));
        Rule enabled=new Rule(disabled.id,disabled.packageName,disabled.label,disabled.viewId,true,true);
        assertTrue(enabled.matches("com.example.video"," 跳过广告 ","com.example.video:id/skip"));
        assertFalse(enabled.matches("com.example.video","Skip ad","com.example.video:id/skip"));
        assertFalse(enabled.matches("com.example.video","跳过广告","com.example.other:id/skip"));
        assertFalse(enabled.matches("com.example.other","跳过广告","com.example.video:id/skip"));
    }
}
