package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.junit.Test;
import org.json.*;
import static org.junit.Assert.*;

public final class GkdTimingTest {
    private GkdTiming timing(String input)throws Exception{return new GkdTiming(new JSONArray(input));}
    @Test public void layersIntersectInsteadOfDroppingOuterLimits()throws Exception {
        GkdTiming t=timing("[{matchDelay:200,actionDelay:300,matchTime:900,actionCd:2000,actionMaximum:3},{matchDelay:400,actionDelay:50,matchTime:200,actionCd:500,actionMaximum:2},{}]");
        assertEquals(400,t.matchDelay);assertEquals(300,t.actionDelay);assertEquals(600,t.matchDeadline);
        assertEquals(2000,t.cooldown);assertEquals(2,t.maximum);
        GkdTiming.State s=new GkdTiming.State();
        assertFalse(s.eligible(t,399,1399));assertTrue(s.eligible(t,400,1400));
        assertTrue(s.eligible(t,600,1600));assertFalse(s.eligible(t,601,1601));
    }
    @Test public void delayRequiresFreshPositiveAndMissingClearsIt()throws Exception {
        GkdTiming t=timing("[{actionDelay:300}]");GkdTiming.State s=new GkdTiming.State();
        assertFalse(s.ready(t,100,1100));assertFalse(s.positive(t,100,1100));
        assertFalse(s.ready(t,399,1399));assertTrue(s.ready(t,400,1400));
        s.missing();assertFalse(s.ready(t,401,1401));
        assertFalse(s.positive(t,402,1402));assertTrue(s.positive(t,702,1702));
    }
    @Test public void countAndCooldownAreRecordedBeforeDispatchEvenIfItFails()throws Exception {
        GkdTiming t=timing("[{actionMaximum:2,actionCd:1000}]");GkdTiming.State s=new GkdTiming.State();
        assertTrue(s.positive(t,10,1010));s.attempted(1010);
        assertFalse(s.positive(t,1009,2009));assertTrue(s.positive(t,1010,2010));s.attempted(2010);
        assertFalse(s.positive(t,3010,4010));assertFalse(s.ready(t,4010,5010));
        assertFalse(new GkdTiming.State().positive(timing("[{actionMaximum:0}]"),1,1001));
    }
    @Test public void monotonicRollbackNegativeTimeAndExpiredSessionFailClosed()throws Exception {
        GkdTiming t=timing("[{}]");GkdTiming.State s=new GkdTiming.State();
        assertFalse(s.positive(t,-1,10));assertFalse(s.positive(t,20,10));
        assertTrue(s.positive(t,100,1100));assertFalse(s.ready(t,99,1099));
        assertFalse(s.ready(t,10000,11000));assertFalse(s.ready(t,9999,11001));
    }
    @Test public void invalidTimingIsNeverCoerced()throws Exception {
        for(String raw:new String[]{"[]","[{},{},{},{}]","[{matchDelay:'1'}]","[{matchDelay:true}]","[{matchDelay:null}]",
                "[{matchDelay:-1}]","[{matchDelay:0.5}]","[{matchDelay:10001}]","[{actionDelay:10001}]",
                "[{actionCd:86400001}]","[{actionMaximum:1001}]","[{actionMaximum:1e100}]","[{matchTime:10001}]","[{preKeys:[1]}]"}){
            try{timing(raw);fail(raw);}catch(IllegalArgumentException|JSONException expected){}
        }
    }
    private String source(JSONObject rule)throws Exception{
        return new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id","com.example.test")
            .put("groups",new JSONArray().put(new JSONObject().put("key",1).put("rules",new JSONArray().put(rule)))))).toString();
    }
    private RuleImport.Report parse(String input)throws Exception{
        return RuleImport.parseForApps(input,Collections.emptyList(),null,SnapshotSelectors::validate);
    }
    @Test public void timedImportIsExplicitAndSurvivesDisabledBackup()throws Exception {
        String input=source(new JSONObject().put("matches","[text='跳过广告']").put("matchDelay",200).put("actionDelay",300)
                .put("actionCd",5000).put("actionMaximum",2).put("matchTime",800).put("resetMatch","app"));
        assertTrue(RuleImport.parse(input,Collections.emptyList()).rules.isEmpty());
        RuleImport.Report report=parse(input);assertEquals(report.summary().toString(),1,report.rules.size());
        Rule r=report.rules.get(0);assertFalse(r.enabled);assertTrue(r.gkd.reference);assertTrue(r.gkd.compound);
        assertEquals("gkd-reference-v4",r.gkd.json().getString("engine"));assertEquals(200,r.gkd.timing.matchDelay);
        assertEquals(1000,r.gkd.timing.matchDeadline);assertEquals(5000,r.gkd.timing.cooldown);
        assertTrue(r.gkd.expression().contains("timing"));
        Config c=new Config();c.master=true;c.rules.add(r);Config restored=Config.fromImport(c.toJson().toString());
        assertFalse(restored.master);assertFalse(restored.rules.get(0).enabled);
        assertEquals(r.gkd.json().toString(),restored.rules.get(0).gkd.json().toString());
        for(JSONObject invalid:Arrays.asList(r.gkd.json().put("engine","gkd-reference-v2"),r.gkd.json().put("engine","gkd-reference-v1"),
                r.gkd.json().put("timing",new JSONArray()),r.gkd.json().put("timing",JSONObject.NULL))){
            try{new GkdSpec(invalid);fail();}catch(IllegalArgumentException|JSONException expected){}
        }
    }
    @Test public void timingDoesNotEnableDependenciesOrUnsupportedResets()throws Exception {
        for(String key:Arrays.asList("preKeys","actionCdKey","actionMaximumKey","scopeKeys","forcedTime","priorityTime")){
            assertTrue(parse(source(new JSONObject().put("matches","[text='跳过广告']").put("actionDelay",100).put(key,1))).rules.isEmpty());
        }
        assertTrue(parse(source(new JSONObject().put("matches","[text='跳过广告']").put("priorityTime",100))).rules.isEmpty());
        Rule sorted=parse(source(new JSONObject().put("matches","[text='跳过广告']").put("order",-1))).rules.get(0);
        assertEquals("gkd-reference-v6",sorted.gkd.json().getString("engine"));assertEquals(-1,sorted.gkd.order.value);
        for(String reset:Arrays.asList("match","unknown"))
            assertTrue(parse(source(new JSONObject().put("matches","[text='跳过广告']").put("actionDelay",100).put("resetMatch",reset))).rules.isEmpty());
        assertTrue(parse(source(new JSONObject().put("matches","[text='跳过广告']").put("actionDelay",-1))).rules.isEmpty());
    }
}
