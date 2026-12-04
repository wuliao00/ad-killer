package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class GkdQueryScopeTest {
    private JSONObject rule()throws Exception{return new JSONObject().put("matches","[text='跳过广告']");}
    private JSONObject source(JSONObject group,JSONObject...rules)throws Exception{
        JSONArray values=new JSONArray();for(JSONObject rule:rules)values.put(rule);
        return new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id","com.example.test")
                .put("groups",new JSONArray().put(group.put("rules",values)))));
    }
    private RuleImport.Report parse(JSONObject input)throws Exception{
        return RuleImport.parseForApps(input.toString(),Collections.emptyList(),null,SnapshotSelectors::validate);
    }
    private GkdSpec spec(boolean matchRoot)throws Exception{
        RuleImport.Report report=parse(source(new JSONObject(),rule().put("matchRoot",matchRoot)));
        assertEquals(report.summary().toString(),1,report.rules.size());return report.rules.get(0).gkd;
    }
    @Test public void ruleOverridesGroupAndExplicitFalseIsLossless()throws Exception{
        RuleImport.Report report=parse(source(new JSONObject().put("matchRoot",true),rule(),rule().put("matchRoot",false),rule().put("matchRoot",true)));
        assertEquals(3,report.rules.size());boolean[] expected={true,false,true};
        for(int i=0;i<3;i++){
            Rule r=report.rules.get(i);assertFalse(r.enabled);assertTrue(r.gkd.reference);assertTrue(r.gkd.compound);
            assertEquals(expected[i],r.gkd.queryScope.matchRoot);assertEquals("gkd-reference-v7",r.gkd.json().getString("engine"));
            assertTrue(r.gkd.queryScope.json().getJSONObject(0).getBoolean("matchRoot"));
        }
        assertFalse(new GkdQueryScope(new JSONArray().put(new JSONObject()).put(new JSONObject())).matchRoot);
        assertNull(parse(source(new JSONObject(),rule())).rules.get(0).gkd.queryScope);
        assertFalse(spec(false).queryScope.matchRoot);
    }
    @Test public void invalidShadowedScopeAndNonstandardAppScopeCannotDisappear()throws Exception{
        for(Object bad:new Object[]{JSONObject.NULL,"true",0,1,new JSONArray(),new JSONObject()}){
            assertTrue(String.valueOf(bad),parse(source(new JSONObject().put("matchRoot",bad),rule().put("matchRoot",false))).rules.isEmpty());
            assertTrue(String.valueOf(bad),parse(source(new JSONObject(),rule().put("matchRoot",bad))).rules.isEmpty());
        }
        JSONObject app=source(new JSONObject(),rule().put("matchRoot",true));
        app.getJSONArray("apps").getJSONObject(0).put("matchRoot",false);assertTrue(parse(app).rules.isEmpty());
    }
    @Test public void scopeWrapsOrderTimingAndSharedGraphWithoutChangingAuthority()throws Exception{
        RuleImport.Report report=parse(source(new JSONObject().put("matchRoot",true).put("order",9).put("actionDelay",200),
                rule().put("key",0).put("actionMaximum",0),rule().put("key",1).put("actionMaximumKey",0).put("order",-2).put("matchRoot",false)));
        assertEquals(2,report.rules.size());Rule b=report.rules.get(1);GkdSpec s=b.gkd;
        assertFalse(s.queryScope.matchRoot);assertEquals(-2,s.order.value);assertEquals(200,s.timing.actionDelay);assertEquals(0,s.timing.maximum);
        assertEquals("gkd-reference-v6",s.json().getJSONObject("base").getString("engine"));
        assertEquals("gkd-reference-v5",s.json().getJSONObject("base").getJSONObject("base").getString("engine"));
        GkdTiming.State state=new GkdSharing.Runtime(report.rules).state(b,0,1000);assertNotNull(state);assertFalse(state.eligible(s.timing,0,1000));
        assertNull(new GkdSharing.Runtime(Collections.singletonList(b)).state(b,0,1000));
        List<Rule> enabled=new ArrayList<>();for(Rule r:report.rules)enabled.add(new Rule(r.id,r.packageName,r.label,"",true,true,r.gkd));
        RuleIndex index=new RuleIndex(b.packageName,enabled);assertTrue(index.orderedSubscriptions);assertSame(enabled.get(1),index.subscriptionRules.get(0));
    }
    @Test public void malformedScopeRejectsAnEntireSharedGroupRatherThanDroppingBorrower()throws Exception{
        RuleImport.Report report=parse(source(new JSONObject().put("matchRoot","true"),rule().put("key",0).put("matchRoot",false),
                rule().put("key",1).put("actionCdKey",0).put("matchRoot",false)));
        assertTrue(report.rules.isEmpty());assertEquals(2,report.skipped);
    }
    @Test public void roundTripPreservesWireFlagsAndNativeBackupMasterOffContract()throws Exception{
        Rule imported=parse(source(new JSONObject().put("matchRoot",true),rule().put("order",-7))).rules.get(0);
        Config config=new Config();config.master=true;config.rules.add(imported);
        Config restored=Config.fromImport(config.toJson().toString());assertFalse(restored.master);assertFalse(restored.rules.get(0).enabled);
        assertEquals(imported.gkd.json().toString(),restored.rules.get(0).gkd.json().toString());
        config.rules.clear();config.rules.add(new Rule(imported.id,imported.packageName,imported.label,"",true,true,imported.gkd));
        restored=Config.fromImport(config.toJson().toString());assertFalse(restored.master);assertTrue(restored.rules.get(0).enabled);
    }
    @Test public void versionsCannotDowngradeReorderOrRecursivelyNestEnvelopes()throws Exception{
        JSONObject original=spec(true).json();
        List<JSONObject> invalid=new ArrayList<>();
        for(String version:Arrays.asList("gkd-reference-v1","gkd-reference-v2","gkd-reference-v3","gkd-reference-v4","gkd-reference-v5","gkd-reference-v6","gkd-reference-v8"))
            invalid.add(new JSONObject(original.toString()).put("engine",version));
        invalid.add(new JSONObject(original.toString()).put("base",original));
        invalid.add(new JSONObject(original.toString()).put("base",new JSONObject().put("selector","[text='跳过广告']")));
        invalid.add(new JSONObject(original.toString()).put("unknown",true));
        invalid.add(new JSONObject(original.toString()).put("queryScope",new JSONArray()));
        invalid.add(new JSONObject().put("engine","gkd-reference-v6").put("base",original).put("order",new JSONArray().put(new JSONObject()).put(new JSONObject())));
        for(JSONObject value:invalid){try{new GkdSpec(value);fail(value.toString());}catch(IllegalArgumentException|JSONException expected){}}
        for(String field:Arrays.asList("base","queryScope")){
            JSONObject value=new JSONObject(original.toString());value.remove(field);
            try{new GkdSpec(value);fail(field);}catch(IllegalArgumentException|JSONException expected){}
        }
    }
    @Test public void scopeDoesNotGrantPrerequisitesPriorityBackOrLegacyCompilerFallback()throws Exception{
        for(String field:Arrays.asList("preKeys","scopeKeys","priorityTime","forcedTime"))
            assertTrue(field,parse(source(new JSONObject(),rule().put("matchRoot",true).put(field,1))).rules.isEmpty());
        assertTrue(parse(source(new JSONObject(),rule().put("matchRoot",true).put("action","back"))).rules.isEmpty());
        assertTrue(RuleImport.parse(source(new JSONObject(),rule().put("matchRoot",false)).toString(),Collections.emptyList()).rules.isEmpty());
        assertTrue(RuleImport.parse(source(new JSONObject().put("matchRoot",true),rule()).toString(),Collections.emptyList()).rules.isEmpty());
    }
    @Test public void inputAndOutputJsonAreDefensiveCopies()throws Exception{
        JSONObject input=spec(true).json();GkdSpec original=new GkdSpec(input);
        input.getJSONArray("queryScope").getJSONObject(1).put("matchRoot",false);
        original.queryScope.json().getJSONObject(1).put("matchRoot",false);
        original.json().getJSONArray("queryScope").getJSONObject(1).put("matchRoot",false);
        assertTrue(original.queryScope.matchRoot);assertTrue(original.json().getJSONArray("queryScope").getJSONObject(1).getBoolean("matchRoot"));
        assertTrue(original.contextMatches("com.example.test",null,1,100));assertFalse(original.matches(new NodeSelector.Node(),"com.example.test",null,1,100));
    }
    private SnapshotSelectors.Node node(int parent,String text){
        Map<String,Object> attrs=new LinkedHashMap<>();
        for(String key:Arrays.asList("id","vid","desc"))attrs.put(key,null);
        attrs.put("name","android.widget.Button");attrs.put("text",text);
        for(String key:Arrays.asList("clickable","focusable","checkable","checked","editable","longClickable","visibleToUser"))attrs.put(key,false);
        for(String key:Arrays.asList("left","top","right","bottom","width","height"))attrs.put(key,0);
        return new SnapshotSelectors.Node(parent,attrs);
    }
    @Test public void queryStartIsNotRootOnlyAndNegativeQueriesUseTheSameFullTree()throws Exception{
        List<SnapshotSelectors.Node> tree=Arrays.asList(node(-1,"root"),node(0,"跳过广告"));
        for(boolean flag:new boolean[]{true,false}){
            GkdSpec s=spec(flag);
            assertEquals(1,SnapshotSelectors.matchRule(s.positiveMatches,s.anyMatches,s.excludeMatches,s.excludeAllMatches,tree,10000,50000000L));
            assertEquals(-1,SnapshotSelectors.matchRule(s.positiveMatches,s.anyMatches,Collections.singletonList("[text='root']"),s.excludeAllMatches,tree,10000,50000000L));
            assertEquals(-1,SnapshotSelectors.matchRule(Collections.singletonList("[parent=null && text='跳过广告']"),s.anyMatches,s.excludeMatches,s.excludeAllMatches,tree,10000,50000000L));
        }
    }
}
