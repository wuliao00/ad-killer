package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Bounded RE2/J support is explicitly v11; historical v9 never gains regex behavior. */
public final class GkdVersionPatternTest {
    private JSONObject pattern(String value)throws Exception{return new JSONObject().put("versionName",new JSONObject().put("pattern",value));}
    private GkdVersionName matcher(JSONObject group,JSONObject rule)throws Exception{return new GkdVersionName(new JSONArray().put(group).put(rule),true);}
    private JSONObject rule()throws Exception{return new JSONObject().put("matches","[text='跳过广告']");}
    private JSONObject source(JSONObject group,JSONObject...rules)throws Exception{
        JSONArray values=new JSONArray();for(JSONObject r:rules)values.put(new JSONObject(r.toString()));
        return new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id","com.example.test")
                .put("groups",new JSONArray().put(new JSONObject(group.toString()).put("rules",values)))));
    }
    private RuleImport.Report parse(JSONObject document)throws Exception{return RuleImport.parseForApps(document.toString(),Collections.emptyList(),null,SnapshotSelectors::validate);}
    private Rule enabled(Rule r){return new Rule(r.id,r.packageName,r.label,r.viewId,true,true,r.gkd);}
    @Test public void fullStringMatchingNotSubstringAndNoNameNormalization()throws Exception{
        GkdVersionName m=matcher(pattern("v[0-9]+\\.[0-9]+(-beta)?"),new JSONObject());
        assertTrue(m.patternSchema);assertTrue(m.matches("v1.2"));assertTrue(m.matches("v12.34-beta"));
        for(String name:Arrays.asList("prefix-v1.2","v1.2-tail"," v1.2","v1.2 ","V1.2","v1x2",""))assertFalse(name,m.matches(name));
        assertFalse(m.matches(null));assertFalse(m.matches(String.join("",Collections.nCopies(257,"a"))));
        assertTrue(matcher(pattern("日本語β.*"),new JSONObject()).matches("日本語β版"));
    }
    @Test public void includeAndExcludeNarrowPatternWithExclusionWinning()throws Exception{
        JSONObject group=pattern("v.*");group.getJSONObject("versionName").put("include",new JSONArray().put("v1").put("v2").put("other")).put("exclude","v2");
        GkdVersionName m=matcher(group,new JSONObject());assertTrue(m.matches("v1"));
        for(String n:Arrays.asList("v2","v3","other",""))assertFalse(m.matches(n));
        assertFalse(matcher(pattern(".*"),new JSONObject().put("versionName",new JSONObject().put("include",new JSONArray()))).matches("v1"));
    }
    @Test public void wholeMatcherOverrideCanClearPatternButStillRequiresKnownName()throws Exception{
        JSONObject group=pattern("v1");group.getJSONObject("versionName").put("exclude","v2");
        GkdVersionName empty=matcher(group,new JSONObject().put("versionName",new JSONObject()));
        assertTrue(empty.matches("v1"));assertTrue(empty.matches("v2"));assertFalse(empty.matches(null));
        assertTrue(matcher(group,new JSONObject().put("versionNames","other")).matches("other"));
        GkdVersionName override=matcher(group,pattern("other"));assertTrue(override.matches("other"));assertFalse(override.matches("v1"));
        assertTrue(matcher(pattern("never"),pattern("")).matches(""));
    }
    @Test public void explicitV11ImportAndHistoricalV9StillRejectPattern()throws Exception{
        JSONObject doc=source(pattern("1.*"),rule());Rule r=parse(doc).rules.get(0);
        assertFalse(r.enabled);assertEquals("gkd-reference-v11",r.gkd.json().getString("engine"));
        assertTrue(r.gkd.contextMatches(r.packageName,null,1,"1.2",1));assertFalse(r.gkd.contextMatches(r.packageName,null,1,"2.0",1));
        assertTrue(RuleImport.parse(doc.toString(),Collections.emptyList()).rules.isEmpty());
        JSONObject old=r.gkd.json().put("engine","gkd-reference-v9");
        try{new GkdSpec(old);fail("v9 may not interpret a pattern");}catch(IllegalArgumentException expected){}
        Rule literal=parse(source(new JSONObject().put("versionNames","1.*"),rule())).rules.get(0);
        assertEquals("gkd-reference-v9",literal.gkd.json().getString("engine"));
        assertTrue(literal.gkd.versionName.matches("1.*"));assertFalse(literal.gkd.versionName.matches("1.2"));
    }
    @Test public void invalidUnsupportedAndShadowedPatternsRejectAtomically()throws Exception{
        List<Object> invalid=new ArrayList<>(Arrays.asList(JSONObject.NULL,1,true,new JSONArray(),new JSONObject(),"[","(?=v).*","(v)\\1","a{2}","[{}]","\\Q{\\E","\\p{L}","a{1000}{1000}"));
        invalid.add(String.join("",Collections.nCopies(257,"a")));
        for(Object value:invalid){
            JSONObject bad=new JSONObject().put("versionName",new JSONObject().put("pattern",value));
            assertTrue(String.valueOf(value),parse(source(bad,rule().put("versionName",new JSONObject()))).rules.isEmpty());
            JSONObject definition=rule().put("versionName",bad.get("versionName"));
            assertTrue(String.valueOf(value),parse(source(new JSONObject(),definition)).rules.isEmpty());
        }
        JSONObject mixed=pattern(".*").put("versionNames","v1");assertTrue(parse(source(mixed,rule())).rules.isEmpty());
        JSONObject app=source(new JSONObject(),rule().put("versionName",new JSONObject().put("pattern",".*")));
        app.getJSONArray("apps").getJSONObject(0).put("versionName",new JSONObject().put("pattern",".*"));assertTrue(parse(app).rules.isEmpty());
    }
    @Test public void patternsAreBoundedAndAdversarialNestedQuantifiersUseLinearEngine()throws Exception{
        String max=String.join("",Collections.nCopies(256,"a"));assertTrue(matcher(pattern(max),new JSONObject()).matches(max));
        assertFalse(matcher(pattern("(a+)+$"),new JSONObject()).matches(max.substring(1)+"!"));
        assertTrue(matcher(pattern("[a-z]+"),new JSONObject()).matches("abc"));
        assertTrue(matcher(pattern("(?i)v[0-9]+"),new JSONObject()).matches("V12"));
        assertTrue(matcher(pattern(".*"),new JSONObject()).matches(""));
    }
    @Test public void modernCodeQueryScopeOrderAndPatternRoundTripWithoutLoss()throws Exception{
        JSONObject group=pattern("原文 v.*").put("versionCode",new JSONObject().put("minimum",2)).put("order",-4).put("matchRoot",true);
        Rule r=parse(source(group,rule())).rules.get(0);GkdSpec s=r.gkd;
        assertEquals("gkd-reference-v10",s.json().getString("engine"));
        assertEquals("gkd-reference-v11",s.json().getJSONObject("base").getString("engine"));
        assertTrue(s.queryScope.matchRoot);assertEquals(-4,s.order.value);
        assertTrue(s.contextMatches(r.packageName,null,2,"原文 v1",1));assertFalse(s.contextMatches(r.packageName,null,1,"原文 v1",1));
        assertFalse(s.contextMatches(r.packageName,null,2,null,1));assertFalse(s.contextMatches(r.packageName,null,2,"原文 v1",10001));
        assertTrue(s.description().contains("RE2/J full match"));assertFalse(s.expression().contains("versionName"));
        JSONObject wire=s.json();wire.getJSONObject("base").getJSONArray("versionName").getJSONObject(0).getJSONObject("versionName").put("pattern","other");
        s.versionName.json().getJSONObject(0).getJSONObject("versionName").put("pattern","other");
        assertTrue(s.versionName.matches("原文 v1"));assertFalse(s.versionName.matches("other"));
        Config c=new Config();c.master=true;c.rules.add(r);Config restored=Config.fromImport(c.toJson().toString());
        assertFalse(restored.master);assertFalse(restored.rules.get(0).enabled);assertEquals(s.json().toString(),restored.rules.get(0).gkd.json().toString());
    }
    @Test public void markersNestingAndDowngradeCannotDiscardConditions()throws Exception{
        JSONObject wire=parse(source(pattern("v.*"),rule())).rules.get(0).gkd.json();
        for(int i=1;i<=10;i++){
            JSONObject bad=new JSONObject(wire.toString()).put("engine","gkd-reference-v"+i);
            try{new GkdSpec(bad);fail("downgrade v"+i);}catch(IllegalArgumentException|JSONException expected){}
        }
        List<JSONObject> invalid=Arrays.asList(new JSONObject(wire.toString()).put("base",wire),
            new JSONObject(wire.toString()).put("versionName",new JSONArray().put(new JSONObject().put("versionNames","v1")).put(new JSONObject())),
            new JSONObject(wire.toString()).put("extra",true));
        for(JSONObject bad:invalid)try{new GkdSpec(bad);fail(bad.toString());}catch(IllegalArgumentException|JSONException expected){}
    }
    @Test public void sharedGroupsRequireEqualEffectivePatternAndStillRequireAllMembers()throws Exception{
        JSONObject a=rule().put("key",0).put("actionMaximumKey",1),b=rule().put("key",1).put("actionMaximumKey",0);
        RuleImport.Report report=parse(source(pattern("v.*"),a,b));assertEquals(2,report.rules.size());
        assertTrue(report.rules.get(0).gkd.versionName.patternSchema);
        Rule first=enabled(report.rules.get(0)),second=enabled(report.rules.get(1));
        GkdSharing.Runtime bound=new GkdSharing.Runtime(Arrays.asList(first,second));assertNotNull(bound.state(first,1,101));
        assertNull(new GkdSharing.Runtime(Arrays.asList(first,report.rules.get(1))).state(first,1,101));
        JSONObject changed=b.put("versionName",new JSONObject().put("pattern","v[0-9]+"));
        assertTrue(parse(source(pattern("v.*"),a,changed)).rules.isEmpty());
        Rule other=enabled(parse(source(pattern("v[0-9]+"),a,rule().put("key",1).put("actionMaximumKey",0))).rules.get(1));
        // Keep the same group identity to exercise edit/import conflict rejection, not just separate scopes.
        JSONObject edited=second.gkd.json();edited.getJSONArray("versionName").getJSONObject(0).getJSONObject("versionName").put("pattern","v[0-9]+");
        Rule conflict=new Rule(second.id,second.packageName,second.label,second.viewId,true,true,new GkdSpec(edited));
        assertNull(new GkdSharing.Runtime(Arrays.asList(first,conflict)).state(first,1,101));
        assertNotEquals(first.gkd.versionName.signature,other.gkd.versionName.signature);
    }
    @Test public void seededLiteralAndWildcardCasesAgreeWithIndependentOracle()throws Exception{
        Random random=new Random(0xB11);
        for(int i=0;i<300;i++){
            String prefix="v"+random.nextInt(5),suffix=String.valueOf(random.nextInt(5));
            boolean wildcard=random.nextBoolean(),excluded=random.nextBoolean(),included=random.nextBoolean();
            JSONObject group=pattern(prefix+(wildcard?".*":suffix));
            String candidate="v"+random.nextInt(5)+random.nextInt(5);
            JSONObject conditions=group.getJSONObject("versionName");
            if(excluded)conditions.put("exclude",candidate);if(included)conditions.put("include",new JSONArray().put(prefix+suffix));
            boolean expected=!excluded && (!included || candidate.equals(prefix+suffix))
                    && (wildcard?candidate.startsWith(prefix):candidate.equals(prefix+suffix));
            assertEquals("oracle iteration="+i,expected,matcher(group,new JSONObject()).matches(candidate));
        }
    }
}
