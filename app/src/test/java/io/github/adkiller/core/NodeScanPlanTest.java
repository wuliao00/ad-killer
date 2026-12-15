package io.github.adkiller.core;

import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class NodeScanPlanTest {
    private static final String PKG="com.example.test";
    private Rule local(boolean enabled,String pkg){return new Rule("local",pkg,"跳过广告",pkg+":id/skip",enabled,true);}
    private Rule subscription(boolean reference,boolean ordered)throws Exception{
        JSONObject definition=new JSONObject().put("matches","[text='跳过广告']");
        if(reference)definition.put("matchRoot",true);if(ordered)definition.put("order",0);
        String source=new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id",PKG).put("groups",new JSONArray()
                .put(new JSONObject().put("rules",new JSONArray().put(definition)))))).toString();
        RuleImport.Report report=RuleImport.parseForApps(source,Collections.emptyList(),null,SnapshotSelectors::validate);
        assertEquals(report.summary().toString(),1,report.rules.size());Rule r=report.rules.get(0);
        return new Rule(r.id,r.packageName,r.label,r.viewId,true,r.textOnly,r.gkd);
    }
    private NodeScanPlan plan(List<Rule> rules,boolean startup,boolean builtin,boolean scene,boolean video){
        return new NodeScanPlan(new RuleIndex(PKG,rules),startup,builtin,scene,video);
    }
    @Test public void emptyDisabledAndOtherPackageRulesNeedNoTreeOrSystemQuery(){
        for(List<Rule> rules:Arrays.asList(Collections.<Rule>emptyList(),Arrays.asList(local(false,PKG),local(true,"com.example.other")))){
            NodeScanPlan p=plan(rules,true,false,false,false);
            assertFalse(p.needsRoot);assertFalse(p.needsMainTree);assertFalse(p.nativeL1);assertFalse(p.legacyL2);assertFalse(p.referenceL2);
        }
    }
    @Test public void builtinAndEnabledNativeKeepTheirFullL1Buffer(){
        NodeScanPlan builtin=plan(Collections.emptyList(),true,true,false,false);
        assertTrue(builtin.nativeL1 && builtin.needsRoot && builtin.needsMainTree);assertFalse(builtin.legacyL2 || builtin.referenceL2);
        NodeScanPlan nativeRule=plan(Collections.singletonList(local(true,PKG)),true,false,false,false);
        assertTrue(nativeRule.nativeL1 && nativeRule.needsRoot && nativeRule.needsMainTree);
    }
    @Test public void referenceOnlySkipsMainBufferWithoutSkippingCompleteReferenceTree()throws Exception{
        NodeScanPlan p=plan(Collections.singletonList(subscription(true,false)),true,false,false,false);
        assertTrue(p.referenceL2 && p.needsRoot);assertFalse(p.needsMainTree || p.nativeL1 || p.legacyL2);
    }
    @Test public void legacySubscriptionStillUsesOriginalNodeBuffer()throws Exception{
        NodeScanPlan p=plan(Collections.singletonList(subscription(false,false)),true,false,false,false);
        assertTrue(p.legacyL2 && p.needsMainTree && p.needsRoot);assertFalse(p.referenceL2 || p.nativeL1);
    }
    @Test public void unorderedMixedLegacyAndReferenceKeepBothPaths()throws Exception{
        NodeScanPlan p=plan(Arrays.asList(subscription(true,false),subscription(false,false)),true,false,false,false);
        assertTrue(p.legacyL2 && p.referenceL2 && p.needsMainTree && p.needsRoot);assertFalse(p.nativeL1);
    }
    @Test public void orderedMixedGraphUsesStrictReferencePathNotPermissiveLegacyBuffer()throws Exception{
        NodeScanPlan p=plan(Arrays.asList(subscription(false,false),subscription(true,true)),true,false,false,false);
        assertTrue(p.referenceL2 && p.needsRoot);assertFalse(p.legacyL2 || p.needsMainTree || p.nativeL1);
        NodeScanPlan withLocal=plan(Arrays.asList(local(true,PKG),subscription(false,false),subscription(true,true)),true,false,false,false);
        assertTrue(withLocal.nativeL1 && withLocal.needsMainTree && withLocal.referenceL2);assertFalse(withLocal.legacyL2);
    }
    @Test public void videoKeepsItsBufferAndSceneKeepsItsOwnRootWithoutStartupAuthority(){
        NodeScanPlan video=plan(Collections.emptyList(),false,false,false,true);
        assertTrue(video.video && video.needsMainTree && video.needsRoot);assertFalse(video.nativeL1 || video.legacyL2 || video.referenceL2);
        NodeScanPlan scene=plan(Collections.emptyList(),false,false,true,false);
        assertTrue(scene.scene && scene.needsRoot);assertFalse(scene.needsMainTree || scene.nativeL1 || scene.legacyL2 || scene.referenceL2);
    }
    @Test public void exhaustedStartupDoesNotActivateAnyNativeOrSubscriptionPath()throws Exception{
        List<Rule> rules=Arrays.asList(local(true,PKG),subscription(false,false),subscription(true,true));
        NodeScanPlan p=plan(rules,false,true,false,false);
        assertFalse(p.needsRoot || p.needsMainTree || p.nativeL1 || p.legacyL2 || p.referenceL2);
    }
    @Test public void fullFlagMatrixElidesOnlyWorkWithNoConsumer()throws Exception{
        List<List<Rule>> sources=Arrays.asList(Collections.emptyList(),Collections.singletonList(local(true,PKG)),
                Collections.singletonList(subscription(false,false)),Collections.singletonList(subscription(true,false)),
                Arrays.asList(subscription(false,false),subscription(true,true)),Arrays.asList(local(false,PKG),local(true,"com.example.other")));
        for(List<Rule> source:sources)for(boolean startup:new boolean[]{false,true})for(boolean builtin:new boolean[]{false,true})
            for(boolean scene:new boolean[]{false,true})for(boolean video:new boolean[]{false,true}){
                RuleIndex index=new RuleIndex(PKG,source);NodeScanPlan p=new NodeScanPlan(index,startup,builtin,scene,video);
                assertEquals(startup && (builtin || !index.nativeRules.isEmpty()),p.nativeL1);
                assertEquals(startup && !index.orderedSubscriptions && index.subscriptionRules.stream().anyMatch(r->!r.gkd.reference),p.legacyL2);
                assertEquals(startup && index.subscriptionRules.stream().anyMatch(r->r.gkd.reference || index.orderedSubscriptions),p.referenceL2);
                assertEquals(p.nativeL1 || p.legacyL2 || video,p.needsMainTree);
                assertEquals(p.needsMainTree || scene || p.referenceL2,p.needsRoot);
            }
    }
    @Test public void planIsImmutableAndDoesNotModifyIndexOrSourceRules()throws Exception{
        Rule rule=subscription(true,true);List<Rule> source=new ArrayList<>(Collections.singletonList(rule));RuleIndex index=new RuleIndex(PKG,source);
        String original=rule.gkd.json().toString();NodeScanPlan p=new NodeScanPlan(index,true,false,false,false);source.clear();
        assertTrue(p.referenceL2 && !p.needsMainTree);assertEquals(1,index.subscriptionRules.size());assertEquals(original,rule.gkd.json().toString());
        try{new NodeScanPlan(null,true,true,true,true);fail();}catch(IllegalArgumentException expected){}
    }
}
