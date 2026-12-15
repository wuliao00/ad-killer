package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class GkdActivityScopeTest {
    private static final String PKG="com.example.test",PAGE=PKG+".Page";
    private JSONObject rule()throws Exception{return new JSONObject().put("matches","[text='跳过广告']");}
    private JSONObject source(JSONObject group,JSONObject...rules)throws Exception{
        JSONArray values=new JSONArray();for(JSONObject r:rules)values.put(new JSONObject(r.toString()));
        return new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id",PKG)
                .put("groups",new JSONArray().put(new JSONObject(group.toString()).put("rules",values)))));
    }
    private RuleImport.Report parse(JSONObject source)throws Exception{return RuleImport.parseForApps(source.toString(),Collections.emptyList(),null,SnapshotSelectors::validate);}
    private GkdActivityScope scope(JSONObject group,JSONObject rule)throws Exception{return new GkdActivityScope(new JSONArray().put(group).put(rule));}
    private JSONObject include(Object value)throws Exception{return new JSONObject().put("activityIds",value);}
    private Rule enabled(Rule r){return new Rule(r.id,r.packageName,r.label,r.viewId,true,true,r.gkd);}
    @Test public void prefixesAreRawStartsWithNotExactOrRegex()throws Exception{
        GkdActivityScope s=scope(include(".Page"),new JSONObject());
        assertTrue(s.matches(PKG,PAGE));assertTrue(s.matches(PKG,PAGE+"Detail"));assertTrue(s.matches(PKG,PAGE+"$Inner"));
        assertFalse(s.matches(PKG,PKG+".OtherPage"));assertFalse(s.matches(PKG,PAGE.toLowerCase(Locale.ROOT)));
        assertFalse(s.matches(PKG,null));assertFalse(s.matches(PKG,".Page"));assertFalse(s.matches(PKG,"other.app.Page"));
        assertTrue(scope(include(PKG+".feature."),new JSONObject()).matches(PKG,PKG+".feature.Page"));
        assertFalse(scope(include("Page"),new JSONObject()).matches(PKG,PAGE));
    }
    @Test public void inclusionAndExclusionOverrideIndependently()throws Exception{
        JSONObject group=include(".Never").put("excludeActivityIds",".PageBlocked");
        GkdActivityScope child=scope(group,include(".Page"));
        assertTrue(child.matches(PKG,PAGE));assertFalse(child.matches(PKG,PAGE+"BlockedDetail"));
        GkdActivityScope onlyExclude=scope(include(".Page").put("excludeActivityIds",".Page"),new JSONObject().put("excludeActivityIds",new JSONArray()));
        assertTrue(onlyExclude.matches(PKG,PAGE));assertFalse(onlyExclude.matches(PKG,PKG+".Other"));
        assertFalse(scope(group,new JSONObject().put("excludeActivityIds",new JSONArray())).matches(PKG,PAGE));
    }
    @Test public void emptyIncludesMeanUnrestrictedButUnknownActivityStillRefuses()throws Exception{
        GkdActivityScope empty=scope(include(".Never"),include(new JSONArray()));
        assertTrue(empty.matches(PKG,PAGE));assertTrue(empty.matches(PKG,PKG+".Other"));assertFalse(empty.matches(PKG,null));
        assertFalse(empty.matches(PKG,PKG+".Bad..Name"));assertFalse(empty.matches(PKG,PKG+".Page."));
        GkdActivityScope exclusion=scope(include(new JSONArray()).put("excludeActivityIds",".Page"),new JSONObject());
        assertFalse(exclusion.matches(PKG,PAGE));assertTrue(exclusion.matches(PKG,PKG+".Other"));
    }
    @Test public void invalidShadowedValuesTypesAndBudgetsAreNotDiscarded()throws Exception{
        List<Object> invalid=Arrays.asList(JSONObject.NULL,1,true,new JSONObject(),"",".",".*",".Page[0]",".Bad..Name"," .Page",new JSONArray().put(1));
        for(String key:Arrays.asList("activityIds","excludeActivityIds"))for(Object value:invalid){
            JSONObject group=new JSONObject().put(key,value);
            assertTrue(String.valueOf(value),parse(source(group,rule().put(key,new JSONArray()))).rules.isEmpty());
            assertTrue(String.valueOf(value),parse(source(new JSONObject(),rule().put(key,value))).rules.isEmpty());
        }
        JSONArray list=new JSONArray();for(int i=0;i<100;i++)list.put(".Page"+i);
        assertTrue(scope(include(list),new JSONObject()).matches(PKG,PAGE+"99"));
        list.put(".Extra");assertTrue(parse(source(include(list),rule().put("activityIds",new JSONArray()))).rules.isEmpty());
        String max="A"+String.join("",Collections.nCopies(249,"a"));scope(include(max),new JSONObject());
        assertTrue(parse(source(include(max+"a"),rule())).rules.isEmpty());
    }
    @Test public void oldExactIntersectionWireNeverBecomesPrefixSemantics()throws Exception{
        JSONObject old=new JSONObject().put("engine","gkd-reference-v1").put("selector","[text='跳过广告']").put("windowMs",10000)
                .put("contexts",new JSONArray().put(include(new JSONArray().put(".Page"))));
        GkdSpec stored=new GkdSpec(old);assertNull(stored.activityScope);
        assertTrue(stored.contextMatches(PKG,PAGE,1,1));assertFalse(stored.contextMatches(PKG,PAGE+"Detail",1,1));
        old.put("contexts",new JSONArray().put(include(new JSONArray().put(".Page"))).put(include(new JSONArray().put(".Other"))));
        assertFalse(new GkdSpec(old).contextMatches(PKG,PAGE,1,1));
        Rule modern=parse(source(include(".Page"),rule())).rules.get(0);
        assertFalse(modern.enabled);assertTrue(modern.gkd.reference);assertNotNull(modern.gkd.activityScope);
        assertEquals("gkd-reference-v12",modern.gkd.json().getString("engine"));
        assertTrue(modern.gkd.contextMatches(PKG,PAGE+"Detail",1,1));
        Rule oldImport=RuleImport.parse(source(include(".Page"),rule()).toString(),Collections.emptyList()).rules.get(0);
        assertNull(oldImport.gkd.activityScope);assertFalse(oldImport.gkd.contextMatches(PKG,PAGE+"Detail",1,1));
    }
    @Test public void appLayerActivityConditionsRejectInExtendedImportOnly()throws Exception{
        JSONObject document=source(new JSONObject(),rule());document.getJSONArray("apps").getJSONObject(0).put("activityIds",".Page");
        assertTrue(parse(document).rules.isEmpty());assertEquals(1,RuleImport.parse(document.toString(),Collections.emptyList()).rules.size());
        JSONObject mixed=source(include(".Page"),rule());mixed.getJSONArray("apps").getJSONObject(0).put("excludeActivityIds",new JSONArray());
        assertTrue(parse(mixed).rules.isEmpty());
    }
    @Test public void allExistingWrappersAndVersionConditionsRemainConjunctions()throws Exception{
        JSONObject group=include(".Page").put("versionCode",new JSONObject().put("minimum",2)).put("versionName",new JSONObject().put("pattern","v.*")).put("matchRoot",true).put("order",-7);
        GkdSpec s=parse(source(group,rule())).rules.get(0).gkd;
        assertNotNull(s.activityScope);assertNotNull(s.versionCode);assertTrue(s.versionName.patternSchema);assertTrue(s.queryScope.matchRoot);assertEquals(-7,s.order.value);
        assertTrue(s.contextMatches(PKG,PAGE+"Detail",2,"v2",1));assertFalse(s.contextMatches(PKG,PAGE,1,"v2",1));
        assertFalse(s.contextMatches(PKG,PAGE,2,"other",1));assertFalse(s.contextMatches(PKG,null,2,"v2",1));
        assertFalse(s.contextMatches(PKG,PAGE,2,"v2",10001));assertFalse(s.contextMatches(PKG,PAGE,2,"v2",-1));
        JSONObject payload=s.json();for(String engine:Arrays.asList("gkd-reference-v12","gkd-reference-v10","gkd-reference-v11","gkd-reference-v7","gkd-reference-v6")){
            assertEquals(engine,payload.getString("engine"));payload=payload.getJSONObject("base");
        }
        assertEquals("gkd-reference-v2",payload.getString("engine"));
        for(int i=0;i<payload.getJSONArray("contexts").length();i++)assertFalse(payload.getJSONArray("contexts").getJSONObject(i).has("activityIds"));
    }
    @Test public void wireBackupAndReadOnlyDescriptionKeepOriginalConditions()throws Exception{
        Rule r=parse(source(include(".Page"),rule())).rules.get(0);JSONObject wire=r.gkd.json();
        GkdSpec copy=new GkdSpec(wire);wire.getJSONArray("activity").getJSONObject(0).put("activityIds",".Other");
        copy.activityScope.json().getJSONObject(0).put("activityIds",".Other");
        assertTrue(copy.contextMatches(PKG,PAGE+"Detail",1,1));assertFalse(copy.contextMatches(PKG,PKG+".Other",1,1));
        assertTrue(copy.description().contains(".Page"));assertFalse(copy.expression().contains("activityIds"));
        Config c=new Config();c.master=true;c.rules.add(r);Config restored=Config.fromImport(c.toJson().toString());
        assertFalse(restored.master);assertFalse(restored.rules.get(0).enabled);assertEquals(r.gkd.json().toString(),restored.rules.get(0).gkd.json().toString());
    }
    @Test public void malformedNestingDowngradeAndMixedLegacyConditionsReject()throws Exception{
        JSONObject wire=parse(source(include(".Page"),rule())).rules.get(0).gkd.json();
        List<JSONObject> bad=new ArrayList<>();
        for(int version=1;version<=11;version++)bad.add(new JSONObject(wire.toString()).put("engine","gkd-reference-v"+version));
        bad.add(new JSONObject(wire.toString()).put("base",wire));bad.add(new JSONObject(wire.toString()).put("extra",true));
        bad.add(new JSONObject(wire.toString()).put("activity",new JSONArray().put(new JSONObject()).put(new JSONObject())));
        JSONObject mixed=new JSONObject(wire.toString());mixed.getJSONObject("base").getJSONArray("contexts").getJSONObject(0).put("activityIds",new JSONArray().put(".Page"));bad.add(mixed);
        for(JSONObject value:bad)try{new GkdSpec(value);fail(value.toString());}catch(IllegalArgumentException|JSONException expected){}
        for(JSONArray layers:Arrays.asList(new JSONArray(),new JSONArray().put(new JSONObject()),new JSONArray().put(1).put(new JSONObject())))
            try{new GkdActivityScope(layers);fail();}catch(IllegalArgumentException|JSONException expected){}
    }
    @Test public void sharedApplicabilitySignaturesMustAgreeAtImportAndRuntime()throws Exception{
        JSONObject a=rule().put("key",0).put("actionMaximumKey",1),b=rule().put("key",1).put("actionMaximumKey",0);
        RuleImport.Report report=parse(source(include(".Page"),a,b));assertEquals(2,report.rules.size());
        Rule first=enabled(report.rules.get(0)),second=enabled(report.rules.get(1));assertNotNull(new GkdSharing.Runtime(Arrays.asList(first,second)).state(first,1,101));
        assertTrue(parse(source(include(".Page"),a,b.put("activityIds",".Other"))).rules.isEmpty());
        JSONObject changed=second.gkd.json();changed.getJSONArray("activity").getJSONObject(0).put("activityIds",".Other");
        Rule conflict=new Rule(second.id,second.packageName,second.label,second.viewId,true,true,new GkdSpec(changed));
        assertNull(new GkdSharing.Runtime(Arrays.asList(first,conflict)).state(first,1,101));
    }
    @Test public void signaturesIgnoreOrderDuplicatesAndShadowedValidValues()throws Exception{
        GkdActivityScope a=scope(include(".Unused").put("excludeActivityIds",new JSONArray().put(".Bad").put(".Worse")),
                include(new JSONArray().put(".Page").put(".Other").put(".Page")));
        GkdActivityScope b=scope(include(new JSONArray().put(".Other").put(".Page")),
                new JSONObject().put("excludeActivityIds",new JSONArray().put(".Worse").put(".Bad")));
        assertEquals(a.signature,b.signature);
        assertNotEquals(a.signature,scope(include(".Page"),new JSONObject()).signature);
    }
    @Test public void observationRevokesUnknownStateAndDifferentWindowWithoutLegacyFallback() {
        GkdActivityScope.Observation o=new GkdActivityScope.Observation();assertNull(o.get(PKG,1));
        o.observe(PKG,PAGE,1,true);assertEquals(PAGE,o.get(PKG,1));
        o.observe(PKG,null,1,false);assertEquals(PAGE,o.get(PKG,1));
        o.observe(PKG,null,1,true);assertNull(o.get(PKG,1));
        o.observe(PKG,PAGE,1,true);o.observe(PKG,null,2,false);assertNull(o.get(PKG,2));assertNull(o.get(PKG,1));
        o.observe(PKG,PAGE,2,true);o.observe(PKG,"android.widget.FrameLayout",2,true);assertNull(o.get(PKG,2));
        o.observe(PKG,PAGE,2,true);assertNull(o.get("other.app",2));o.clear();assertNull(o.get(PKG,2));
        o.observe(PKG,PAGE,-1,true);assertNull(o.get(PKG,-1));
    }
    @Test public void seededFieldwiseOverrideMatchesIndependentPrefixOracle()throws Exception{
        Random random=new Random(0xAC712);
        for(int i=0;i<400;i++){
            String gp=".Page"+random.nextInt(3),rp=".Page"+random.nextInt(3),ge=".Page"+random.nextInt(3),re=".Page"+random.nextInt(3);
            boolean overrideInclude=random.nextBoolean(),overrideExclude=random.nextBoolean(),empty=random.nextBoolean();
            JSONObject group=include(gp).put("excludeActivityIds",ge),rule=new JSONObject();
            if(overrideInclude)rule.put("activityIds",empty?new JSONArray():rp);if(overrideExclude)rule.put("excludeActivityIds",empty?new JSONArray():re);
            String value=PKG+".Page"+random.nextInt(3)+"Detail";
            String inc=overrideInclude?(empty?null:rp):gp,exc=overrideExclude?(empty?null:re):ge;
            boolean expected=(inc==null || value.startsWith(PKG+inc)) && (exc==null || !value.startsWith(PKG+exc));
            assertEquals("oracle="+i,expected,scope(group,rule).matches(PKG,value));
        }
    }
}
