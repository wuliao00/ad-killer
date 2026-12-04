package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class GkdSharingTest {
    private JSONObject rule(int key)throws Exception{return new JSONObject().put("key",key).put("matches","[text='跳过广告']");}
    private JSONObject source(JSONObject group,JSONObject...rules)throws Exception{
        JSONArray list=new JSONArray();for(JSONObject r:rules)list.put(r);
        return new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id","com.example.test")
                .put("groups",new JSONArray().put(group.put("key",1).put("rules",list)))));
    }
    private RuleImport.Report parse(JSONObject source)throws Exception{return RuleImport.parseForApps(source.toString(),Collections.emptyList(),null,SnapshotSelectors::validate);}
    private List<Rule> imported(JSONObject group,JSONObject...rules)throws Exception{
        RuleImport.Report report=parse(source(group,rules));assertEquals(report.summary().toString(),rules.length,report.rules.size());return report.rules;
    }
    private GkdTiming.State state(GkdSharing.Runtime runtime,Rule rule,long now){
        GkdTiming.State state=runtime.state(rule,now-1000,now);assertNotNull(state);return state;
    }
    private boolean positive(GkdSharing.Runtime runtime,Rule rule,long now){return state(runtime,rule,now).positive(rule.gkd.timing,now-1000,now);}
    @Test public void ownValueThenReferencedExplicitValueThenGroupThenDefault()throws Exception{
        List<Rule> rs=imported(new JSONObject().put("actionCd",700).put("actionMaximum",8),
                rule(0).put("actionCd",4000).put("actionMaximum",2),rule(1).put("actionCdKey",0).put("actionMaximumKey",0),
                rule(2).put("actionCdKey",0).put("actionMaximumKey",0).put("actionCd",0).put("actionMaximum",0));
        assertEquals(4000,rs.get(1).gkd.timing.cooldown);assertEquals(2,rs.get(1).gkd.timing.maximum);
        assertEquals(0,rs.get(2).gkd.timing.cooldown);assertEquals(0,rs.get(2).gkd.timing.maximum);
        List<Rule> fallback=imported(new JSONObject().put("actionCd",700).put("actionMaximum",8),rule(0),rule(1).put("actionCdKey",0).put("actionMaximumKey",0));
        assertEquals(700,fallback.get(1).gkd.timing.cooldown);assertEquals(8,fallback.get(1).gkd.timing.maximum);
        List<Rule> defaults=imported(new JSONObject(),rule(0),rule(1).put("actionCdKey",0));
        assertEquals(1000,defaults.get(1).gkd.timing.cooldown);assertEquals(1000,defaults.get(1).gkd.timing.maximum);
    }
    @Test public void countAndCooldownCellsAreIndependentAndLazyMemberCannotEraseAttempt()throws Exception{
        List<Rule> rs=imported(new JSONObject().put("resetMatch","app"),
                rule(0).put("actionMaximum",3).put("actionCd",2000),
                rule(1).put("actionMaximumKey",0).put("actionMaximum",2).put("actionCd",0),
                rule(2).put("actionCdKey",0).put("actionCd",500).put("actionMaximum",1));
        GkdSharing.Runtime runtime=new GkdSharing.Runtime(rs);Rule a=rs.get(0),b=rs.get(1),c=rs.get(2);
        assertTrue(positive(runtime,a,1100));state(runtime,a,1100).attempted(1100);
        assertTrue(positive(runtime,b,1101));state(runtime,b,1101).attempted(1101); // count shared; cooldown NOT shared
        assertFalse(positive(runtime,b,1102)); // lazy B initialization did not clear A's count
        assertFalse(positive(runtime,c,1599));assertTrue(positive(runtime,c,1600));state(runtime,c,1600).attempted(1600);
        assertFalse(positive(runtime,c,2100)); // separate count reaches 1
        assertFalse(positive(runtime,a,3100)); // C updated A's shared cooldown, NOT its count
        assertTrue(positive(runtime,a,3600));state(runtime,a,3600).attempted(3600);
        assertFalse(positive(runtime,a,6000)); // shared count is now 3
    }
    @Test public void groupEpochEagerlyResetsBothCellsAndRejectsRollback()throws Exception{
        List<Rule> rs=imported(new JSONObject(),rule(0).put("actionMaximum",1).put("actionCd",5000),rule(1).put("actionMaximumKey",0).put("actionCdKey",0));
        GkdSharing.Runtime runtime=new GkdSharing.Runtime(rs);Rule a=rs.get(0),b=rs.get(1);
        assertTrue(positive(runtime,a,1100));state(runtime,a,1100).attempted(1100);assertFalse(positive(runtime,b,1200));
        GkdTiming.State next=runtime.state(b,0,2000);assertNotNull(next);assertTrue(next.positive(b.gkd.timing,0,2000));next.attempted(2000);
        GkdTiming.State sibling=runtime.state(a,1,2001);assertNotNull(sibling);assertFalse(sibling.positive(a.gkd.timing,1,2001));
        assertNull(runtime.state(a,10,1999));assertNull(runtime.state(a,1200,2200)); // old origin
        assertNull(runtime.state(a,-1,2200));assertNull(runtime.state(a,3000,2200));
    }
    @Test public void pendingPositivesArePerRuleAndMissingDoesNotResetSharedCounters()throws Exception{
        List<Rule> rs=imported(new JSONObject().put("actionDelay",200).put("actionCd",0).put("actionMaximum",1),rule(0),rule(1).put("actionMaximumKey",0));
        GkdSharing.Runtime runtime=new GkdSharing.Runtime(rs);Rule a=rs.get(0),b=rs.get(1);
        assertFalse(positive(runtime,a,1100));assertFalse(state(runtime,b,1300).ready(b.gkd.timing,300,1300));
        assertTrue(state(runtime,a,1300).ready(a.gkd.timing,300,1300));runtime.missing();
        assertFalse(state(runtime,a,1301).ready(a.gkd.timing,301,1301));assertFalse(positive(runtime,a,1301));
        assertTrue(positive(runtime,a,1501));state(runtime,a,1501).attempted(1501);runtime.missing();
        assertFalse(positive(runtime,b,1701));
    }
    @Test public void graphIsAtomicAndDanglingDuplicateMultiHopCyclesAndMixedResetReject()throws Exception{
        List<JSONObject[]> invalid=Arrays.asList(
            new JSONObject[]{rule(0),rule(1).put("actionCdKey",99)},
            new JSONObject[]{rule(0),rule(0).put("actionCdKey",0)},
            new JSONObject[]{rule(0),rule(1).put("actionCdKey",0),rule(2).put("actionCdKey",1)},
            new JSONObject[]{rule(0).put("actionCdKey",1),rule(1).put("actionCdKey",0)},
            new JSONObject[]{rule(0).put("resetMatch","app"),rule(1).put("actionCdKey",0)},
            new JSONObject[]{rule(0),rule(1).put("actionCdKey",0).put("preKeys",new JSONArray().put(0))},
            new JSONObject[]{rule(0),rule(1).put("actionCdKey",0).put("matches","[unknownProp=1]")},
            new JSONObject[]{rule(0),rule(1).put("actionCdKey",0).put("action","back")},
            new JSONObject[]{rule(0),rule(1).put("actionCdKey",0).put("actionDelay",-1)},
            new JSONObject[]{rule(0),new JSONObject().put("matches","[text='跳过广告']").put("actionCdKey",0)});
        for(JSONObject[] group:invalid){RuleImport.Report report=parse(source(new JSONObject(),group));
            assertTrue(report.summary().toString(),report.rules.isEmpty());assertEquals(group.length,report.considered);assertEquals(group.length,report.skipped);}
        List<JSONObject> large=new ArrayList<>();for(int i=0;i<33;i++)large.add(rule(i).put("actionCdKey",0));
        RuleImport.Report over=parse(source(new JSONObject(),large.toArray(new JSONObject[0])));assertEquals(33,over.skipped);assertTrue(over.rules.isEmpty());
    }
    @Test public void shadowedInvalidKeysAndValuesCannotDisappear()throws Exception{
        for(Object bad:new Object[]{JSONObject.NULL,"0",true,-1,0.5,2147483648L}){
            RuleImport.Report report=parse(source(new JSONObject().put("actionCdKey",bad),rule(0).put("actionCdKey",0),rule(1).put("actionCdKey",0)));
            assertTrue(String.valueOf(bad),report.rules.isEmpty());
            assertTrue(parse(source(new JSONObject(),rule(0),rule(1).put("actionMaximumKey",bad))).rules.isEmpty());
        }
        assertTrue(parse(source(new JSONObject().put("actionMaximum",-1),rule(0).put("actionMaximum",1),rule(1).put("actionMaximumKey",0).put("actionMaximum",1))).rules.isEmpty());
        JSONObject appTiming=source(new JSONObject(),rule(0),rule(1).put("actionCdKey",0));appTiming.getJSONArray("apps").getJSONObject(0).put("actionDelay",0);
        assertTrue(parse(appTiming).rules.isEmpty());
    }
    @Test public void groupDefaultsCanPointToSelfButDoNotEnableCrossGroupOrChainedSharing()throws Exception{
        List<Rule> rs=imported(new JSONObject().put("actionCdKey",0).put("actionMaximumKey",0),rule(0).put("actionCd",3000),rule(1));
        assertEquals(0,rs.get(0).gkd.sharing.members.get(0).cdKey);assertEquals(3000,rs.get(1).gkd.timing.cooldown);
        assertTrue(parse(source(new JSONObject().put("scopeKeys",new JSONArray().put(2)),rule(0),rule(1).put("actionCdKey",0))).rules.isEmpty());
    }
    @Test public void importsGetFreshScopesAndPackagesNeverShareByCoincidentKeys()throws Exception{
        JSONObject input=source(new JSONObject().put("actionCd",0).put("actionMaximum",1),rule(0),rule(1).put("actionMaximumKey",0));
        List<Rule> first=parse(input).rules,second=parse(input).rules;
        assertNotEquals(first.get(0).gkd.sharing.scope,second.get(0).gkd.sharing.scope);
        List<Rule> combined=new ArrayList<>(first);combined.addAll(second);
        // A package boundary is stronger than a copied scope. Duplicate local rule IDs are not identities.
        for(Rule r:first)combined.add(new Rule(r.id,"com.example.other",r.label,r.viewId,r.enabled,r.textOnly,r.gkd));
        GkdSharing.Runtime runtime=new GkdSharing.Runtime(combined);
        assertTrue(positive(runtime,first.get(0),1100));state(runtime,first.get(0),1100).attempted(1100);
        assertFalse(positive(runtime,first.get(1),1101));assertTrue(positive(runtime,second.get(1),1101));assertTrue(positive(runtime,combined.get(5),1101));
    }
    @Test public void missingDuplicateOrConflictingDefinitionsFailClosedAndDisabledDefinitionsRemainPresent()throws Exception{
        List<Rule> rs=imported(new JSONObject(),rule(0),rule(1).put("actionCdKey",0));
        assertNotNull(new GkdSharing.Runtime(rs).state(rs.get(1),100,1100)); // imports default disabled, graph still complete
        assertNull(new GkdSharing.Runtime(Collections.singletonList(rs.get(1))).state(rs.get(1),100,1100));
        List<Rule> duplicate=new ArrayList<>(rs);duplicate.add(rs.get(0));assertNull(new GkdSharing.Runtime(duplicate).state(rs.get(1),100,1100));
        JSONObject changed=rs.get(0).gkd.json();changed.getJSONObject("sharing").getJSONArray("members").getJSONObject(0).getJSONArray("timing").getJSONObject(2).put("actionCd",23);
        Rule bad=new Rule("changed",rs.get(0).packageName,"GKD 条件","",false,true,new GkdSpec(changed));
        assertNull(new GkdSharing.Runtime(Arrays.asList(bad,rs.get(1))).state(rs.get(1),100,1100));
    }
    @Test public void backupPreservesGraphsAndVersionBoundariesWithoutEnablingAnything()throws Exception{
        List<Rule> rs=imported(new JSONObject(),rule(0),rule(1).put("actionMaximumKey",0));
        Config config=new Config();config.master=true;config.rules.addAll(rs);Config restored=Config.fromImport(config.toJson().toString());
        assertFalse(restored.master);assertEquals(2,restored.rules.size());
        for(int i=0;i<2;i++){
            Rule rule=restored.rules.get(i);assertFalse(rule.enabled);assertEquals("gkd-reference-v5",rule.gkd.json().getString("engine"));
            assertEquals(rs.get(i).gkd.sharing.signature,rule.gkd.sharing.signature);
            for(String engine:Arrays.asList("gkd-reference-v1","gkd-reference-v2","gkd-reference-v3","gkd-reference-v4")){
                try{new GkdSpec(rule.gkd.json().put("engine",engine));fail(engine);}catch(IllegalArgumentException|JSONException expected){}
            }
        }
        Rule r=restored.rules.get(1);assertNotNull(new GkdSharing.Runtime(restored.rules).state(r,100,1100));
        // SDK-free entry is deliberately unchanged: it can still accept the independent donor,
        // but must reject the borrower rather than drop its key or silently create shared execution.
        RuleImport.Report legacy=RuleImport.parse(source(new JSONObject(),rule(0),rule(1).put("actionCdKey",0)).toString(),Collections.emptyList());
        assertEquals(1,legacy.rules.size());assertEquals(1,legacy.skipped);assertNull(legacy.rules.get(0).gkd.sharing);
    }
    @Test public void malformedStoredGraphsAndExtraFieldsRejectRatherThanDowngrade()throws Exception{
        Rule r=imported(new JSONObject(),rule(0),rule(1).put("actionCdKey",0)).get(0);
        for(String field:Arrays.asList("scope","key","members")){
            JSONObject data=r.gkd.json();data.getJSONObject("sharing").remove(field);
            try{new GkdSpec(data);fail(field);}catch(IllegalArgumentException|JSONException expected){}
        }
        for(Object bad:new Object[]{JSONObject.NULL,"",new JSONArray(),new JSONObject().put("scope","abc")}){
            try{new GkdSpec(r.gkd.json().put("sharing",bad));fail(String.valueOf(bad));}catch(IllegalArgumentException|JSONException expected){}
        }
        JSONObject extra=r.gkd.json();extra.getJSONObject("sharing").getJSONArray("members").getJSONObject(0).put("preKeys",new JSONArray().put(1));
        try{new GkdSpec(extra);fail();}catch(IllegalArgumentException|JSONException expected){}
        try{new GkdSpec(r.gkd.json().put("timing",r.gkd.timing.json()));fail();}catch(IllegalArgumentException|JSONException expected){}
    }
}
