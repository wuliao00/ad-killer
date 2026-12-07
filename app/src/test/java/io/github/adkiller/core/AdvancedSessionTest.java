package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class AdvancedSessionTest {
    private static final String PKG="com.example.test",ACT=PKG+".Page";
    private static final AppVersion VERSION=new AppVersion(7,"v7");
    private List<Rule> rules()throws Exception {
        String source="{apps:[{id:'"+PKG+"',groups:[{rules:[{key:0,matches:\"[text='跳过广告']\"},{key:1,preKeys:[0],matches:\"[text='跳过广告']\"},{key:2,preKeys:[1],matches:\"[text='跳过广告']\"},{key:3,preKeys:[2],matches:\"[text='跳过广告']\"}]}]}]}";
        List<Rule> enabled=new ArrayList<>();for(Rule r:RuleImport.parseForApps(source,Collections.emptyList(),null,SnapshotSelectors::validate).rules)
            enabled.add(new Rule(r.id,r.packageName,r.label,r.viewId,true,true,r.gkd));return enabled;
    }
    private AdvancedSession session(){return new AdvancedSession(PKG,ACT,1,9,VERSION,0);}
    @Test public void threeDistinctDirectSuccessorsNeedConfirmationAndSpacing()throws Exception {
        List<Rule> r=rules();AdvancedSession s=session();assertTrue(s.canAttempt(r.get(0),150));assertFalse(s.canAttempt(r.get(1),150));
        assertTrue(s.attempted(r.get(0),150));assertFalse(s.canScan(500));assertFalse(s.canAttempt(r.get(1),1650));
        s.completed(true,530);assertEquals(1120,s.continuationDelay(530));assertFalse(s.canAttempt(r.get(1),1649));assertTrue(s.canAttempt(r.get(1),1650));
        assertFalse(s.canAttempt(r.get(0),1650));assertFalse(s.canAttempt(r.get(2),1650));assertTrue(s.attempted(r.get(1),1650));
        s.completed(true,2030);assertTrue(s.attempted(r.get(2),3150));s.completed(true,3530);
        assertFalse(s.canScan(4650));assertFalse(s.canAttempt(r.get(3),4650));assertEquals(-1,s.continuationDelay(4650));
    }
    @Test public void unconfirmedFalseDuplicateOrOutOfOrderCompletionCannotReopen()throws Exception {
        List<Rule> r=rules();AdvancedSession s=session();s.completed(true,50);assertFalse(s.canScan(150));
        s=session();assertTrue(s.attempted(r.get(0),150));s.completed(false,730);assertFalse(s.canAttempt(r.get(1),1650));s.completed(true,1800);assertFalse(s.canScan(1800));
        s=session();assertTrue(s.attempted(r.get(0),150));s.completed(true,530);s.completed(true,540);assertFalse(s.canScan(1650));
    }
    @Test public void anyContextChangeIsTerminalIncludingRestoringOriginalValues() {
        for(int change=0;change<6;change++){
            AdvancedSession s=session();assertFalse(s.context(change==0?"com.example.other":PKG,change==1?PKG+".Other":ACT,change==2?2:1,change==3?10:9,
                    change==4?new AppVersion(8,"v7"):change==5?new AppVersion(7,"v8"):VERSION,100));
            assertFalse(s.context(PKG,ACT,1,9,VERSION,200));assertFalse(s.canScan(200));
        }
    }
    @Test public void unknownOrExternalActivityAndUnknownMetadataNeverAuthorize() {
        for(String activity:Arrays.asList(null,".Page","android.app.Dialog",PKG+".Bad..Page"))assertFalse(new AdvancedSession(PKG,activity,1,9,VERSION,0).canScan(150));
        for(AppVersion version:Arrays.asList(null,AppVersion.UNKNOWN,new AppVersion(7,null),new AppVersion(7,"")))assertFalse(new AdvancedSession(PKG,ACT,1,9,version,0).canScan(150));
        assertFalse(new AdvancedSession(PKG,ACT,-1,9,VERSION,0).canScan(150));
    }
    @Test public void clocksExpiryStopAndForeignGraphsCannotExtendOrCross()throws Exception {
        List<Rule> r=rules(),other=rules();AdvancedSession s=session();assertTrue(s.attempted(r.get(0),150));s.completed(true,530);
        assertFalse(s.canAttempt(other.get(1),1650));assertTrue(s.canAttempt(r.get(1),1650));assertFalse(s.canScan(1649));assertFalse(s.canScan(1800));
        s=session();assertTrue(s.canScan(9999));assertFalse(s.canScan(10000));assertFalse(s.canScan(9999));
        s=session();s.stop();assertFalse(s.attempted(r.get(0),150));
    }
    @Test public void nativeDisabledMissingPrerequisitesAndOtherPackagesNeverEnterAdvanced()throws Exception {
        AdvancedSession s=session();Rule r=rules().get(0);
        assertFalse(s.canAttempt(new Rule("native",PKG,"跳过广告","",true,false),150));
        assertFalse(s.canAttempt(new Rule(r.id,r.packageName,r.label,r.viewId,false,true,r.gkd),150));
        assertFalse(s.canAttempt(new Rule(r.id,"com.example.other",r.label,r.viewId,true,true,r.gkd),150));
        assertTrue(s.canAttempt(r,150));
    }
    @Test public void authorizationIsInternalAndExternalImportAlwaysClearsIt()throws Exception {
        Config c=new Config();assertTrue(c.advancedApps.isEmpty());c.master=true;c.privileged=true;c.advancedApps.add(PKG);c.enabledApps.add(PKG);
        String json=c.toJson().toString();assertEquals(c.advancedApps,Config.fromJson(json).advancedApps);
        Config external=Config.fromImport(json);assertFalse(external.master);assertFalse(external.privileged);assertTrue(external.advancedApps.isEmpty());assertTrue(external.enabledApps.contains(PKG));
        JSONObject wire=c.toJson();wire.remove("advancedApps");assertTrue(Config.fromJson(wire.toString()).advancedApps.isEmpty());
        for(Object invalid:Arrays.asList(JSONObject.NULL,true,"com.example.test",new JSONArray().put(PKG).put(PKG),new JSONArray().put("android")))
            try{Config.fromJson(c.toJson().put("advancedApps",invalid).toString());fail(String.valueOf(invalid));}catch(IllegalArgumentException|JSONException expected){}
    }
    @Test public void nativePlanIsUnavailableDuringSubscriptionContinuation()throws Exception {
        List<Rule> r=rules();r.add(new Rule("native",PKG,"跳过广告","",true,false));RuleIndex index=new RuleIndex(PKG,r);
        NodeScanPlan basic=new NodeScanPlan(index,true,true,false,false);assertTrue(basic.nativeL1);assertTrue(basic.referenceL2);
        NodeScanPlan chain=new NodeScanPlan(index,true,true,false,false,false);assertFalse(chain.nativeL1);assertFalse(chain.legacyL2);assertFalse(chain.needsMainTree);assertTrue(chain.referenceL2);
    }
}
