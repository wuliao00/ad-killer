package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class GkdVersionNameTest {
    private JSONObject rule()throws Exception{return new JSONObject().put("matches","[text='跳过广告']");}
    private JSONObject source(JSONObject group,JSONObject...rules)throws Exception{
        JSONArray values=new JSONArray();for(JSONObject r:rules)values.put(r);
        return new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id","com.example.test")
                .put("groups",new JSONArray().put(new JSONObject(group.toString()).put("rules",values)))));
    }
    private RuleImport.Report parse(JSONObject source)throws Exception{
        return RuleImport.parseForApps(source.toString(),Collections.emptyList(),null,SnapshotSelectors::validate);
    }
    private GkdVersionName matcher(JSONObject group,JSONObject rule)throws Exception{
        return new GkdVersionName(new JSONArray().put(group).put(rule));
    }
    private Rule enabled(Rule r){return new Rule(r.id,r.packageName,r.label,r.viewId,true,true,r.gkd);}
    @Test public void exactLiteralIncludeExclusionAndUnknownMetadata()throws Exception{
        GkdVersionName n=matcher(new JSONObject().put("versionNames",new JSONArray().put("1.0").put(" 1.0 ").put("").put("日本語β"))
                .put("excludeVersionNames"," 1.0 "),new JSONObject());
        assertTrue(n.matches("1.0"));assertTrue(n.matches(""));assertTrue(n.matches("日本語β"));assertFalse(n.matches(" 1.0 "));
        assertFalse(n.matches("1.0.1"));assertFalse(n.matches(null));assertFalse(n.matches("日本語Β"));
        GkdVersionName literal=matcher(new JSONObject().put("versionNames","1.*"),new JSONObject());
        assertTrue(literal.matches("1.*"));assertFalse(literal.matches("1.2"));
    }
    @Test public void wholeRuleOverridesGroupInsteadOfMergingFields()throws Exception{
        JSONObject group=new JSONObject().put("versionName",new JSONObject().put("include","1").put("exclude","2"));
        GkdVersionName inherited=matcher(group,new JSONObject());assertTrue(inherited.matches("1"));assertFalse(inherited.matches("2"));
        GkdVersionName override=matcher(group,new JSONObject().put("versionName",new JSONObject().put("exclude","1")));
        assertFalse(override.matches("1"));assertTrue(override.matches("2"));assertTrue(override.matches("3"));
        GkdVersionName empty=matcher(group,new JSONObject().put("versionName",new JSONObject()));
        assertTrue(empty.matches("1"));assertTrue(empty.matches("2"));assertFalse(empty.matches(null));
        GkdVersionName legacyOverride=matcher(group,new JSONObject().put("excludeVersionNames",new JSONArray()));
        assertTrue(legacyOverride.matches("2"));
    }
    @Test public void emptyIncludeDeniesAllButAbsentIncludeDoesNot()throws Exception{
        for(JSONObject layer:Arrays.asList(new JSONObject().put("versionNames",new JSONArray()),new JSONObject().put("versionName",new JSONObject().put("include",new JSONArray())))){
            GkdVersionName n=matcher(layer,new JSONObject());assertFalse(n.matches(""));assertFalse(n.matches("1"));assertFalse(n.matches(null));
        }
        assertTrue(matcher(new JSONObject().put("excludeVersionNames",new JSONArray()),new JSONObject()).matches(""));
        assertFalse(matcher(new JSONObject().put("versionName",new JSONObject().put("include","1").put("exclude","1")),new JSONObject()).matches("1"));
    }
    @Test public void importIsExplicitV9DisabledAndDoesNotReinterpretOldSchemas()throws Exception{
        Rule r=parse(source(new JSONObject().put("versionNames","1.0"),rule())).rules.get(0);
        assertFalse(r.enabled);assertTrue(r.gkd.reference);assertTrue(r.gkd.compound);
        assertEquals("gkd-reference-v9",r.gkd.json().getString("engine"));assertEquals("gkd-reference-v2",r.gkd.json().getJSONObject("base").getString("engine"));
        assertTrue(r.gkd.contextMatches(r.packageName,null,1,"1.0",100));
        assertFalse(r.gkd.contextMatches(r.packageName,null,1,100));assertFalse(r.gkd.contextMatches(r.packageName,null,1,null,100));
        assertFalse(r.gkd.contextMatches(r.packageName,null,1,"2.0",100));assertFalse(r.gkd.contextMatches(r.packageName,null,1,"1.0",10001));
        assertFalse(r.gkd.matches(new NodeSelector.Node(),r.packageName,null,1,100));
        assertTrue(RuleImport.parse(source(new JSONObject().put("versionNames","1.0"),rule()).toString(),Collections.emptyList()).rules.isEmpty());
        assertNull(parse(source(new JSONObject(),rule())).rules.get(0).gkd.versionName);
    }
    @Test public void codeActivityTimeAndNamesAllMustMatch()throws Exception{
        GkdSpec s=parse(source(new JSONObject().put("versionNames","v1").put("versionCodes",3).put("activityIds",".Page"),rule())).rules.get(0).gkd;
        assertTrue(s.contextMatches("com.example.test","com.example.test.Page",3,"v1",1));
        assertFalse(s.contextMatches("com.example.test","com.example.test.Other",3,"v1",1));
        assertFalse(s.contextMatches("com.example.test",null,3,"v1",1));assertFalse(s.contextMatches("com.example.test","com.example.test.Page",4,"v1",1));
        assertFalse(s.contextMatches("com.example.test","com.example.test.Page",3,"V1",1));assertFalse(s.contextMatches("com.example.test","com.example.test.Page",3,"v1",-1));
    }
    @Test public void shadowedInvalidAndMixedConditionsNeverDisappear()throws Exception{
        List<JSONObject> invalid=new ArrayList<>();
        for(Object value:Arrays.asList(JSONObject.NULL,1,true,new JSONObject(),new JSONArray().put(1)))invalid.add(new JSONObject().put("versionNames",value));
        for(Object value:Arrays.asList(JSONObject.NULL,"1",true,new JSONArray()))invalid.add(new JSONObject().put("versionName",value));
        try{matcher(new JSONObject().put("versionName",new JSONObject().put("pattern","1.*")),new JSONObject());fail("v9 must remain exact-only");}
        catch(IllegalArgumentException expected){}
        invalid.add(new JSONObject().put("versionName",new JSONObject().put("unknown",true)));
        invalid.add(new JSONObject().put("versionName",new JSONObject().put("include",JSONObject.NULL)));
        invalid.add(new JSONObject().put("versionName",new JSONObject()).put("versionNames","1"));
        for(JSONObject layer:invalid){
            assertTrue(layer.toString(),parse(source(layer,rule().put("versionName",new JSONObject()))).rules.isEmpty());
            JSONObject definition=rule();Iterator<String> keys=layer.keys();while(keys.hasNext()){String k=keys.next();definition.put(k,layer.get(k));}
            assertTrue(layer.toString(),parse(source(new JSONObject(),definition)).rules.isEmpty());
        }
        JSONObject app=source(new JSONObject(),rule().put("versionNames","1"));app.getJSONArray("apps").getJSONObject(0).put("versionNames","1");
        assertTrue(parse(app).rules.isEmpty());
    }
    @Test public void listAndStringBudgetsAreStrictIncludingShadowedData()throws Exception{
        JSONArray list=new JSONArray();for(int i=0;i<100;i++)list.put("v"+i);
        assertTrue(matcher(new JSONObject().put("versionNames",list),new JSONObject()).matches("v99"));
        list.put("extra");assertTrue(parse(source(new JSONObject().put("versionNames",list),rule().put("versionName",new JSONObject()))).rules.isEmpty());
        String max=String.join("",Collections.nCopies(256,"a"));
        assertTrue(matcher(new JSONObject().put("versionNames",max),new JSONObject()).matches(max));
        assertFalse(matcher(new JSONObject().put("versionName",new JSONObject()),new JSONObject()).matches(max+"a"));
        assertTrue(parse(source(new JSONObject(),rule().put("versionNames",max+"a"))).rules.isEmpty());
    }
    @Test public void wireRoundTripIsImmutableAndBackupRemainsPaused()throws Exception{
        JSONObject group=new JSONObject().put("versionNames","原文 v1");
        Rule r=parse(source(group,rule().put("order",-3).put("matchRoot",true))).rules.get(0);assertFalse(group.has("rules"));
        JSONObject wire=r.gkd.json();GkdSpec copy=new GkdSpec(wire);
        wire.getJSONArray("versionName").getJSONObject(0).put("versionNames","changed");
        copy.versionName.json().getJSONObject(0).put("versionNames","changed");
        assertTrue(copy.contextMatches(r.packageName,null,1,"原文 v1",1));assertFalse(copy.contextMatches(r.packageName,null,1,"changed",1));
        Config c=new Config();c.master=true;c.rules.add(r);Config restored=Config.fromImport(c.toJson().toString());
        assertFalse(restored.master);assertFalse(restored.rules.get(0).enabled);assertEquals(r.gkd.json().toString(),restored.rules.get(0).gkd.json().toString());
        assertNotNull(copy.order);assertTrue(copy.queryScope.matchRoot);assertEquals(-3,copy.order.value);
    }
    @Test public void nestingDowngradeAndMissingMarkerRefuseInsteadOfDroppingNames()throws Exception{
        JSONObject wire=parse(source(new JSONObject().put("versionNames","v1"),rule().put("order",1).put("matchRoot",false))).rules.get(0).gkd.json();
        List<JSONObject> invalid=new ArrayList<>();
        for(int version=1;version<=8;version++)invalid.add(new JSONObject(wire.toString()).put("engine","gkd-reference-v"+version));
        invalid.add(new JSONObject(wire.toString()).put("base",wire));invalid.add(new JSONObject(wire.toString()).put("extra",1));
        invalid.add(new JSONObject(wire.toString()).put("base",new JSONObject().put("selector","[text='跳过广告']")));
        invalid.add(new JSONObject(wire.toString()).put("versionName",new JSONArray().put(new JSONObject()).put(new JSONObject())));
        for(String field:Arrays.asList("versionName","base")){JSONObject v=new JSONObject(wire.toString());v.remove(field);invalid.add(v);}
        for(JSONObject v:invalid){try{new GkdSpec(v);fail(v.toString());}catch(IllegalArgumentException|JSONException expected){}}
        JSONObject inner=new JSONObject(wire.getJSONObject("base").toString());inner.put("base",wire);
        try{new GkdSpec(inner);fail();}catch(IllegalArgumentException|JSONException expected){}
    }
    @Test public void sharedMembersMustHaveSameEffectiveNameConditionsAndNoPartialImport()throws Exception{
        JSONObject a=rule().put("key",0),b=rule().put("key",1).put("actionMaximumKey",0);
        RuleImport.Report report=parse(source(new JSONObject().put("versionNames","v1"),a,b));assertEquals(2,report.rules.size());
        Rule one=enabled(report.rules.get(0)),two=enabled(report.rules.get(1));assertNotNull(new GkdSharing.Runtime(Arrays.asList(one,two)).state(two,1,1001));
        b.put("versionNames","v2");RuleImport.Report different=parse(source(new JSONObject().put("versionNames","v1"),a,b));assertTrue(different.rules.isEmpty());assertEquals(2,different.skipped);
        JSONObject edited=two.gkd.json();edited.getJSONArray("versionName").getJSONObject(1).put("versionNames","v2");
        Rule tampered=new Rule(two.id,two.packageName,two.label,"",true,true,new GkdSpec(edited));
        assertNull(new GkdSharing.Runtime(Arrays.asList(one,tampered)).state(one,1,1001));
        Rule legacy=new Rule(one.id,one.packageName,one.label,"",true,true,new GkdSpec(one.gkd.json().getJSONObject("base")));
        assertNull(new GkdSharing.Runtime(Arrays.asList(legacy,two)).state(two,1,1001));
        // Source-order v8 also stays v9/v7/v6/v8 and rejects disabled graph members.
        a.put("actionMaximumKey",1);b.remove("versionNames");
        report=parse(source(new JSONObject().put("versionNames","v1").put("order",2).put("matchRoot",true),a,b));
        assertEquals(2,report.rules.size());assertTrue(report.rules.get(0).gkd.sharing.sourceOrdered);
        assertNull(new GkdSharing.Runtime(report.rules).state(report.rules.get(0),1,1001));
    }
    @Test public void semanticSignatureNormalizesOnlySetOrderAndDuplicates()throws Exception{
        GkdVersionName one=matcher(new JSONObject().put("versionNames",new JSONArray().put("a").put("b").put("a")),new JSONObject());
        GkdVersionName two=matcher(new JSONObject(),new JSONObject().put("versionName",new JSONObject().put("include",new JSONArray().put("b").put("a"))));
        assertEquals(one.signature,two.signature);
        assertNotEquals(one.signature,matcher(new JSONObject().put("versionNames","A"),new JSONObject()).signature);
        assertNotEquals(matcher(new JSONObject().put("versionNames",new JSONArray()),new JSONObject()).signature,
                matcher(new JSONObject().put("versionName",new JSONObject()),new JSONObject()).signature);
    }
    @Test public void randomReferenceOraclePreservesWholeLayerOverrideAndEmptyVersusAbsent()throws Exception{
        Random random=new Random(0x9AFFEL);
        for(int i=0;i<300;i++){
            JSONObject group=new JSONObject(),rule=new JSONObject();Set<String> expectedInclude=null,expectedExclude=null;
            for(JSONObject layer:Arrays.asList(group,rule)){
                if(layer==rule && random.nextBoolean())continue;
                JSONObject matcher=new JSONObject();expectedInclude=null;expectedExclude=null;
                if(random.nextBoolean()){expectedInclude=new HashSet<>();JSONArray values=new JSONArray();for(int k=0;k<4;k++)if(random.nextBoolean()){values.put("v"+k);expectedInclude.add("v"+k);}matcher.put("include",values);}
                if(random.nextBoolean()){expectedExclude=new HashSet<>();JSONArray values=new JSONArray();for(int k=0;k<4;k++)if(random.nextBoolean()){values.put("v"+k);expectedExclude.add("v"+k);}matcher.put("exclude",values);}
                layer.put("versionName",matcher);
            }
            GkdVersionName n=matcher(group,rule);assertFalse(n.matches(null));
            for(int k=0;k<6;k++){String value="v"+k;assertEquals((expectedInclude==null || expectedInclude.contains(value)) && (expectedExclude==null || !expectedExclude.contains(value)),n.matches(value));}
        }
    }
    @Test public void rawSingleSelectorNeverContainsDisplayMetadata()throws Exception{
        GkdSpec legacy=parse(source(new JSONObject(),rule())).rules.get(0).gkd;
        assertFalse(legacy.reference);
        GkdSpec base=new GkdSpec(legacy.json().put("engine","gkd-reference-v1"));
        assertTrue(base.reference);assertFalse(base.compound);
        GkdSpec named=new GkdSpec(new JSONObject().put("engine","gkd-reference-v9").put("base",base.json())
                .put("versionName",new JSONArray().put(new JSONObject().put("versionNames","原文 v1")).put(new JSONObject())));
        assertFalse(named.compound);assertEquals(base.expression(),named.expression());
        SnapshotSelectors.validate(named.expression());
        assertTrue(named.description().contains("原文 v1"));assertFalse(named.expression().contains("原文 v1"));
        assertTrue(named.contextMatches("com.example.test",null,1,"原文 v1",1));
        assertFalse(named.contextMatches("com.example.test",null,1,"other",1));
    }
    @Test public void packageMetadataIsOneBoundedImmutableStamp()throws Exception{
        AppVersion a=new AppVersion(3," v1 ");assertEquals(3,a.code);assertEquals(" v1 ",a.name);assertTrue(a.same(new AppVersion(3," v1 ")));
        assertFalse(a.same(new AppVersion(4," v1 ")));assertFalse(a.same(new AppVersion(3,"v1")));assertFalse(a.same(null));
        assertTrue(AppVersion.UNKNOWN.same(new AppVersion(-5,"untrusted")));assertNull(new AppVersion(1,String.join("",Collections.nCopies(257,"x"))).name);
        assertEquals("",new AppVersion(0,"").name);
    }
}
