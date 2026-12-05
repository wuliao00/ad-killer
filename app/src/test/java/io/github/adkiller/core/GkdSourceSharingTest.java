package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** v8 is a bounded declaration-order cell copy, NOT a recursive dependency union or scheduler. */
public final class GkdSourceSharingTest {
    private static final String PKG="com.example.test";
    private JSONObject rule(int key)throws Exception{return new JSONObject().put("key",key).put("matches","[text='跳过广告']");}
    private RuleImport.Report parse(JSONObject group,JSONObject...rules)throws Exception{
        JSONArray list=new JSONArray();for(JSONObject rule:rules)list.put(rule);
        return RuleImport.parseForApps(new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id",PKG)
                .put("groups",new JSONArray().put(group.put("key",1).put("rules",list))))).toString(),Collections.emptyList(),null,SnapshotSelectors::validate);
    }
    private List<Rule> enabled(RuleImport.Report report){
        List<Rule> result=new ArrayList<>();for(Rule r:report.rules)result.add(new Rule(r.id,r.packageName,r.label,r.viewId,true,r.textOnly,r.gkd));return result;
    }
    private List<Rule> chain()throws Exception{
        RuleImport.Report report=parse(new JSONObject().put("actionMaximum",1).put("actionCd",0),
                rule(0).put("actionMaximumKey",1),rule(1).put("actionMaximumKey",2),rule(2));
        assertEquals(report.summary().toString(),3,report.rules.size());return enabled(report);
    }
    private GkdTiming.State state(GkdSharing.Runtime runtime,Rule rule,long now){GkdTiming.State state=runtime.state(rule,now-1000,now);assertNotNull(state);return state;}
    private boolean positive(GkdSharing.Runtime runtime,Rule rule,long now){return state(runtime,rule,now).positive(rule.gkd.timing,now-1000,now);}
    @Test public void forwardChainDoesNotRetroactivelyRebindEarlierAliases()throws Exception{
        List<Rule> rules=chain();GkdSharing graph=rules.get(0).gkd.sharing;assertTrue(graph.sourceOrdered);
        assertEquals(Arrays.asList(0,1,2),graph.bindingOrder);
        assertEquals(1,graph.members.get(0).countCell);assertEquals(2,graph.members.get(1).countCell);assertEquals(2,graph.members.get(2).countCell);
        GkdSharing.Runtime runtime=new GkdSharing.Runtime(rules);
        assertTrue(positive(runtime,rules.get(0),1100));state(runtime,rules.get(0),1100).attempted(1100);
        assertFalse(positive(runtime,rules.get(0),1101));assertTrue(positive(runtime,rules.get(1),1101));assertTrue(positive(runtime,rules.get(2),1101));
        state(runtime,rules.get(1),1101).attempted(1101);assertFalse(positive(runtime,rules.get(2),1102));
    }
    @Test public void declarationOrderIsSemanticButStaticScanOrderIsNotBindingOrder()throws Exception{
        List<Rule> rules=chain();GkdSharing original=rules.get(0).gkd.sharing;
        RuleImport.Report reverse=parse(new JSONObject().put("actionMaximum",1).put("actionCd",0),rule(2),rule(1).put("actionMaximumKey",2),rule(0).put("actionMaximumKey",1));
        GkdSharing reordered=reverse.rules.get(0).gkd.sharing;
        for(GkdSharing.Member member:reordered.members.values())assertEquals(2,member.countCell);
        assertNotEquals(original.signature,reordered.signature);
        List<Rule> ordered=enabled(parse(new JSONObject().put("actionMaximum",1).put("actionCd",0).put("matchRoot",true),
                rule(0).put("actionMaximumKey",1).put("order",10),rule(1).put("actionMaximumKey",2).put("order",0),rule(2).put("order",-10)));
        RuleIndex index=new RuleIndex(PKG,ordered);assertSame(ordered.get(2),index.subscriptionRules.get(0));
        assertEquals(Arrays.asList(0,1,2),index.subscriptionRules.get(0).gkd.sharing.bindingOrder);
        GkdSharing.Runtime runtime=new GkdSharing.Runtime(index.subscriptionRules);
        assertTrue(positive(runtime,ordered.get(0),1100));state(runtime,ordered.get(0),1100).attempted(1100);
        assertTrue(positive(runtime,ordered.get(2),1101));
        JSONObject wire=ordered.get(0).gkd.json();assertEquals("gkd-reference-v7",wire.getString("engine"));
        assertEquals("gkd-reference-v6",wire.getJSONObject("base").getString("engine"));
        assertEquals("gkd-reference-v8",wire.getJSONObject("base").getJSONObject("base").getString("engine"));
    }
    @Test public void cyclesAreFiniteSinglePassCopiesNotOneMergedComponent()throws Exception{
        List<Rule> rules=enabled(parse(new JSONObject().put("actionCd",0).put("actionMaximum",1),
                rule(0).put("actionMaximumKey",1),rule(1).put("actionMaximumKey",2),rule(2).put("actionMaximumKey",0)));
        assertEquals(3,rules.size());GkdSharing graph=rules.get(0).gkd.sharing;
        assertEquals(1,graph.members.get(0).countCell);assertEquals(2,graph.members.get(1).countCell);assertEquals(1,graph.members.get(2).countCell);
        GkdSharing.Runtime runtime=new GkdSharing.Runtime(rules);state(runtime,rules.get(0),1100).attempted(1100);
        assertFalse(positive(runtime,rules.get(2),1101));assertTrue(positive(runtime,rules.get(1),1101));
    }
    @Test public void countAndCooldownUseIndependentSourceOrderedCells()throws Exception{
        List<Rule> rules=enabled(parse(new JSONObject().put("actionCd",1000).put("actionMaximum",1),
                rule(0).put("actionMaximumKey",1).put("actionCdKey",2),
                rule(1).put("actionMaximumKey",2).put("actionCdKey",0),rule(2)));
        GkdSharing graph=rules.get(0).gkd.sharing;assertEquals(1,graph.members.get(0).countCell);
        for(GkdSharing.Member member:graph.members.values())assertEquals(2,member.cdCell);
        GkdSharing.Runtime runtime=new GkdSharing.Runtime(rules);state(runtime,rules.get(0),1100).attempted(1100);
        assertFalse(positive(runtime,rules.get(1),2099));assertTrue(positive(runtime,rules.get(1),2100));
        assertFalse(positive(runtime,rules.get(0),2100));state(runtime,rules.get(1),2100).attempted(2100);
        assertFalse(positive(runtime,rules.get(2),3100));
    }
    @Test public void parameterInheritanceUsesImmediateRawDonorNotTheResolvedCellOrRecursiveValue()throws Exception{
        List<Rule> rules=enabled(parse(new JSONObject().put("actionCd",700).put("actionMaximum",8),
                rule(0).put("actionMaximumKey",1).put("actionCdKey",1),
                rule(1).put("actionMaximumKey",2).put("actionCdKey",2),rule(2).put("actionMaximum",2).put("actionCd",4000)));
        assertEquals(3,rules.size());assertEquals(8,rules.get(0).gkd.timing.maximum);assertEquals(700,rules.get(0).gkd.timing.cooldown);
        assertEquals(2,rules.get(1).gkd.timing.maximum);assertEquals(4000,rules.get(1).gkd.timing.cooldown);
        assertEquals(1,rules.get(0).gkd.sharing.members.get(0).countCell);
    }
    @Test public void signedExtremesAreKeysNotArrayIndexesAndInvalidKeysStillRejectAtomically()throws Exception{
        List<Rule> rules=enabled(parse(new JSONObject().put("actionMaximumKey",Integer.MIN_VALUE),
                rule(Integer.MIN_VALUE).put("actionMaximum",0),rule(Integer.MAX_VALUE).put("actionMaximum",1)));
        assertEquals(2,rules.size());assertTrue(rules.get(1).gkd.sharing.sourceOrdered);
        assertEquals(Integer.MIN_VALUE,rules.get(1).gkd.sharing.members.get(Integer.MAX_VALUE).countCell);
        for(Object bad:new Object[]{JSONObject.NULL,"0",true,0.5,-2147483649L,2147483648L}){
            RuleImport.Report rejected=parse(new JSONObject(),rule(0),rule(1).put("actionCdKey",bad));
            assertTrue(String.valueOf(bad),rejected.rules.isEmpty());assertEquals(2,rejected.skipped);
        }
    }
    @Test public void v8RequiresAllDefinitionsEnabledAndCompleteUnlikeHistoricalV5()throws Exception{
        List<Rule> rules=chain();Rule a=rules.get(0);List<Rule> disabled=new ArrayList<>(rules);
        Rule b=rules.get(1);disabled.set(1,new Rule(b.id,b.packageName,b.label,b.viewId,false,b.textOnly,b.gkd));
        assertNull(new GkdSharing.Runtime(disabled).state(a,100,1100));
        assertNull(new GkdSharing.Runtime(rules.subList(0,2)).state(a,100,1100));
        List<Rule> duplicate=new ArrayList<>(rules);duplicate.add(a);assertNull(new GkdSharing.Runtime(duplicate).state(a,100,1100));
        List<Rule> v5=parse(new JSONObject(),rule(0),rule(1).put("actionCdKey",0)).rules;
        assertFalse(v5.get(0).enabled);assertFalse(v5.get(0).gkd.sharing.sourceOrdered);
        assertNotNull(new GkdSharing.Runtime(v5).state(v5.get(0),100,1100));
    }
    @Test public void versionBoundaryPreventsDowngradeAndLegacyGraphsKeepTheirOriginalSignature()throws Exception{
        for(Rule rule:chain()){
            JSONObject wire=rule.gkd.json();assertEquals("gkd-reference-v8",wire.getString("engine"));
            assertEquals("source-order-v1",wire.getJSONObject("sharing").getString("binding"));
            JSONObject missing=new JSONObject(wire.toString());missing.getJSONObject("sharing").remove("binding");
            try{new GkdSpec(missing);fail();}catch(IllegalArgumentException|JSONException expected){}
            JSONObject wrong=new JSONObject(wire.toString());wrong.getJSONObject("sharing").put("binding",true);
            try{new GkdSpec(wrong);fail();}catch(IllegalArgumentException|JSONException expected){}
            // Even a one-hop positive v8 graph has a critical marker, so retagging cannot relax
            // the v8 all-enabled requirement through an otherwise valid historical v5 shape.
            JSONObject oneHop=new JSONObject(wire.toString());JSONArray ms=oneHop.getJSONObject("sharing").getJSONArray("members");
            for(int i=0;i<ms.length();i++){ms.getJSONObject(i).remove("countKey");ms.getJSONObject(i).remove("cdKey");}
            new GkdSpec(oneHop);
            try{new GkdSpec(oneHop.put("engine","gkd-reference-v5"));fail();}catch(IllegalArgumentException expected){}

            try{new GkdSpec(new JSONObject(wire.toString()).put("engine","gkd-reference-v5"));fail();}catch(IllegalArgumentException expected){}
            try{new GkdSpec(new JSONObject(wire.toString()).put("engine","gkd-reference-v2"));fail();}catch(IllegalArgumentException expected){}
        }
        List<Rule> old=parse(new JSONObject(),rule(0),rule(1).put("actionCdKey",0)).rules;
        GkdSharing graph=old.get(0).gkd.sharing;JSONArray members=graph.json().getJSONArray("members");
        JSONObject swapped=graph.json().put("members",new JSONArray().put(members.get(1)).put(members.get(0)));
        assertEquals(graph.signature,new GkdSharing(swapped).signature);
        assertEquals("gkd-reference-v5",old.get(0).gkd.json().getString("engine"));
    }
    @Test public void differingStoredDeclarationOrdersConflictAndReturnedGraphsAreImmutable()throws Exception{
        List<Rule> rules=chain();Rule first=rules.get(0);JSONObject changed=first.gkd.json();JSONArray members=changed.getJSONObject("sharing").getJSONArray("members");
        changed.getJSONObject("sharing").put("members",new JSONArray().put(members.get(2)).put(members.get(1)).put(members.get(0)));
        Rule conflict=new Rule(first.id,PKG,first.label,first.viewId,true,first.textOnly,new GkdSpec(changed));
        assertNull(new GkdSharing.Runtime(Arrays.asList(conflict,rules.get(1),rules.get(2))).state(conflict,100,1100));
        try{first.gkd.sharing.bindingOrder.clear();fail();}catch(UnsupportedOperationException expected){}
        try{first.gkd.sharing.members.clear();fail();}catch(UnsupportedOperationException expected){}
        JSONObject copy=first.gkd.sharing.json();copy.getJSONArray("members").getJSONObject(0).put("countKey",0);
        assertEquals(1,first.gkd.sharing.members.get(0).countCell);
    }
    @Test public void eagerEpochResetMissingAndPackageIsolationDoNotEraseSiblingAttempts()throws Exception{
        List<Rule> rules=chain();List<Rule> combined=new ArrayList<>(rules);
        for(Rule r:rules)combined.add(new Rule(r.id,"com.example.other",r.label,r.viewId,true,r.textOnly,r.gkd));
        GkdSharing.Runtime runtime=new GkdSharing.Runtime(combined);Rule a=rules.get(1),b=rules.get(2);
        state(runtime,a,1100).attempted(1100);runtime.missing();assertFalse(positive(runtime,b,1101));
        assertTrue(positive(runtime,combined.get(4),1101));
        GkdTiming.State next=runtime.state(b,0,2000);assertNotNull(next);next.attempted(2000);
        assertFalse(runtime.state(a,1,2001).positive(a.gkd.timing,1,2001));
        assertNull(runtime.state(a,1000,2002)); // Earlier origin cannot reset a consumed shared count.
    }
    @Test public void randomGraphsMatchIndependentReferenceIdentityCopiesForBothDimensions()throws Exception{
        Random random=new Random(615448);
        for(int sample=0;sample<240;sample++){
            int n=1+random.nextInt(16);List<Integer> order=new ArrayList<>();for(int i=0;i<n;i++)order.add(i-8);Collections.shuffle(order,random);
            JSONObject[] definitions=new JSONObject[n];Map<Integer,Object> counts=new HashMap<>(),cds=new HashMap<>();
            Map<Integer,Integer> countLinks=new HashMap<>(),cdLinks=new HashMap<>();
            for(int key:order){counts.put(key,new Object());cds.put(key,new Object());}
            for(int i=0;i<n;i++){
                int key=order.get(i),count=order.get(random.nextInt(n)),cd=order.get(random.nextInt(n));
                definitions[i]=rule(key).put("actionMaximumKey",count).put("actionCdKey",cd);countLinks.put(key,count);cdLinks.put(key,cd);
            }
            Map<Object,Integer> countIds=new IdentityHashMap<>(),cdIds=new IdentityHashMap<>();
            for(int key:order){countIds.put(counts.get(key),key);cdIds.put(cds.get(key),key);}
            for(int key:order){counts.put(key,counts.get(countLinks.get(key)));cds.put(key,cds.get(cdLinks.get(key)));}
            RuleImport.Report report=parse(new JSONObject(),definitions);assertEquals("sample="+sample+" "+report.summary(),n,report.rules.size());
            GkdSharing graph=report.rules.get(0).gkd.sharing;
            for(int key:order){assertEquals((int)countIds.get(counts.get(key)),graph.members.get(key).countCell);assertEquals((int)cdIds.get(cds.get(key)),graph.members.get(key).cdCell);}
        }
    }
    @Test public void budgetsUnsupportedDependenciesAndMixedResetRemainAtomicRefusals()throws Exception{
        for(String field:Arrays.asList("preKeys","scopeKeys")){
            RuleImport.Report report=parse(new JSONObject(),rule(0).put("actionCdKey",1),rule(1).put("actionCdKey",0).put(field,new JSONArray().put(0)));
            assertTrue(report.rules.isEmpty());assertEquals(2,report.skipped);
        }
        assertTrue(parse(new JSONObject(),rule(0).put("actionCdKey",1).put("resetMatch","app"),rule(1).put("actionCdKey",0)).rules.isEmpty());
        JSONObject[] maximum=new JSONObject[32];for(int i=0;i<32;i++)maximum[i]=rule(i).put("actionCdKey",i==0?31:i-1);
        assertEquals(32,parse(new JSONObject(),maximum).rules.size());
        JSONObject[] over=Arrays.copyOf(maximum,33);over[32]=rule(32).put("actionCdKey",0);
        assertEquals(33,parse(new JSONObject(),over).skipped);
        assertTrue(parse(new JSONObject(),rule(0).put("actionCdKey",99),rule(1).put("actionCdKey",0)).rules.isEmpty());
    }
    @Test public void backupRoundTripPreservesNewGraphAndDefaultDisabledRulesWithoutEnablingMaster()throws Exception{
        RuleImport.Report report=parse(new JSONObject().put("order",-5).put("matchRoot",false),rule(0).put("actionCdKey",1),rule(1).put("actionCdKey",0));
        assertEquals(2,report.rules.size());Config config=new Config();config.master=true;config.rules.addAll(report.rules);
        Config restored=Config.fromImport(config.toJson().toString());assertFalse(restored.master);
        for(int i=0;i<2;i++){Rule r=restored.rules.get(i);assertFalse(r.enabled);assertTrue(r.gkd.sharing.sourceOrdered);
            assertEquals(report.rules.get(i).gkd.json().toString(),r.gkd.json().toString());assertEquals(-5,r.gkd.order.value);assertFalse(r.gkd.queryScope.matchRoot);}
        assertNull(new GkdSharing.Runtime(restored.rules).state(restored.rules.get(0),100,1100));
    }
}
