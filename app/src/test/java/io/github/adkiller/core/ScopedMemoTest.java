package io.github.adkiller.core;

import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Scoped hints are optional query ordering only. All original live-node/rule/action gates remain. */
public final class ScopedMemoTest {
    private static final String PKG="com.test.app",ACT=PKG+".Splash",ID=PKG+":id/skip";
    private RuleMemo memo(String name,int x,int y,RuleMemo.Source source){
        return new RuleMemo(PKG,ACT,7,ID,"跳过",1000,2000,8000,500,9500,800,new RuleMemo.Scope(name,x,y,source));
    }
    private RuleMemo memo(){return memo("v7",0,20,RuleMemo.Source.TEXT);}
    private boolean context(RuleMemo m,AppVersion version){return m.context(PKG,ACT,version,0,20,1000,2000);}
    @Test public void exactCodeNameOriginSizePackageActivityAndSourceAreIndependent() {
        RuleMemo m=memo();assertTrue(context(m,new AppVersion(7,"v7")));
        assertFalse(context(m,new AppVersion(8,"v7")));assertFalse(context(m,new AppVersion(7,"v8")));
        assertFalse(context(m,new AppVersion(7," v7")));assertFalse(context(m,new AppVersion(7,"V7")));
        assertFalse(m.context("other.app",ACT,new AppVersion(7,"v7"),0,20,1000,2000));
        assertFalse(m.context(PKG,PKG+".Other",new AppVersion(7,"v7"),0,20,1000,2000));
        assertFalse(m.context(PKG,ACT,new AppVersion(7,"v7"),1,20,1000,2000));
        assertFalse(m.context(PKG,ACT,new AppVersion(7,"v7"),0,21,1000,2000));
        assertFalse(m.context(PKG,ACT,new AppVersion(7,"v7"),0,20,1001,2000));
        assertFalse(m.context(PKG,ACT,new AppVersion(7,"v7"),0,20,1000,2001));
        assertFalse(m.sameKey(memo("v7",0,20,RuleMemo.Source.DESCRIPTION)));
    }
    @Test public void unknownNameIsNotAnEmptyNameOrKnownContext() {
        RuleMemo m=memo();assertFalse(context(m,null));assertFalse(context(m,AppVersion.UNKNOWN));
        assertFalse(context(m,new AppVersion(7,null)));assertFalse(context(m,new AppVersion(7,"")));
        assertTrue(context(memo("",0,20,RuleMemo.Source.TEXT),new AppVersion(7,"")));
        try{memo(null,0,20,RuleMemo.Source.TEXT);fail();}catch(IllegalArgumentException expected){}
        try{memo(String.join("",Collections.nCopies(257,"x")),0,20,RuleMemo.Source.TEXT);fail();}catch(IllegalArgumentException expected){}
    }
    @Test public void candidateMustKeepExactSafeLabelIdAndTextVersusDescriptionSource() {
        RuleMemo text=memo(),desc=memo("v7",0,20,RuleMemo.Source.DESCRIPTION);
        assertTrue(text.candidate("跳过",null,ID));assertTrue(text.candidate(" 跳过 ","not retained",ID));
        assertFalse(text.candidate(null,"跳过",ID));assertFalse(text.candidate("Skip",null,ID));
        assertFalse(text.candidate("跳过",null,ID+"2"));assertFalse(text.candidate("奖励", "跳过",ID));
        assertTrue(desc.candidate(null,"跳过",ID));assertTrue(desc.candidate(" ","跳过",ID));
        assertFalse(desc.candidate("跳过","跳过",ID));assertFalse(desc.candidate(null,null,ID));
        assertFalse(text.candidate(null,null,null));
    }
    @Test public void legacyHintsRemainReadableButCannotEnterProductionScopeLookup()throws Exception {
        RuleMemo old=new RuleMemo(PKG,ACT,7,ID,"跳过",1000,2000,8000,500,9500,800);
        RuleMemo copy=RuleMemo.parse(old.json().toString());assertTrue(old.sameKey(copy));assertNull(copy.scope);
        assertEquals(1,copy.json().getInt("v"));assertTrue(copy.context(PKG,ACT,7,1000,2000));
        assertFalse(context(copy,new AppVersion(7,"v7")));assertFalse(copy.candidate("跳过",null,ID));
        assertFalse(memo().context(PKG,ACT,7,1000,2000));assertFalse(old.sameKey(memo()));
        RuleMemoCache cache=new RuleMemoCache();cache.remember(old);cache.remember(memo());
        assertEquals(1,cache.hints(PKG,ACT,7,1000,2000).size());
        assertEquals(1,cache.hints(PKG,ACT,new AppVersion(7,"v7"),0,20,1000,2000).size());
    }
    @Test public void scopedWireIsExplicitLosslessAndDetached()throws Exception {
        RuleMemo m=memo("原文 v7",-50,20,RuleMemo.Source.DESCRIPTION);JSONObject wire=m.json();
        assertEquals(2,wire.getInt("v"));RuleMemo parsed=RuleMemo.parse(wire.toString());assertTrue(m.sameKey(parsed));
        assertEquals(RuleMemo.Source.DESCRIPTION,parsed.scope.source);assertEquals(-50,parsed.scope.windowLeft);
        wire.getJSONObject("scope").put("name","changed");assertEquals("原文 v7",m.scope.versionName);
        assertTrue(parsed.geometry(8200,700,9700,1000));assertFalse(parsed.geometry(8201,700,9700,1000));
    }
    @Test public void malformedScopeAndDowngradeNeverSilentlyDropContext()throws Exception {
        List<JSONObject> bad=new ArrayList<>();
        bad.add(memo().json().put("v",1));bad.add(memo().json().put("v",3));bad.add(memo().json().put("v","2"));
        bad.add(memo().json().put("scope",JSONObject.NULL));bad.add(memo().json().put("scope",new JSONObject()));
        for(String key:Arrays.asList("name","source"))for(Object value:Arrays.asList(1,true,JSONObject.NULL)){
            JSONObject o=memo().json();o.getJSONObject("scope").put(key,value);bad.add(o);
        }
        for(String key:Arrays.asList("x","y"))for(Object value:Arrays.asList("0",true,JSONObject.NULL,1.5,-32769,32769,4294967296L)){
            JSONObject o=memo().json();o.getJSONObject("scope").put(key,value);bad.add(o);
        }
        JSONObject unknown=memo().json();unknown.getJSONObject("scope").put("extra",true);bad.add(unknown);
        JSONObject source=memo().json();source.getJSONObject("scope").put("source","text");bad.add(source);
        for(JSONObject o:bad)try{RuleMemo.parse(o.toString());fail(o.toString());}catch(IllegalArgumentException|JSONException expected){}
    }
    @Test public void invalidOriginsAndSourceFailBeforeRetention() {
        for(int origin:new int[]{-32769,32769,Integer.MIN_VALUE,Integer.MAX_VALUE}){
            try{memo("v7",origin,20,RuleMemo.Source.TEXT);fail();}catch(IllegalArgumentException expected){}
            try{memo("v7",0,origin,RuleMemo.Source.TEXT);fail();}catch(IllegalArgumentException expected){}
        }
        try{memo("v7",0,20,null);fail();}catch(IllegalArgumentException expected){}
        memo("v7",-32768,32768,RuleMemo.Source.TEXT);
    }
    @Test public void generationRejectsLatePublicationAfterClearAndAllowsCurrentGeneration() {
        RuleMemoCache cache=new RuleMemoCache();long generation=cache.generation();
        assertTrue(cache.remember(memo(),generation));cache.clear();assertNotEquals(generation,cache.generation());
        assertFalse(cache.remember(memo(),generation));assertTrue(cache.hints(PKG,ACT,new AppVersion(7,"v7"),0,20,1000,2000).isEmpty());
        assertTrue(cache.remember(memo(),cache.generation()));assertFalse(cache.remember(null,cache.generation()));
        RuleMemo old=new RuleMemo(PKG,ACT,7,ID,"跳过",1000,2000,8000,500,9500,800);
        assertFalse(cache.remember(old,cache.generation()));
    }
    @Test public void contextVariantsAreBoundedDistinctAndLookupListsCannotMutateCache() {
        RuleMemoCache cache=new RuleMemoCache();
        for(int i=0;i<40;i++)cache.remember(memo("v"+i,0,20,RuleMemo.Source.TEXT));
        for(int i=0;i<8;i++)assertTrue(cache.hints(PKG,ACT,new AppVersion(7,"v"+i),0,20,1000,2000).isEmpty());
        for(int i=8;i<40;i++)assertEquals(1,cache.hints(PKG,ACT,new AppVersion(7,"v"+i),0,20,1000,2000).size());
        List<RuleMemo> found=cache.hints(PKG,ACT,new AppVersion(7,"v39"),0,20,1000,2000);found.clear();
        assertEquals(1,cache.hints(PKG,ACT,new AppVersion(7,"v39"),0,20,1000,2000).size());
        cache.remember(memo("v39",0,20,RuleMemo.Source.TEXT));
        assertEquals(1,cache.hints(PKG,ACT,new AppVersion(7,"v39"),0,20,1000,2000).size());
    }
    @Test public void exactHintStillCannotAuthorizeDisabledRulesOrNonSkipText() {
        RuleMemo m=memo();assertNull(new RuleIndex(PKG,Collections.emptyList()).local(PKG,m.label,null,ID,false));
        Rule disabled=new Rule("disabled",PKG,"跳过",ID,false,true);
        assertNull(new RuleIndex(PKG,Arrays.asList(disabled)).local(PKG,m.label,null,ID,false));
        try{new RuleMemo(PKG,ACT,7,ID,"领取奖励",1000,2000,8000,500,9500,800,m.scope);fail();}catch(IllegalArgumentException expected){}
    }
}
