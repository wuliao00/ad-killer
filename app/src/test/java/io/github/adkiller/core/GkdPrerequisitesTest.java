package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class GkdPrerequisitesTest {
    private JSONObject rule(int key)throws Exception{return new JSONObject().put("key",key).put("matches","[text='跳过广告']");}
    private JSONObject source(JSONObject group,JSONObject...rules)throws Exception{
        JSONArray values=new JSONArray();for(JSONObject r:rules)values.put(new JSONObject(r.toString()));
        return new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id","com.example.test")
                .put("groups",new JSONArray().put(new JSONObject(group.toString()).put("rules",values)))));
    }
    private RuleImport.Report parse(JSONObject group,JSONObject...rules)throws Exception{
        return RuleImport.parseForApps(source(group,rules).toString(),Collections.emptyList(),null,SnapshotSelectors::validate);
    }
    private List<Rule> enabled(RuleImport.Report report){
        List<Rule> result=new ArrayList<>();for(Rule r:report.rules)result.add(new Rule(r.id,r.packageName,r.label,r.viewId,true,true,r.gkd));return result;
    }
    private List<Rule> chain()throws Exception{return enabled(parse(new JSONObject(),rule(0),rule(1).put("preKeys",0),rule(2).put("preKeys",1)));}
    @Test public void lastAcceptedRuleIsNotAnyEarlierMatchAndNotAllPrerequisites()throws Exception{
        List<Rule> rules=chain();GkdPrerequisites.Runtime runtime=new GkdPrerequisites.Runtime(rules);
        Rule a=rules.get(0),b=rules.get(1),c=rules.get(2);
        assertTrue(runtime.eligible(a));assertFalse(runtime.eligible(b));assertFalse(runtime.eligible(c));
        runtime.accepted(b);assertFalse(runtime.eligible(c)); // Cannot inject an ineligible trigger.
        runtime.accepted(a);assertTrue(runtime.eligible(b));assertFalse(runtime.eligible(c));
        runtime.accepted(b);assertFalse(runtime.eligible(b));assertTrue(runtime.eligible(c));
        runtime.accepted(c);assertFalse(runtime.eligible(c));assertFalse(runtime.eligible(b));
        runtime.accepted(a);assertTrue(runtime.eligible(b));runtime.clear();assertFalse(runtime.eligible(b));
    }
    @Test public void anyListedPredecessorQualifiesAndUnrelatedAcceptanceRevokes()throws Exception{
        List<Rule> rules=enabled(parse(new JSONObject(),rule(-1),rule(7),rule(2).put("preKeys",new JSONArray().put(-1).put(7).put(-1))));
        GkdPrerequisites.Runtime runtime=new GkdPrerequisites.Runtime(rules);Rule c=rules.get(2);
        runtime.accepted(rules.get(0));assertTrue(runtime.eligible(c));
        runtime.accepted(rules.get(1));assertTrue(runtime.eligible(c));
        runtime.accepted(null);assertFalse(runtime.eligible(c));
        runtime.accepted(rules.get(0));runtime.accepted(new Rule("native","com.example.test","跳过广告","",true,false));assertFalse(runtime.eligible(c));
    }
    @Test public void explicitEmptyListsCreateRootsButCyclesNeverInventTriggers()throws Exception{
        List<Rule> roots=enabled(parse(new JSONObject(),rule(0).put("preKeys",new JSONArray())));
        assertTrue(new GkdPrerequisites.Runtime(roots).eligible(roots.get(0)));
        List<Rule> cycle=enabled(parse(new JSONObject(),rule(0).put("preKeys",1),rule(1).put("preKeys",0),rule(2).put("preKeys",2)));
        assertEquals(3,cycle.size());GkdPrerequisites.Runtime runtime=new GkdPrerequisites.Runtime(cycle);
        for(Rule rule:cycle){assertFalse(runtime.eligible(rule));runtime.accepted(rule);assertFalse(runtime.eligible(rule));}
    }
    @Test public void malformedDanglingDuplicateUnkeyedAndUnsupportedMembersRejectAtomically()throws Exception{
        List<JSONObject[]> bad=Arrays.asList(
            new JSONObject[]{rule(0),rule(1).put("preKeys",99)},new JSONObject[]{rule(0),rule(0).put("preKeys",0)},
            new JSONObject[]{new JSONObject().put("matches","[text='跳过广告']"),rule(1).put("preKeys",0)},
            new JSONObject[]{rule(0),rule(1).put("preKeys",0).put("action","back")},
            new JSONObject[]{rule(0),rule(1).put("preKeys",0).put("scopeKeys",new JSONArray())},
            new JSONObject[]{rule(0),rule(1).put("preKeys",0).put("matches","[unknownProp=1]")});
        for(JSONObject[] rules:bad){RuleImport.Report report=parse(new JSONObject(),rules);assertTrue(report.summary().toString(),report.rules.isEmpty());assertEquals(2,report.skipped);assertEquals(2,report.considered);}
        for(Object value:Arrays.asList(JSONObject.NULL,"0",true,0.5,2147483648L,-2147483649L,new JSONObject(),new JSONArray().put("0")))
            assertTrue(String.valueOf(value),parse(new JSONObject(),rule(0),rule(1).put("preKeys",value)).rules.isEmpty());
        assertTrue(parse(new JSONObject().put("preKeys",0),rule(0).put("preKeys",new JSONArray())).rules.isEmpty());
        JSONObject app=source(new JSONObject(),rule(0).put("preKeys",new JSONArray()));app.getJSONArray("apps").getJSONObject(0).put("preKeys",0);
        assertTrue(RuleImport.parseForApps(app.toString(),Collections.emptyList(),null,SnapshotSelectors::validate).rules.isEmpty());
    }
    @Test public void sourceAndWireBudgetsApplyBeforeDeduplication()throws Exception{
        JSONObject[] rules=new JSONObject[32];JSONArray keys=new JSONArray();for(int i=0;i<32;i++){rules[i]=rule(i);keys.put(i);}
        rules[31].put("preKeys",keys);assertEquals(32,parse(new JSONObject(),rules).rules.size());
        keys.put(0);assertTrue(parse(new JSONObject(),rules).rules.isEmpty());
        JSONObject[] over=Arrays.copyOf(rules,33);over[32]=rule(32);assertEquals(33,parse(new JSONObject(),over).skipped);
        assertEquals(2,parse(new JSONObject(),rule(Integer.MIN_VALUE),rule(Integer.MAX_VALUE).put("preKeys",Integer.MIN_VALUE)).rules.size());
    }
    @Test public void incompleteDisabledDuplicateOrConflictingGraphsNeverEnableEvenRoots()throws Exception{
        List<Rule> rules=chain();Rule a=rules.get(0),b=rules.get(1),c=rules.get(2);
        for(List<Rule> invalid:Arrays.asList(Arrays.asList(a,b),Arrays.asList(a,b,c,a),Arrays.asList(a,new Rule(b.id,b.packageName,b.label,b.viewId,false,true,b.gkd),c))){
            GkdPrerequisites.Runtime runtime=new GkdPrerequisites.Runtime(invalid);assertFalse(runtime.eligible(a));runtime.accepted(a);assertFalse(runtime.eligible(b));
        }
        JSONObject changed=c.gkd.json();changed.getJSONObject("prerequisites").getJSONArray("members").getJSONObject(1).put("preKeys",new JSONArray());
        Rule conflict=new Rule(c.id,c.packageName,c.label,c.viewId,true,true,new GkdSpec(changed));
        assertFalse(new GkdPrerequisites.Runtime(Arrays.asList(a,b,conflict)).eligible(a));
    }
    @Test public void identityScopePackageAndRuntimeReplacementPreventTriggerReuse()throws Exception{
        List<Rule> first=chain(),second=chain();List<Rule> all=new ArrayList<>(first);all.addAll(second);
        GkdPrerequisites.Runtime runtime=new GkdPrerequisites.Runtime(all);runtime.accepted(first.get(0));
        assertTrue(runtime.eligible(first.get(1)));assertFalse(runtime.eligible(second.get(1)));
        runtime.accepted(second.get(0));assertFalse(runtime.eligible(first.get(1)));assertTrue(runtime.eligible(second.get(1)));
        assertFalse(new GkdPrerequisites.Runtime(all).eligible(second.get(1)));
        Rule original=second.get(1);Rule copy=new Rule(original.id,original.packageName,original.label,original.viewId,true,true,original.gkd);
        assertFalse(runtime.eligible(copy));
        List<Rule> other=new ArrayList<>();for(Rule r:first)other.add(new Rule(r.id,"com.example.other",r.label,r.viewId,true,true,r.gkd));
        all.addAll(other);runtime=new GkdPrerequisites.Runtime(all);runtime.accepted(first.get(0));assertFalse(runtime.eligible(other.get(1)));
    }
    @Test public void v13IsOuterExplicitDisabledAndNotALegacyPredicate()throws Exception{
        RuleImport.Report report=parse(new JSONObject(),rule(0),rule(1).put("preKeys",0));assertEquals(2,report.rules.size());
        assertNull(parse(new JSONObject(),rule(0)).rules.get(0).gkd.prerequisites);
        Rule r=report.rules.get(1);assertFalse(r.enabled);assertTrue(r.gkd.reference);assertTrue(r.gkd.compound);
        assertEquals("gkd-reference-v13",r.gkd.json().getString("engine"));assertEquals("gkd-reference-v2",r.gkd.json().getJSONObject("base").getString("engine"));
        assertFalse(r.gkd.matches(new NodeSelector.Node(),r.packageName,null,1,1));
        assertEquals(1,RuleImport.parse(source(new JSONObject(),rule(0),rule(1).put("preKeys",0)).toString(),Collections.emptyList()).rules.size());
    }
    @Test public void wrappersAndIndependentConditionsRemainIntactIncludingSharing()throws Exception{
        JSONObject group=new JSONObject().put("activityIds",".Page").put("versionCode",new JSONObject().put("minimum",2))
                .put("versionName",new JSONObject().put("pattern","v.*")).put("matchRoot",true).put("order",-3).put("actionMaximum",1);
        List<Rule> rules=enabled(parse(group,rule(0),rule(1).put("preKeys",0).put("actionMaximumKey",0)));
        assertEquals(2,rules.size());GkdSpec s=rules.get(1).gkd;
        assertNotNull(s.sharing);assertNotNull(s.timing);assertNotNull(s.activityScope);assertNotNull(s.versionCode);assertNotNull(s.versionName);assertNotNull(s.order);assertNotNull(s.queryScope);
        JSONObject wire=s.json();for(String engine:Arrays.asList("gkd-reference-v13","gkd-reference-v12","gkd-reference-v10","gkd-reference-v11","gkd-reference-v7","gkd-reference-v6")){
            assertEquals(engine,wire.getString("engine"));wire=wire.getJSONObject("base");
        }
        assertEquals("gkd-reference-v5",wire.getString("engine"));
        assertNotNull(new GkdSharing.Runtime(rules).state(rules.get(0),1,101));
        assertTrue(s.contextMatches("com.example.test","com.example.test.PageDetail",2,"v2",1));
        assertFalse(s.contextMatches("com.example.test",null,2,"v2",1));assertFalse(s.contextMatches("com.example.test","com.example.test.Page",1,"v2",1));
    }
    @Test public void prerequisitesAloneAllowDifferentApplicabilityButSharedCountersStillRequireAgreement()throws Exception{
        JSONObject a=rule(0).put("activityIds",".Page"),b=rule(1).put("preKeys",0).put("activityIds",".Other");
        assertEquals(2,parse(new JSONObject(),a,b).rules.size());
        assertTrue(parse(new JSONObject(),a,b.put("actionCdKey",0)).rules.isEmpty());
    }
    @Test public void backupAndDefensiveCopiesRetainRawConditionsButNeverTriggerState()throws Exception{
        RuleImport.Report report=parse(new JSONObject(),rule(0),rule(1).put("preKeys",new JSONArray().put(0).put(0)));
        Rule r=report.rules.get(1);JSONObject data=r.gkd.json();GkdSpec copy=new GkdSpec(data);
        data.getJSONObject("prerequisites").put("key",0);copy.prerequisites.json().put("key",0);
        assertEquals(1,copy.prerequisites.key);assertTrue(copy.description().contains("preKeys"));assertFalse(copy.expression().contains("preKeys"));
        Config config=new Config();config.master=true;config.rules.addAll(report.rules);Config restored=Config.fromImport(config.toJson().toString());
        assertFalse(restored.master);for(Rule rule:restored.rules)assertFalse(rule.enabled);
        assertEquals(r.gkd.json().toString(),restored.rules.get(1).gkd.json().toString());
    }
    @Test public void unknownMalformedNestedDowngradedOrMisorderedWireRefuses()throws Exception{
        JSONObject wire=chain().get(1).gkd.json();List<JSONObject> bad=new ArrayList<>();
        bad.add(new JSONObject(wire.toString()).put("base",wire));bad.add(new JSONObject(wire.toString()).put("extra",1));
        for(int v=1;v<13;v++)bad.add(new JSONObject(wire.toString()).put("engine","gkd-reference-v"+v));
        for(String field:Arrays.asList("scope","key","members")){JSONObject value=new JSONObject(wire.toString());value.getJSONObject("prerequisites").remove(field);bad.add(value);}
        JSONObject value=new JSONObject(wire.toString());value.getJSONObject("prerequisites").put("scope","not-a-scope");bad.add(value);
        value=new JSONObject(wire.toString());value.getJSONObject("prerequisites").getJSONArray("members").getJSONObject(0).put("unknown",0);bad.add(value);
        for(JSONObject input:bad)try{new GkdSpec(input);fail(input.toString());}catch(IllegalArgumentException|JSONException expected){}
    }
    @Test public void seededLastTriggerOracleDoesNotBecomeASetOfHistoricalHits()throws Exception{
        Random random=new Random(0xAC713);
        for(int sample=0;sample<80;sample++){
            JSONObject[] definitions=new JSONObject[8];List<Set<Integer>> deps=new ArrayList<>();
            for(int k=0;k<8;k++){Set<Integer> pre=new HashSet<>();JSONArray raw=new JSONArray();if(k>0)for(int j=0;j<3;j++)if(random.nextBoolean()){int p=random.nextInt(8);pre.add(p);raw.put(p);}
                deps.add(pre);definitions[k]=rule(k).put("preKeys",raw);}
            List<Rule> rules=enabled(parse(new JSONObject(),definitions));assertEquals(8,rules.size());GkdPrerequisites.Runtime runtime=new GkdPrerequisites.Runtime(rules);Integer last=null;
            for(int step=0;step<80;step++){
                int next=random.nextInt(10);for(int k=0;k<8;k++)assertEquals("sample="+sample+" step="+step,deps.get(k).isEmpty() || last!=null && deps.get(k).contains(last),runtime.eligible(rules.get(k)));
                if(next==8){runtime.clear();last=null;}else if(next==9){runtime.accepted(null);last=null;}else{
                    boolean allowed=deps.get(next).isEmpty() || last!=null && deps.get(next).contains(last);runtime.accepted(rules.get(next));last=allowed?next:null;
                }
            }
        }
    }
}
