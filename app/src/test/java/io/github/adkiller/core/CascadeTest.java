package io.github.adkiller.core;

import org.junit.Test;
import org.json.*;
import java.util.*;
import static org.junit.Assert.*;

public final class CascadeTest {
    @Test public void windowEventsAreBoundedAndContentEventsRejected() {
        assertFalse(WindowGate.relevant(2048,0));assertFalse(WindowGate.relevant(WindowGate.WINDOWS,8|16|4));
        assertTrue(WindowGate.relevant(WindowGate.STATE,0));assertTrue(WindowGate.relevant(WindowGate.WINDOWS,32));
        WindowGate g=new WindowGate();g.foreground("com.test.app",1);assertTrue(g.admit(1));assertFalse(g.admit(1));assertFalse(g.admit(-1));
        for(int i=2;i<=16;i++)assertTrue(g.admit(i));assertFalse(g.admit(17));
        g.foreground("other.app",1);assertTrue(g.admit(1));g.foreground("com.test.app",1);assertTrue(g.admit(1));
        g.foreground("com.test.app",2);assertTrue(g.admit(1));
        assertTrue(g.admit(1,"com.test.app.NextActivity"));assertFalse(g.admit(1,"com.test.app.NextActivity"));
        assertEquals(3,WindowGate.passes());assertEquals(150,WindowGate.delay(0));assertEquals(600,WindowGate.delay(1));assertEquals(1500,WindowGate.delay(2));
        assertEquals(430,WindowGate.followupDelay(1,1000,1150,1170));
        assertEquals(320,WindowGate.followupDelay(1,1000,1550,1580));
        assertEquals(1,WindowGate.followupDelay(1,1000,1550,2000));
    }
    @Test public void nativeIndexDoesNotEnableOrBroadenRules() {
        Rule first=new Rule("first","com.test.app","跳过","com.test.app:id/skip",true,true);
        RuleIndex i=new RuleIndex("com.test.app",Arrays.asList(first,new Rule("off","com.test.app","跳过广告","",false),new Rule("foreign","other.app","跳过","",true)));
        assertEquals(Collections.singletonList(first.viewId),i.ids);assertEquals(1,i.nativeRules.size());assertTrue(i.subscriptionRules.isEmpty());
        assertEquals("first",i.local("com.test.app","跳过",null,first.viewId,false));
        assertNull(i.local("com.test.app",null,"跳过",first.viewId,false));assertNull(i.local("com.test.app","跳过广告",null,null,false));
    }
    @Test public void indexedMatchingPreservesNativeSemanticsAndSeparatesSubscription() throws Exception {
        List<Rule> rules=new ArrayList<>();
        for(int n=0;n<150;n++)rules.add(new Rule("r"+n,"com.test.app","Skip "+n,"",true,n%2==0));
        rules.add(new Rule("exact-id","com.test.app","跳过","com.test.app:id/skip",true));
        RuleImport.Report report=RuleImport.parse("{apps:[{id:'com.test.app',groups:[{key:1,rules:[\"[text='跳过广告'][clickable=true]\"]}]}]}",Collections.emptyList());
        assertEquals(1,report.rules.size());Rule imported=report.rules.get(0);
        assertFalse(imported.enabled);
        rules.add(new Rule(imported.id,imported.packageName,imported.label,imported.viewId,true,imported.textOnly,imported.gkd));
        RuleIndex index=new RuleIndex("com.test.app",rules);assertEquals(151,index.nativeRules.size());assertEquals(1,index.subscriptionRules.size());
        for(String text:new String[]{null,"","  ","跳过"," 跳过 ","Skip 0","Skip 1","Skip 149","不存在"})
            for(String desc:new String[]{null,"跳过","Skip 0","Skip 1"})
                for(String id:new String[]{null,"com.test.app:id/skip","com.test.app:id/other"})
                    for(boolean builtin:new boolean[]{false,true})
                        assertEquals(Policy.matchingNodeRule("com.test.app",text,desc,id,builtin,index.nativeRules),index.local("com.test.app",text,desc,id,builtin));
        assertNull(index.local("com.test.app","跳过广告",null,null,false));
    }
    private RuleMemo memo() {return new RuleMemo("com.test.app","com.test.app.Splash",1,"com.test.app:id/skip","跳过",1000,2000,8000,500,9500,800);}
    @Test public void memoIsVersionActivityAndGeometryBound() throws Exception {
        RuleMemo m=RuleMemo.parse(memo().json().toString());assertTrue(m.sameKey(memo()));
        assertTrue(m.context(m.pkg,m.activity,1,1000,2000));assertFalse(m.context(m.pkg,m.activity,2,1000,2000));
        assertFalse(m.context(m.pkg,"other.Activity",1,1000,2000));assertFalse(m.context(m.pkg,m.activity,1,2000,1000));
        assertTrue(m.geometry(8001,500,9500,800));assertFalse(m.geometry(100,500,9500,800));
        for(String invalid:new String[]{m.json().put("version","1").toString(),m.json().put("v",2).toString(),m.json().put("w",4294968296L).toString(),m.json().put("id","other.app:id/skip").toString()}){
            try{RuleMemo.parse(invalid);fail();}catch(IllegalArgumentException | JSONException expected){}
        }
    }
    @Test public void memoCacheIsBoundedAndCannotAuthorizeDisabledRules() {
        RuleMemoCache cache=new RuleMemoCache();
        for(int i=0;i<40;i++)cache.remember(new RuleMemo("com.test.app","com.test.app.Splash",1,"com.test.app:id/skip"+i,"跳过",1000,2000,8000,500,9500,800));
        assertEquals(32,cache.hints("com.test.app","com.test.app.Splash",1,1000,2000).size());
        RuleMemo newest=cache.hints("com.test.app","com.test.app.Splash",1,1000,2000).get(0);cache.remember(newest);
        assertEquals(32,cache.hints("com.test.app","com.test.app.Splash",1,1000,2000).size());
        assertTrue(cache.hints("com.test.app","com.test.app.Splash",2,1000,2000).isEmpty());
        assertNull(new RuleIndex("com.test.app",Collections.emptyList()).local("com.test.app",newest.label,null,newest.viewId,false));
        cache.clear();assertTrue(cache.hints("com.test.app","com.test.app.Splash",1,1000,2000).isEmpty());
    }
    @Test public void metricsAreBoundedAndMissingMeasurementsAreNotZero() throws Exception {
        PerformanceWindow p=new PerformanceWindow();assertTrue(p.json().getJSONArray("paths").getJSONObject(0).isNull("cpuP50Ms"));
        for(int n=1;n<=300;n++)p.record(n*1000000L,n*2000000L,1,1,1,n,n/2);
        JSONObject j=p.json();assertEquals(256,j.getInt("samples"));assertEquals(300,j.getLong("queries"));
        assertEquals(172,j.getJSONArray("paths").getJSONObject(0).getDouble("cpuP50Ms"),.001);
        assertEquals("not-measured",j.getString("batteryStatus"));assertTrue(j.getJSONArray("paths").getJSONObject(5).isNull("cpuP95Ms"));
        p.record(-1,0,1,0,0,0,0);assertEquals(256,p.json().getInt("samples"));p.clear();assertEquals(0,p.json().getInt("samples"));
    }
}
