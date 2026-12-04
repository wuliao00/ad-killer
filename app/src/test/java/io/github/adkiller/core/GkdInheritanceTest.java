package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class GkdInheritanceTest {
    private GkdTiming inherited(String group,String rule)throws Exception{
        return new GkdTiming(new JSONArray().put(new JSONObject()).put(new JSONObject(group)).put(new JSONObject(rule)),true);
    }
    private JSONObject source(JSONObject group,JSONObject rule)throws Exception{
        return new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id","com.example.test")
                .put("groups",new JSONArray().put(group.put("key",1).put("rules",new JSONArray().put(rule.put("matches","[text='跳过广告']")))))));
    }
    private RuleImport.Report parse(JSONObject source)throws Exception{
        return RuleImport.parseForApps(source.toString(),Collections.emptyList(),null,SnapshotSelectors::validate);
    }
    @Test public void ruleOverridesGroupIncludingZeroAndCanAlsoMakeItStricter()throws Exception{
        GkdTiming t=inherited("{matchDelay:9000,actionDelay:8000,actionCd:7000,actionMaximum:0,matchTime:0,resetMatch:'app'}",
                "{matchDelay:200,actionDelay:0,actionCd:0,actionMaximum:2,matchTime:300,resetMatch:'activity'}");
        assertTrue(t.inherited);assertEquals(GkdTiming.Reset.ACTIVITY,t.reset);
        assertEquals(200,t.matchDelay);assertEquals(0,t.actionDelay);assertEquals(0,t.cooldown);assertEquals(2,t.maximum);assertEquals(500,t.matchDeadline);
        GkdTiming stricter=inherited("{matchDelay:0,actionDelay:0,matchTime:9000,actionMaximum:8}","{matchDelay:800,actionDelay:900,matchTime:100,actionMaximum:0}");
        assertEquals(800,stricter.matchDelay);assertEquals(900,stricter.actionDelay);assertEquals(900,stricter.matchDeadline);assertEquals(0,stricter.maximum);
    }
    @Test public void absentValuesInheritIndependentlyAndDefaultsAreBounded()throws Exception{
        GkdTiming t=inherited("{matchDelay:400,actionDelay:200,actionCd:3000,actionMaximum:3,matchTime:500,resetMatch:'app'}","{actionDelay:0}");
        assertEquals(400,t.matchDelay);assertEquals(0,t.actionDelay);assertEquals(3000,t.cooldown);assertEquals(3,t.maximum);assertEquals(900,t.matchDeadline);assertEquals(GkdTiming.Reset.APP,t.reset);
        GkdTiming defaults=inherited("{}","{}");assertEquals(1000,defaults.cooldown);assertEquals(GkdTiming.Reset.ACTIVITY,defaults.reset);
        assertEquals(10000,defaults.matchDeadline);assertEquals(1000,defaults.maximum);
        assertEquals(10000,inherited("{matchDelay:9000,matchTime:9000}","{}").matchDeadline);
    }
    @Test public void invalidOrUnsupportedShadowedValuesStillRejectTheWholeRule()throws Exception{
        for(String invalid:Arrays.asList("{actionDelay:-1}","{matchTime:null}","{actionMaximum:true}","{actionCd:'0'}","{matchDelay:0.5}",
                "{resetMatch:'match'}","{resetMatch:0}","{resetMatch:null}","{preKeys:[1]}","{actionMaximumKey:1}")){
            try{inherited(invalid,"{actionDelay:0,matchDelay:0,matchTime:100,actionCd:0,actionMaximum:1,resetMatch:'app'}");fail(invalid);}
            catch(IllegalArgumentException|JSONException expected){}
        }
        for(String invalid:Arrays.asList("[]","[{},{}]","[{actionDelay:0},{},{}]","[{resetMatch:'app'},{},{}]","[{},{},{},{}]")){
            try{new GkdTiming(new JSONArray(invalid),true);fail(invalid);}catch(IllegalArgumentException|JSONException expected){}
        }
    }
    @Test public void activityEpochResetsPendingDelayCooldownAndCountButNotTheGlobalClock()throws Exception{
        GkdTiming t=inherited("{actionDelay:100,actionMaximum:1,actionCd:5000}","{}");GkdTiming.State state=new GkdTiming.State();
        assertFalse(state.positive(t,0,1000));assertTrue(state.positive(t,100,1100));state.attempted(1100);
        assertFalse(state.positive(t,200,1200));
        // New Activity origin = 2000, not a fake reset from a new window in the old Activity.
        assertFalse(state.ready(t,0,2000));assertFalse(state.positive(t,0,2000));assertTrue(state.positive(t,100,2100));state.attempted(2100);
        assertFalse(state.positive(t,200,2200));
        assertFalse(state.positive(t,50,2050)); // wall clock rollback, even across contexts
        assertFalse(state.positive(t,1300,2300)); // stale previous Activity origin
    }
    @Test public void sameOriginDoesNotResetAndMissingOnlyClearsThePendingPositive()throws Exception{
        GkdTiming t=inherited("{actionDelay:500,actionCd:1000,actionMaximum:2}","{resetMatch:'app'}");GkdTiming.State state=new GkdTiming.State();
        assertFalse(state.positive(t,100,1100));assertTrue(state.ready(t,600,1600));
        state.missing();assertFalse(state.ready(t,700,1700));assertFalse(state.positive(t,700,1700));assertTrue(state.ready(t,1200,2200));state.attempted(2200);
        state.missing();assertFalse(state.positive(t,2199,3199));assertFalse(state.positive(t,2200,3200));assertTrue(state.ready(t,2700,3700));state.attempted(3700);
        state.missing();assertFalse(state.positive(t,4000,5000));
    }
    @Test public void deadlinesAreInclusiveAndZeroTimeIsNotUnlimited()throws Exception{
        GkdTiming t=inherited("{matchDelay:400,matchTime:0}","{}");
        assertFalse(new GkdTiming.State().positive(t,399,1399));assertTrue(new GkdTiming.State().positive(t,400,1400));assertFalse(new GkdTiming.State().positive(t,401,1401));
        assertFalse(new GkdTiming.State().positive(inherited("{}","{}"),10000,11000));
    }
    @Test public void importAndBackupKeepTheExplicitSchemaAndDisabledRules()throws Exception{
        JSONObject input=source(new JSONObject().put("matchDelay",9000).put("resetMatch","app"),new JSONObject().put("matchDelay",0).put("resetMatch","activity"));
        RuleImport.Report report=parse(input);assertEquals(report.summary().toString(),1,report.rules.size());Rule r=report.rules.get(0);
        assertFalse(r.enabled);assertEquals("gkd-reference-v4",r.gkd.json().getString("engine"));assertEquals(0,r.gkd.timing.matchDelay);assertTrue(r.gkd.expression().contains("rule > group"));
        Config config=new Config();config.rules.add(r);config.master=true;Config restored=Config.fromImport(config.toJson().toString());
        assertFalse(restored.master);assertFalse(restored.rules.get(0).enabled);assertEquals(r.gkd.json().toString(),restored.rules.get(0).gkd.json().toString());
        assertTrue(RuleImport.parse(input.toString(),Collections.emptyList()).rules.isEmpty());
        for(String engine:Arrays.asList("gkd-reference-v1","gkd-reference-v2","gkd-reference-v3","gkd-reference-v5")){
            try{new GkdSpec(r.gkd.json().put("engine",engine));fail(engine);}catch(IllegalArgumentException|JSONException expected){}
        }
    }
    @Test public void storedV3AndNonstandardAppConstraintsNeverSilentlyBecomeOverrides()throws Exception{
        Rule fresh=parse(source(new JSONObject().put("matchDelay",9000),new JSONObject().put("matchDelay",0))).rules.get(0);
        GkdSpec legacy=new GkdSpec(fresh.gkd.json().put("engine","gkd-reference-v3"));
        assertFalse(legacy.timing.inherited);assertEquals(9000,legacy.timing.matchDelay);assertEquals(GkdTiming.Reset.APP,legacy.timing.reset);
        Config c=new Config();c.rules.add(new Rule("old","com.example.test","GKD 条件","",false,true,legacy));
        assertEquals("gkd-reference-v3",Config.fromJson(c.toJson().toString()).rules.get(0).gkd.json().getString("engine"));
        JSONObject nonstandard=source(new JSONObject().put("actionDelay",0),new JSONObject().put("actionDelay",0));
        nonstandard.getJSONArray("apps").getJSONObject(0).put("actionDelay",3000);
        Rule old=parse(nonstandard).rules.get(0);assertEquals("gkd-reference-v3",old.gkd.json().getString("engine"));assertEquals(3000,old.gkd.timing.actionDelay);
    }
    @Test public void resetOnlyIsNotDroppedAndMatchSharedOrPrerequisiteSemanticsStillReject()throws Exception{
        Rule reset=parse(source(new JSONObject().put("resetMatch","app"),new JSONObject())).rules.get(0);
        assertTrue(reset.gkd.reference);assertEquals(GkdTiming.Reset.APP,reset.gkd.timing.reset);assertEquals(1000,reset.gkd.timing.cooldown);
        for(String key:Arrays.asList("preKeys","actionCdKey","actionMaximumKey","scopeKeys","forcedTime","priorityTime","order"))
            assertTrue(parse(source(new JSONObject(),new JSONObject().put("resetMatch","activity").put(key,1))).rules.isEmpty());
        assertTrue(parse(source(new JSONObject().put("resetMatch","match"),new JSONObject().put("resetMatch","app"))).rules.isEmpty());
    }
}
