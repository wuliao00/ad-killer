package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class GkdVersionCodeTest {
    private JSONObject rule()throws Exception{return new JSONObject().put("matches","[text='跳过广告']");}
    private JSONObject source(JSONObject group,JSONObject...rules)throws Exception{
        JSONArray values=new JSONArray();for(JSONObject r:rules)values.put(r);
        return new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id","com.example.test")
                .put("groups",new JSONArray().put(new JSONObject(group.toString()).put("rules",values)))));
    }
    private RuleImport.Report parse(JSONObject source)throws Exception{
        return RuleImport.parseForApps(source.toString(),Collections.emptyList(),null,SnapshotSelectors::validate);
    }
    private JSONObject layer(JSONObject matcher)throws Exception{return new JSONObject().put("versionCode",matcher);}
    private GkdVersionCode matcher(JSONObject group,JSONObject rule)throws Exception{
        return new GkdVersionCode(new JSONArray().put(group).put(rule));
    }
    private Rule enabled(Rule r){return new Rule(r.id,r.packageName,r.label,r.viewId,true,true,r.gkd);}
    @Test public void inclusiveBoundsAndExclusionsNarrowInclude()throws Exception{
        GkdVersionCode c=matcher(layer(new JSONObject().put("minimum",2).put("maximum",5)
                .put("include",new JSONArray().put(1).put(2).put(3).put(5).put(6)).put("exclude",3)),new JSONObject());
        assertTrue(c.matches(2));assertTrue(c.matches(5));
        for(long v:new long[]{-1,0,1,3,4,6,Long.MAX_VALUE})assertFalse(c.matches(v));
    }
    @Test public void emptyIncludeDiffersFromAbsentAndUnknownIsNeverEligible()throws Exception{
        GkdVersionCode any=matcher(layer(new JSONObject()),new JSONObject());
        assertTrue(any.matches(0));assertTrue(any.matches(Integer.MAX_VALUE));assertFalse(any.matches(-1));
        assertFalse(any.matches((long)Integer.MAX_VALUE+1));assertFalse(any.matches(Long.MAX_VALUE));
        GkdVersionCode empty=matcher(layer(new JSONObject().put("include",new JSONArray())),new JSONObject());
        assertFalse(empty.matches(0));assertFalse(empty.matches(1));
        assertTrue(matcher(layer(new JSONObject().put("exclude",new JSONArray())),new JSONObject()).matches(1));
        GkdVersionCode reversed=matcher(layer(new JSONObject().put("minimum",5).put("maximum",4)),new JSONObject());
        for(int i=0;i<10;i++)assertFalse(reversed.matches(i));
    }
    @Test public void entireRuleMatcherOverridesInsteadOfFieldMerging()throws Exception{
        JSONObject group=layer(new JSONObject().put("minimum",10).put("maximum",20).put("exclude",12));
        assertFalse(matcher(group,new JSONObject()).matches(2));
        assertTrue(matcher(group,layer(new JSONObject().put("maximum",3))).matches(2));
        assertFalse(matcher(group,layer(new JSONObject().put("maximum",3))).matches(12));
        GkdVersionCode cleared=matcher(group,layer(new JSONObject()));
        assertTrue(cleared.matches(2));assertTrue(cleared.matches(12));assertFalse(cleared.matches(-1));
    }
    @Test public void invalidShadowedTypesAndUnknownKeysReject()throws Exception{
        List<JSONObject> bad=new ArrayList<>();
        for(Object value:Arrays.asList(JSONObject.NULL,1,"1",true,new JSONArray()))bad.add(new JSONObject().put("versionCode",value));
        for(String key:Arrays.asList("minimum","maximum","include","exclude"))
            for(Object value:Arrays.asList(JSONObject.NULL,"1",true,-1,1.5,2147483648L,new JSONObject()))
                bad.add(layer(new JSONObject().put(key,value)));
        bad.add(layer(new JSONObject().put("pattern",".*")));
        bad.add(layer(new JSONObject().put("include",new JSONArray().put(1).put("2"))));
        bad.add(layer(new JSONObject().put("minimum",new JSONArray().put(1))));
        for(JSONObject group:bad){
            assertTrue(group.toString(),parse(source(group,rule().put("versionCode",new JSONObject()))).rules.isEmpty());
            JSONObject definition=rule();Iterator<String> keys=group.keys();while(keys.hasNext()){String k=keys.next();definition.put(k,group.get(k));}
            assertTrue(group.toString(),parse(source(new JSONObject(),definition)).rules.isEmpty());
        }
    }
    @Test public void twoLayersAndListBudgetsAreStrict()throws Exception{
        for(JSONArray layers:Arrays.asList(new JSONArray(),new JSONArray().put(new JSONObject()),
                new JSONArray().put(new JSONObject()).put(new JSONObject()),new JSONArray().put(1).put(new JSONObject())))
            try{new GkdVersionCode(layers);fail(layers.toString());}catch(IllegalArgumentException|JSONException expected){}
        JSONArray codes=new JSONArray();for(int i=0;i<100;i++)codes.put(i);
        assertTrue(matcher(layer(new JSONObject().put("include",codes)),new JSONObject()).matches(99));
        codes.put(100);assertTrue(parse(source(layer(new JSONObject().put("include",codes)),rule().put("versionCode",new JSONObject()))).rules.isEmpty());
    }
    @Test public void importIsExplicitV10DisabledAndSdkFreeImportRefuses()throws Exception{
        JSONObject source=source(layer(new JSONObject().put("minimum",3).put("maximum",5)),rule());
        Rule r=parse(source).rules.get(0);assertFalse(r.enabled);assertTrue(r.gkd.reference);assertTrue(r.gkd.compound);
        assertEquals("gkd-reference-v10",r.gkd.json().getString("engine"));
        assertEquals("gkd-reference-v2",r.gkd.json().getJSONObject("base").getString("engine"));
        assertTrue(r.gkd.contextMatches(r.packageName,null,3,1));assertFalse(r.gkd.contextMatches(r.packageName,null,-1,1));
        assertFalse(r.gkd.matches(new NodeSelector.Node(),r.packageName,null,3,1));
        assertTrue(RuleImport.parse(source.toString(),Collections.emptyList()).rules.isEmpty());
        assertNull(parse(source(new JSONObject(),rule())).rules.get(0).gkd.versionCode);
    }
    @Test public void modernAndHistoricalCodeFormatsNeverMixOrMigrate()throws Exception{
        for(String key:Arrays.asList("versionCodes","excludeVersionCodes")){
            assertTrue(parse(source(layer(new JSONObject()).put(key,new JSONArray()),rule())).rules.isEmpty());
            assertTrue(parse(source(layer(new JSONObject()),rule().put(key,3))).rules.isEmpty());
            assertTrue(parse(source(new JSONObject().put(key,3),rule().put("versionCode",new JSONObject()))).rules.isEmpty());
            JSONObject app=source(layer(new JSONObject()),rule());app.getJSONArray("apps").getJSONObject(0).put(key,3);
            assertTrue(parse(app).rules.isEmpty());
        }
        JSONObject app=source(new JSONObject(),rule());app.getJSONArray("apps").getJSONObject(0).put("versionCode",new JSONObject());
        assertTrue(parse(app).rules.isEmpty());
        GkdSpec old=parse(source(new JSONObject().put("versionCodes",3),rule().put("versionCodes",4))).rules.get(0).gkd;
        assertNull(old.versionCode);assertFalse(old.contextMatches("com.example.test",null,3,1));assertFalse(old.contextMatches("com.example.test",null,4,1));
        GkdSpec oldEmpty=parse(source(new JSONObject().put("versionCodes",new JSONArray()),rule())).rules.get(0).gkd;
        assertTrue(oldEmpty.contextMatches("com.example.test",null,-1,1));
    }
    @Test public void codeNameActivityAndTimeRemainIndependentConjunctions()throws Exception{
        JSONObject group=layer(new JSONObject().put("minimum",3).put("maximum",5)).put("versionNames","原文 v1").put("activityIds",".Page");
        GkdSpec s=parse(source(group,rule().put("order",-2).put("matchRoot",true))).rules.get(0).gkd;
        assertNotNull(s.versionName);assertNotNull(s.order);assertNotNull(s.queryScope);
        assertTrue(s.contextMatches("com.example.test","com.example.test.Page",3,"原文 v1",1));
        assertFalse(s.contextMatches("com.example.test","com.example.test.Page",3,"other",1));
        assertFalse(s.contextMatches("com.example.test",null,3,"原文 v1",1));
        assertFalse(s.contextMatches("com.example.test","com.example.test.Page",6,"原文 v1",1));
        assertFalse(s.contextMatches("com.example.test","com.example.test.Page",3,"原文 v1",10001));
        assertFalse(s.contextMatches("com.example.test","com.example.test.Page",3,"原文 v1",-1));
        assertEquals("gkd-reference-v12",s.json().getString("engine"));
        assertEquals("gkd-reference-v10",s.json().getJSONObject("base").getString("engine"));
        assertEquals("gkd-reference-v9",s.json().getJSONObject("base").getJSONObject("base").getString("engine"));
    }
    @Test public void defensiveWireAndBackupKeepOriginalConditionsAndPausedState()throws Exception{
        JSONObject group=layer(new JSONObject().put("minimum",3));
        Rule r=parse(source(group,rule())).rules.get(0);assertFalse(group.has("rules"));
        JSONObject wire=r.gkd.json();GkdSpec copy=new GkdSpec(wire);
        wire.getJSONArray("versionCode").getJSONObject(0).getJSONObject("versionCode").put("minimum",9);
        copy.versionCode.json().getJSONObject(0).getJSONObject("versionCode").put("minimum",9);
        assertTrue(copy.contextMatches(r.packageName,null,3,1));
        Config c=new Config();c.master=true;c.rules.add(r);Config restored=Config.fromImport(c.toJson().toString());
        assertFalse(restored.master);assertFalse(restored.rules.get(0).enabled);
        assertEquals(r.gkd.json().toString(),restored.rules.get(0).gkd.json().toString());
    }
    @Test public void nestingDowngradeMissingAndLegacyContextTamperingRefuse()throws Exception{
        JSONObject wire=parse(source(layer(new JSONObject()),rule().put("order",1).put("matchRoot",false).put("versionNames","v1"))).rules.get(0).gkd.json();
        List<JSONObject> bad=new ArrayList<>();
        for(int v=1;v<=9;v++)bad.add(new JSONObject(wire.toString()).put("engine","gkd-reference-v"+v));
        bad.add(new JSONObject(wire.toString()).put("base",wire));bad.add(new JSONObject(wire.toString()).put("extra",1));
        for(String field:Arrays.asList("base","versionCode")){JSONObject missing=new JSONObject(wire.toString());missing.remove(field);bad.add(missing);}
        JSONObject legacy=new JSONObject(wire.toString()),base=legacy.getJSONObject("base");
        while(base.has("base"))base=base.getJSONObject("base");base.getJSONArray("contexts").getJSONObject(0).put("versionCodes",new JSONArray());bad.add(legacy);
        JSONObject inner=new JSONObject(wire.getJSONObject("base").toString());inner.put("base",wire);bad.add(inner);
        for(JSONObject v:bad)try{new GkdSpec(v);fail(v.toString());}catch(IllegalArgumentException|JSONException expected){}
    }
    @Test public void sharedGroupCodeConditionsAreAtomicAndRuntimeChecked()throws Exception{
        JSONObject a=rule().put("key",0),b=rule().put("key",1).put("actionMaximumKey",0);
        RuleImport.Report report=parse(source(layer(new JSONObject().put("minimum",3)),a,b));assertEquals(2,report.rules.size());
        Rule one=enabled(report.rules.get(0)),two=enabled(report.rules.get(1));
        assertNotNull(new GkdSharing.Runtime(Arrays.asList(one,two)).state(two,1,1001));
        b.put("versionCode",new JSONObject().put("minimum",4));RuleImport.Report different=parse(source(layer(new JSONObject().put("minimum",3)),a,b));
        assertTrue(different.rules.isEmpty());assertEquals(2,different.skipped);
        JSONObject edited=two.gkd.json();edited.getJSONArray("versionCode").getJSONObject(1).put("versionCode",new JSONObject());
        Rule tampered=new Rule(two.id,two.packageName,two.label,"",true,true,new GkdSpec(edited));
        assertNull(new GkdSharing.Runtime(Arrays.asList(one,tampered)).state(one,1,1001));
        Rule legacy=new Rule(one.id,one.packageName,one.label,"",true,true,new GkdSpec(one.gkd.json().getJSONObject("base")));
        assertNull(new GkdSharing.Runtime(Arrays.asList(legacy,two)).state(two,1,1001));
        b.remove("versionCode");a.put("actionMaximumKey",1);
        report=parse(source(layer(new JSONObject().put("minimum",3)).put("versionNames","v1").put("order",2).put("matchRoot",true),a,b));
        assertEquals(2,report.rules.size());assertTrue(report.rules.get(0).gkd.sharing.sourceOrdered);
        assertNull(new GkdSharing.Runtime(report.rules).state(report.rules.get(0),1,1001));
    }
    @Test public void signatureOnlyNormalizesSetOrderAndDuplicates()throws Exception{
        GkdVersionCode a=matcher(layer(new JSONObject().put("include",new JSONArray().put(2).put(1).put(2))),new JSONObject());
        GkdVersionCode b=matcher(new JSONObject(),layer(new JSONObject().put("include",new JSONArray().put(1).put(2))));
        assertEquals(a.signature,b.signature);
        assertNotEquals(a.signature,matcher(layer(new JSONObject().put("include",new JSONArray().put(1))),new JSONObject()).signature);
        assertNotEquals(matcher(layer(new JSONObject()),new JSONObject()).signature,matcher(layer(new JSONObject().put("include",new JSONArray())),new JSONObject()).signature);
    }
    @Test public void seededIndependentOracleChecksWholeMatcherOverrideAndBounds()throws Exception{
        Random random=new Random(0x10C0DEL);
        for(int i=0;i<300;i++){
            JSONObject group=new JSONObject(),rule=new JSONObject();Integer min=null,max=null;Set<Integer> inc=null,exc=null;
            for(JSONObject layer:Arrays.asList(group,rule)){
                if(layer==rule && random.nextBoolean())continue;
                JSONObject m=new JSONObject();min=null;max=null;inc=null;exc=null;
                if(random.nextBoolean()){min=random.nextInt(8);m.put("minimum",min);}
                if(random.nextBoolean()){max=random.nextInt(8);m.put("maximum",max);}
                if(random.nextBoolean()){inc=new HashSet<>();JSONArray v=new JSONArray();for(int k=0;k<8;k++)if(random.nextBoolean()){inc.add(k);v.put(k);}m.put("include",v);}
                if(random.nextBoolean()){exc=new HashSet<>();JSONArray v=new JSONArray();for(int k=0;k<8;k++)if(random.nextBoolean()){exc.add(k);v.put(k);}m.put("exclude",v);}
                layer.put("versionCode",m);
            }
            GkdVersionCode c=matcher(group,rule);
            for(int code=-1;code<10;code++)assertEquals(code>=0 && (min==null || code>=min) && (max==null || code<=max)
                    && (inc==null || inc.contains(code)) && (exc==null || !exc.contains(code)),c.matches(code));
        }
    }
    @Test public void rawSingleSelectorNeverIncludesVersionCodeDescription()throws Exception{
        GkdSpec legacy=parse(source(new JSONObject(),rule())).rules.get(0).gkd;
        JSONObject base=legacy.json().put("engine","gkd-reference-v1");
        GkdSpec s=new GkdSpec(new JSONObject().put("engine","gkd-reference-v10").put("base",base)
                .put("versionCode",new JSONArray().put(layer(new JSONObject().put("maximum",1234567))).put(new JSONObject())));
        assertTrue(s.reference);assertFalse(s.compound);assertEquals(legacy.expression(),s.expression());SnapshotSelectors.validate(s.expression());
        assertTrue(s.description().contains("1234567"));assertFalse(s.expression().contains("1234567"));
        assertTrue(s.contextMatches("com.example.test",null,3,1));assertFalse(s.contextMatches("com.example.test",null,1234568,1));
    }
}
