package io.github.adkiller;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.adkiller.core.*;
import io.github.adkiller.data.Config;
import io.github.adkiller.service.NodeEngine;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Synthetic event storm against a real fixture tree. Not real-ad or battery acceptance. */
final class CascadeProbe {
    private static final String PKG="io.github.adkiller.fixture",ACTIVITY=PKG+".FixtureActivity";
    static void run(Instrumentation test) throws Exception {
        UiAutomation automation=test.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        android.accessibilityservice.AccessibilityServiceInfo info=automation.getServiceInfo();
        info.flags=android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                |android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        automation.setServiceInfo(info);
        // The preceding screenshot probe leaves another fixture Activity active. Starting CLEAR_TASK is
        // asynchronous: package equality alone could immediately select its old (soon removed) window ID.
        test.getTargetContext().startActivity(new Intent(test.getTargetContext(),io.github.adkiller.ui.MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        waitWindow(automation,test.getTargetContext().getPackageName());
        test.getTargetContext().startActivity(new Intent().setComponent(new ComponentName(PKG,ACTIVITY))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
        final int id=waitWindow(automation,PKG);
        Config config=new Config();config.master=true;config.builtin=false;config.enabledApps.add(PKG);
        PerformanceWindow stats=new PerformanceWindow();AtomicInteger attempts=new AtomicInteger(),rootReads=new AtomicInteger();
        AtomicLong authorizationTime=new AtomicLong(),traceEpoch=new AtomicLong();
        AtomicInteger authorizationChecks=new AtomicInteger(),refusalCallbacks=new AtomicInteger();
        java.util.concurrent.atomic.AtomicReference<NodeEngine.ReferenceFailure> lastRefusal=new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicBoolean throwRefusalObserver=new java.util.concurrent.atomic.AtomicBoolean();
        java.util.concurrent.atomic.AtomicReference<AppVersion> metadata=new java.util.concurrent.atomic.AtomicReference<>(new AppVersion(1,null));
        AtomicInteger metadataReads=new AtomicInteger();java.util.concurrent.atomic.AtomicBoolean changeMetadata=new java.util.concurrent.atomic.AtomicBoolean();
        java.util.ArrayDeque<String> orderedTrace=new java.util.ArrayDeque<>();
        HandlerThread thread=new HandlerThread("cascade-test");thread.start();Handler handler=new Handler(thread.getLooper());
        NodeEngine engine=new NodeEngine(handler,new NodeEngine.Environment(){
            public Config config(){return config;}
            public boolean consented(){return true;}
            public boolean locked(){return false;}
            public AccessibilityNodeInfo root(){
                // Regression: L0 Binder work used to consume the 150/600ms epoch, provoking a
                // catch-up pass before the 350ms scan budget allowed it, then abandoning the window.
                if(rootReads.getAndIncrement()==0)SystemClock.sleep(700);
                return automation.getRootInActiveWindow();
            }
            public boolean mayClick(String pkg,Config candidate){authorizationChecks.incrementAndGet();authorizationTime.set(SystemClock.elapsedRealtime());return config.master && PKG.equals(pkg);}
            public void onAttempt(String pkg,boolean success){attempts.incrementAndGet();}
            public void windowEvents(){}
            public long versionCode(String pkg){return 1;}
            public AppVersion installedVersion(String pkg){
                int read=metadataReads.incrementAndGet();AppVersion value=metadata.get();
                return changeMetadata.get() && read>1?new AppVersion(value.code+1,value.name+"-changed"):value;
            }
            public void referenceRefused(NodeEngine.ReferenceFailure failure){
                refusalCallbacks.incrementAndGet();lastRefusal.set(failure);
                if(traceEpoch.get()>0)synchronized(orderedTrace){
                    if(orderedTrace.size()==8)orderedTrace.removeFirst();
                    orderedTrace.addLast("refused "+failure);
                }
                if(throwRefusalObserver.get())throw new IllegalStateException("Fixture diagnostic observer failure");
            }
            public void performance(long cpu,long wall,int tier,int nodes,int queries,long events,long rejected,boolean memoHit){
                stats.record(cpu,wall,tier,nodes,queries,events,rejected,memoHit);
                // Fixture-only ledger AFTER the engine has sampled its clocks. No node reads,
                // raw production logs, prewarming or deadline/attempt authority.
                if(traceEpoch.get()>0)synchronized(orderedTrace){
                    if(orderedTrace.size()==8)orderedTrace.removeFirst();
                    orderedTrace.addLast("elapsedMs="+(SystemClock.elapsedRealtime()-traceEpoch.get())
                            +" tier="+tier+" cpuNs="+cpu+" wallNs="+wall+" rootReads="+rootReads.get()
                            +" authorizationChecks="+authorizationChecks.get()+" outcomeCallbacks="+attempts.get()+" metadataReads="+metadataReads.get());
                }
            }
        });
        try{
            on(handler,()->{engine.reset();engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);
                for(int i=0;i<100;i++){engine.event(2048,PKG,ACTIVITY,id,0);engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);}});
            SystemClock.sleep(2400);on(handler,()->{});
            check(stats.json().getInt("samples")==3,"No-hit schedule was not exactly three passes: "+stats.json()+"; expectedWindow="+id+"; "+fixtureState(automation));
            on(handler,()->engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0));SystemClock.sleep(650);
            check(stats.json().getInt("samples")==3,"Duplicate event restarted exhausted window");
            check(attempts.get()==0,"Disabled rules caused an action");assertClicks(automation,0);
            check(rootReads.get()==1,"Empty plans read a root after the required L0 foreground check");
            assertNoMainBuffer(stats,"empty plan");
            on(handler,()->{config.rules.add(new Rule("fixture",PKG,"跳过广告",PKG+":id/skip",true,true));
                config.localRevision++;engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);});
            SystemClock.sleep(2400);on(handler,()->{});
            check(stats.json().getInt("samples")==1,"Hit did not short-circuit remaining passes: "+stats.json()+"; attempts="+attempts.get()+"; "+fixtureState(automation));
            check(stats.json().getLong("queries")>=1,"Indexed node query did not execute");
            check(attempts.get()==1,"Action outcome was not reported exactly once");assertClicks(automation,1);
            on(handler,()->{for(int i=0;i<100;i++)engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);});
            SystemClock.sleep(650);check(stats.json().getInt("samples")==1,"Attempted session rearmed");assertClicks(automation,1);
            on(handler,()->{config.master=false;engine.reset();engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);});
            SystemClock.sleep(650);check(stats.json().getInt("samples")==1,"Paused engine scanned");assertClicks(automation,1);
            // Real execution of a relational/function selector, with native rules and builtins off.
            Rule absent=referenceRule("fixture-click-count:99");
            on(handler,()->{config.master=true;config.rules.clear();config.rules.add(absent);config.localRevision++;
                engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);});
            SystemClock.sleep(2400);on(handler,()->{});
            check(attempts.get()==1,"A false sibling relation caused an action");assertClicks(automation,1);
            Rule unsafe=referenceExpression("Button[text='跳过广告'] <n @FrameLayout[childCount=2]");
            on(handler,()->{config.rules.clear();config.rules.add(unsafe);config.localRevision++;
                engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);});
            SystemClock.sleep(2400);on(handler,()->{});
            check(attempts.get()==1,"Marked container bypassed safe target checks");assertClicks(automation,1);
            Rule related=referenceRule("fixture-click-count:1");
            on(handler,()->{config.rules.clear();config.rules.add(related);config.localRevision++;
                engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);});
            SystemClock.sleep(2600);on(handler,()->{});
            check(attempts.get()==2,"Reference runtime did not execute exactly one authorized action: "+stats.json());assertClicks(automation,2);
            check(stats.json().getJSONArray("paths").getJSONObject(1).getInt("samples")>=1,"Reference action bypassed L2");
            assertNoMainBuffer(stats,"reference-only hit");
            long passes=stats.json().getInt("samples");SystemClock.sleep(650);
            check(stats.json().getInt("samples")==passes,"Reference hit left scanning tasks active");assertClicks(automation,2);
            String marker="[text='fixture-click-count:2']",skip="[text='跳过广告']",missing="[text='never-present']";
            org.json.JSONArray positive=new org.json.JSONArray().put(marker).put(skip);
            org.json.JSONObject[] blocked={
                new org.json.JSONObject().put("matches",positive).put("excludeMatches",marker),
                new org.json.JSONObject().put("matches",positive).put("excludeAllMatches",new org.json.JSONArray().put(missing).put(marker)),
                new org.json.JSONObject().put("matches",new org.json.JSONArray().put(skip).put(marker)),
                new org.json.JSONObject().put("anyMatches",new org.json.JSONArray().put(marker).put(skip))
            };
            for(org.json.JSONObject definition:blocked){
                Rule blockedRule=referenceSpec(definition);check(blockedRule.gkd.compound,"Compound rule was downgraded");
                on(handler,()->{config.rules.clear();config.rules.add(blockedRule);config.localRevision++;
                    engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);});
                SystemClock.sleep(2400);on(handler,()->{});
                check(attempts.get()==2,"Exclusion/first-or-last target semantics bypassed");assertClicks(automation,2);
            }
            Rule compound=referenceSpec(new org.json.JSONObject().put("matches",positive)
                    .put("anyMatches",new org.json.JSONArray().put(missing).put(marker))
                    .put("excludeMatches",missing).put("excludeAllMatches",missing));
            on(handler,()->{config.rules.clear();config.rules.add(compound);config.localRevision++;
                engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);});
            SystemClock.sleep(2600);on(handler,()->{});
            check(attempts.get()==3,"Compound runtime did not execute authorized target: "+stats.json());assertClicks(automation,3);
            // Timing must participate in the real shared action path, not merely import/diagnostics.
            for(org.json.JSONObject definition:new org.json.JSONObject[]{
                    new org.json.JSONObject().put("matches",skip).put("matchDelay",10000),
                    new org.json.JSONObject().put("matches",skip).put("actionDelay",10000),
                    new org.json.JSONObject().put("matches",skip).put("matchTime",0),
                    new org.json.JSONObject().put("matches",skip).put("actionMaximum",0)}){
                Rule waiting=referenceSpec(definition);check(waiting.gkd.timing!=null,"Timing metadata was dropped");
                on(handler,()->{config.rules.clear();config.rules.add(waiting);config.localRevision++;
                    engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);});
                SystemClock.sleep(2400);on(handler,()->{});
                check(attempts.get()==3,"Unready/expired/zero-maximum rule clicked");assertClicks(automation,3);
                check(stats.json().getInt("samples")==3,"Timing added polling or bypassed the three-pass cap");
            }
            Rule delayed=referenceSpec(new org.json.JSONObject().put("matches",skip).put("matchDelay",400)
                    .put("actionDelay",600).put("actionCd",5000).put("actionMaximum",1).put("resetMatch","app"));
            on(handler,()->{config.rules.clear();config.rules.add(delayed);config.localRevision++;
                engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);});
            SystemClock.sleep(850);on(handler,()->{config.master=false;engine.reset();});
            SystemClock.sleep(1700);on(handler,()->{});
            check(attempts.get()==3,"Paused delay dispatched a captured node");assertClicks(automation,3);
            long delayedEpoch=SystemClock.elapsedRealtime();authorizationTime.set(0);
            on(handler,()->{config.master=true;engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);});
            SystemClock.sleep(2600);on(handler,()->{});
            check(attempts.get()==4,"Fresh delayed group did not execute once: "+stats.json());assertClicks(automation,4);
            check(authorizationTime.get()-delayedEpoch>=1000,"Delay was bypassed before synchronous authorization");
            SystemClock.sleep(700);on(handler,()->{});assertClicks(automation,4);
            check(stats.json().getInt("samples")==3,"Delayed action did not use exactly the existing three passes");
            // Explicit v4 inheritance must reach the same safe action path, while whitelist still wins.
            Rule overriding=referenceSpec(new org.json.JSONObject().put("matches",skip).put("matchDelay",0)
                    .put("actionDelay",0).put("actionMaximum",1),new org.json.JSONObject()
                    .put("matchDelay",9000).put("actionDelay",9000).put("actionMaximum",0));
            check("gkd-reference-v4".equals(overriding.gkd.json().getString("engine")),"Missing v4 marker");
            on(handler,()->{config.rules.clear();config.rules.add(overriding);config.whitelist.add(PKG);config.localRevision++;
                engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);});
            SystemClock.sleep(700);on(handler,()->{});
            check(attempts.get()==4 && stats.json().getInt("samples")==0,"Inheritance bypassed whitelist");assertClicks(automation,4);
            on(handler,()->{config.whitelist.clear();config.localRevision++;engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,id,0);});
            SystemClock.sleep(2400);on(handler,()->{});
            check(attempts.get()==5 && stats.json().getInt("samples")==1,"Rule values did not override group values");assertClicks(automation,5);
            // Switching actual Activities inside one selected package must not restart the app/session clock.
            // The same 2500ms delay is already elapsed for reset=app, but not for reset=activity/default.
            int expectedAttempts=5;
            for(String resetMode:new String[]{"activity","app","default"}){
                int firstWindow=launchFixture(test,automation,ACTIVITY);
                org.json.JSONObject definition=new org.json.JSONObject().put("matches",skip).put("matchDelay",2500);
                if(!"default".equals(resetMode))definition.put("resetMatch",resetMode);
                Rule switching=referenceSpec(definition);
                on(handler,()->{config.rules.clear();config.rules.add(switching);config.localRevision++;engine.reset();stats.clear();
                    engine.event(WindowGate.STATE,PKG,ACTIVITY,firstWindow,0);});
                SystemClock.sleep(2700);on(handler,()->{});
                check(attempts.get()==expectedAttempts,"Delay executed in exhausted first Activity");assertClicks(automation,0);
                String alternate=PKG+".AlternateFixtureActivity";
                int secondWindow=launchFixture(test,automation,alternate);
                on(handler,()->{stats.clear();engine.event(WindowGate.STATE,PKG,alternate,secondWindow,0);
                    for(int i=0;i<100;i++)engine.event(WindowGate.STATE,PKG,alternate,secondWindow,0);});
                SystemClock.sleep(2400);on(handler,()->{});
                if("app".equals(resetMode))expectedAttempts++;
                check(attempts.get()==expectedAttempts,"Wrong reset clock for "+resetMode+": "+stats.json());
                assertClicks(automation,"app".equals(resetMode)?1:0);
                check(stats.json().getInt("samples")==("app".equals(resetMode)?1:3),"Reset changed the bounded pass count for "+resetMode+": "+stats.json()+"; "+fixtureState(automation));
            }
            // v5 resolves shared defaults in the real runtime, not only in an import report.
            int sharedWindow=launchFixture(test,automation,ACTIVITY);
            java.util.List<Rule> zeroShared=sharedRules(false);
            on(handler,()->{config.rules.clear();config.rules.addAll(zeroShared);config.localRevision++;
                engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,sharedWindow,0);});
            SystemClock.sleep(2400);on(handler,()->{});
            check(attempts.get()==6 && stats.json().getInt("samples")==3,"Shared maximum zero was ignored: "+stats.json());assertClicks(automation,0);
            java.util.List<Rule> ownShared=sharedRules(true);
            on(handler,()->{config.rules.clear();config.rules.add(ownShared.get(1));config.localRevision++;
                engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,sharedWindow,0);});
            SystemClock.sleep(2400);on(handler,()->{});
            check(attempts.get()==6 && stats.json().getInt("samples")==3,"Incomplete shared graph executed");assertClicks(automation,0);
            on(handler,()->{config.rules.clear();config.rules.addAll(ownShared);config.localRevision++;
                engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,sharedWindow,0);});
            SystemClock.sleep(2400);on(handler,()->{});
            check(attempts.get()==7,"Own explicit maximum did not override shared default: "+stats.json());assertClicks(automation,1);
            int sharedPasses=stats.json().getInt("samples");
            on(handler,()->{for(int i=0;i<100;i++)engine.event(WindowGate.STATE,PKG,ACTIVITY,sharedWindow,0);});
            SystemClock.sleep(700);on(handler,()->{});
            check(attempts.get()==7 && stats.json().getInt("samples")==sharedPasses,"Sharing rearmed the once-per-session gate");assertClicks(automation,1);
            // A full input-bearing tree must not become a pruned tree that satisfies a negative rule.
            test.getTargetContext().startActivity(new Intent(test.getTargetContext(),io.github.adkiller.ui.MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitWindow(automation,test.getTargetContext().getPackageName());
            test.getTargetContext().startActivity(new Intent().setComponent(new ComponentName(PKG,ACTIVITY))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK).putExtra("editable",true));
            int inputWindow=waitWindow(automation,PKG);SystemClock.sleep(500);
            Rule inputRule=referenceExpression("@Button[text='跳过广告'] <n FrameLayout[childCount>=2]");
            on(handler,()->{config.rules.clear();config.rules.add(inputRule);config.localRevision++;
                engine.reset();engine.event(WindowGate.STATE,PKG,ACTIVITY,inputWindow,0);});
            SystemClock.sleep(2400);on(handler,()->{});
            check(attempts.get()==7,"Input-bearing reference tree was accepted");assertClicks(automation,0);
            // Static order must precede node traversal, including a historical single-node rule.
            for(int scenario=0;scenario<6;scenario++){
                int orderedWindow=launchFixture(test,automation,ACTIVITY,true,false);
                java.util.List<Rule> orderedRules=orderRules(scenario);final int before=attempts.get();
                on(handler,()->{config.rules.clear();config.rules.addAll(orderedRules);config.localRevision++;
                    engine.reset();stats.clear();beginTrace(orderedTrace,authorizationChecks,traceEpoch);
                    engine.event(WindowGate.STATE,PKG,ACTIVITY,orderedWindow,0);});
                SystemClock.sleep(2400);on(handler,()->{});
                check(attempts.get()==before+1,"Ordered L2 did not make one attempt in scenario "+scenario+": "+stats.json());
                assertClicks(automation,scenario==2 || scenario==5?1:0);assertSecondClicks(automation,scenario==2 || scenario==5?0:1);
                if(stats.json().getInt("samples")!=1){
                    throw new AssertionError("Ordered hit left follow-up scans active; scenario="+scenario
                            +"; "+stats.json()+"; fixturePassLedger="+trace(orderedTrace)+"; "+fixtureState(automation));
                }
                if(scenario!=5)assertNoMainBuffer(stats,"ordered subscription-only hit "+scenario);
                else check(stats.json().getLong("queries")>=1,"Mixed ordered rules elided the native L1 query");
                on(handler,()->{for(int i=0;i<100;i++)engine.event(WindowGate.STATE,PKG,ACTIVITY,orderedWindow,0);});
                SystemClock.sleep(500);on(handler,()->{});check(attempts.get()==before+1,"Order rearmed the once-per-session cap");
            }
            on(handler,()->traceEpoch.set(0));
            int orderedInput=launchFixture(test,automation,ACTIVITY,true,true);
            java.util.List<Rule> mixed=orderRules(1);final int beforeInput=attempts.get(),beforeRefusals=refusalCallbacks.get();
            on(handler,()->{throwRefusalObserver.set(true);config.rules.clear();config.rules.addAll(mixed);config.localRevision++;
                engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,orderedInput,0);});
            SystemClock.sleep(2400);on(handler,()->{});
            check(attempts.get()==beforeInput && stats.json().getInt("samples")==3,"Ordered mixed legacy path bypassed complete-tree rejection");
            NodeEngine.ReferenceFailure refusal=lastRefusal.get();
            check(refusalCallbacks.get()==beforeRefusals+3 && refusal!=null
                    && refusal.phase==NodeEngine.ReferencePhase.CAPTURE && refusal.reason==NodeEngine.ReferenceReason.TREE_INPUT
                    && refusal.operations==-1 && refusal.elapsedNs==-1,"Incomplete-tree refusal checkpoint missing or invented timing");
            on(handler,()->throwRefusalObserver.set(false));
            assertClicks(automation,0);assertSecondClicks(automation,0);

            // matchRoot is a query START, not root-only matching. Descendant controls remain targets.
            for(int scopeCase=0;scopeCase<4;scopeCase++){
                final int scenario=scopeCase;int scopeWindow=launchFixture(test,automation,ACTIVITY,false,scenario==3);
                org.json.JSONObject group=new org.json.JSONObject().put("matchRoot",true);
                org.json.JSONObject definition=new org.json.JSONObject().put("matches",scenario==2
                        ?"[parent=null && id='"+PKG+":id/skip']":"[id='"+PKG+":id/skip']");
                if(scenario==1){group.put("order",-3);definition.put("matchRoot",false);}
                Rule scoped=referenceSpec(definition,group);final int beforeScope=attempts.get();
                check(scoped.gkd.queryScope!=null && scoped.gkd.queryScope.matchRoot!=(scenario==1),"Query-start fixture lost override");
                on(handler,()->{config.rules.clear();config.rules.add(scoped);config.localRevision++;
                    engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,scopeWindow,0);});
                SystemClock.sleep(2400);on(handler,()->{});boolean hit=scenario<2;
                check(attempts.get()==beforeScope+(hit?1:0),"Query-start descendant/root predicate/input gate mismatch in "+scenario+": "+stats.json());
                check(stats.json().getInt("samples")== (hit?1:3),"Query-start changed three-pass/stop-on-hit policy");
                assertClicks(automation,hit?1:0);
                on(handler,()->{for(int i=0;i<100;i++)engine.event(WindowGate.STATE,PKG,ACTIVITY,scopeWindow,0);});
                SystemClock.sleep(500);on(handler,()->{});
                check(attempts.get()==beforeScope+(hit?1:0),"Query-start rearmed attempts");
            }

            // v8 follows declaration-order state binding, while all final click/tree/session guards stay.
            java.util.List<Rule> sourceSharing=sourceSharedRules();final int beforeSource=attempts.get();
            for(int sourceCase=0;sourceCase<4;sourceCase++){
                final int scenario=sourceCase;
                int sourceWindow=launchFixture(test,automation,ACTIVITY,false,scenario==3);
                on(handler,()->{
                    config.rules.clear();
                    if(scenario==1)config.rules.add(sourceSharing.get(2));
                    else for(int i=0;i<sourceSharing.size();i++){
                        Rule r=sourceSharing.get(i);boolean enabled=!(scenario==0 && i==1);
                        config.rules.add(new Rule(r.id,r.packageName,r.label,r.viewId,enabled,r.textOnly,r.gkd));
                    }
                    config.localRevision++;engine.reset();stats.clear();engine.event(WindowGate.STATE,PKG,ACTIVITY,sourceWindow,0);
                });
                SystemClock.sleep(2400);on(handler,()->{});
                int expected=beforeSource+(scenario>=2?1:0);
                check(attempts.get()==expected,"Source-order sharing bypassed enabled/complete-tree/once gates in "+scenario+": "+stats.json());
                check(stats.json().getInt("samples")== (scenario==2?1:3),"Source-order sharing changed bounded scan counts in "+scenario+": "+stats.json());
                assertClicks(automation,scenario==2?1:0);assertNoMainBuffer(stats,"source-order sharing "+scenario);
                on(handler,()->{for(int i=0;i<100;i++)engine.event(WindowGate.STATE,PKG,ACTIVITY,sourceWindow,0);});
                SystemClock.sleep(500);on(handler,()->{});
                check(attempts.get()==expected && stats.json().getInt("samples")== (scenario==2?1:3),"Source-order sharing rearmed an exhausted/attempted context");
            }

            // v9 tests the actual installed fixture name, and separately injects metadata loss/change.
            android.content.pm.PackageInfo installed=test.getTargetContext().getPackageManager().getPackageInfo(PKG,0);
            AppVersion fixtureVersion=new AppVersion(android.os.Build.VERSION.SDK_INT>=28?installed.getLongVersionCode():installed.versionCode,installed.versionName);
            check(fixtureVersion.name!=null,"Installed fixture version name unavailable");
            for(int versionCase=0;versionCase<7;versionCase++){
                final int scenario=versionCase;
                int versionWindow=launchFixture(test,automation,ACTIVITY,false,scenario==6);
                org.json.JSONObject group=new org.json.JSONObject().put("versionNames",fixtureVersion.name);
                org.json.JSONObject definition=new org.json.JSONObject().put("matches","[id='"+PKG+":id/skip']");
                if(scenario==0){group.put("versionNames","never-the-installed-version");definition.put("versionName",new org.json.JSONObject());}
                if(scenario==1)definition.put("versionNames",new org.json.JSONArray());
                if(scenario==2)definition.put("excludeVersionNames",fixtureVersion.name);
                Rule versionRule=referenceSpec(definition,group);final int before=attempts.get();
                check(versionRule.gkd.versionName!=null,"Version-name fixture lost v9 condition");
                on(handler,()->{
                    metadata.set(scenario==3?AppVersion.UNKNOWN:fixtureVersion);changeMetadata.set(scenario==5);metadataReads.set(0);
                    config.rules.clear();config.rules.add(versionRule);config.localRevision++;
                    engine.reset();stats.clear();beginTrace(orderedTrace,authorizationChecks,traceEpoch);
                    engine.event(WindowGate.STATE,PKG,ACTIVITY,versionWindow,0);
                });
                SystemClock.sleep(2400);on(handler,()->{});boolean hit=scenario==0 || scenario==4;
                check(attempts.get()==before+(hit?1:0),"Version-name/unknown/update/input gate failed in "+scenario+": "+stats.json()+"; fixturePassLedger="+trace(orderedTrace));
                check(stats.json().getInt("samples")==(hit?1:3),"Version-name changed first-hit/three-pass cap in "+scenario+": "+stats.json()+"; fixturePassLedger="+trace(orderedTrace));
                assertClicks(automation,hit?1:0);assertNoMainBuffer(stats,"version-name "+scenario);
                int reads=metadataReads.get();
                if(scenario==5 || hit)check(reads>=2,"Version name was not re-read before action authorization");
                if(scenario==1 || scenario==2 || scenario==3)check(reads==1,"Ineligible version repeatedly queried package metadata");
                on(handler,()->{for(int i=0;i<100;i++)engine.event(WindowGate.STATE,PKG,ACTIVITY,versionWindow,0);});
                SystemClock.sleep(500);on(handler,()->{});
                check(metadataReads.get()==reads && attempts.get()==before+(hit?1:0),"Duplicate event re-read versions or rearmed action");
            }
            // v11 patterns use the installed name plus explicit misses, exclusions and final metadata changes.
            android.content.pm.PackageInfo installed=test.getTargetContext().getPackageManager().getPackageInfo(PKG,0);
            AppVersion fixtureVersion=new AppVersion(android.os.Build.VERSION.SDK_INT>=28?installed.getLongVersionCode():installed.versionCode,installed.versionName);
            check(fixtureVersion.name!=null,"Installed fixture version name unavailable");
            for(int versionCase=0;versionCase<8;versionCase++){
                final int scenario=versionCase;
                int versionWindow=launchFixture(test,automation,ACTIVITY,false,scenario==6);
                org.json.JSONObject group=new org.json.JSONObject().put("versionName",new org.json.JSONObject().put("pattern",".*"));
                org.json.JSONObject definition=new org.json.JSONObject().put("matches","[id='"+PKG+":id/skip']");
                if(scenario==0){group.put("versionName",new org.json.JSONObject().put("pattern","never-the-installed-version"));definition.put("versionName",new org.json.JSONObject());}
                if(scenario==1)group.getJSONObject("versionName").put("include",new org.json.JSONArray());
                if(scenario==2)group.getJSONObject("versionName").put("exclude",fixtureVersion.name);
                if(scenario==7)group.getJSONObject("versionName").put("pattern","never-the-installed-version");
                Rule versionRule=referenceSpec(definition,group);final int before=attempts.get();
                check(versionRule.gkd.versionName!=null && versionRule.gkd.versionName.patternSchema,"Version-pattern fixture lost v11 condition");
                on(handler,()->{
                    metadata.set(scenario==3?AppVersion.UNKNOWN:fixtureVersion);changeMetadata.set(scenario==5);metadataReads.set(0);
                    config.rules.clear();config.rules.add(versionRule);config.localRevision++;
                    engine.reset();stats.clear();beginTrace(orderedTrace,authorizationChecks,traceEpoch);
                    engine.event(WindowGate.STATE,PKG,ACTIVITY,versionWindow,0);
                });
                SystemClock.sleep(2400);on(handler,()->{});boolean hit=scenario==0 || scenario==4;
                check(attempts.get()==before+(hit?1:0),"Version-pattern/unknown/update/input gate failed in "+scenario+": "+stats.json()+"; fixturePassLedger="+trace(orderedTrace));
                check(stats.json().getInt("samples")==(hit?1:3),"Version-pattern changed first-hit/three-pass cap in "+scenario+": "+stats.json()+"; fixturePassLedger="+trace(orderedTrace));
                assertClicks(automation,hit?1:0);assertNoMainBuffer(stats,"version-pattern "+scenario);
                int reads=metadataReads.get();
                if(scenario==5 || hit)check(reads>=2,"Version name was not re-read before action authorization");
                if(scenario==1 || scenario==2 || scenario==3 || scenario==7)check(reads==1,"Ineligible version repeatedly queried package metadata");
                on(handler,()->{for(int i=0;i<100;i++)engine.event(WindowGate.STATE,PKG,ACTIVITY,versionWindow,0);});
                SystemClock.sleep(500);on(handler,()->{});
                check(metadataReads.get()==reads && attempts.get()==before+(hit?1:0),"Duplicate event re-read versions or rearmed action");
            }
            // v10 modern integer matchers use the same installed PackageInfo observation.
            check(fixtureVersion.code>=0 && fixtureVersion.code<Integer.MAX_VALUE,"Fixture code out of v10 range");
            for(int codeCase=0;codeCase<9;codeCase++){
                final int scenario=codeCase;
                int codeWindow=launchFixture(test,automation,ACTIVITY,false,scenario==6);
                org.json.JSONObject condition=new org.json.JSONObject().put("minimum",fixtureVersion.code).put("maximum",fixtureVersion.code);
                org.json.JSONObject group=new org.json.JSONObject().put("versionCode",condition);
                org.json.JSONObject definition=new org.json.JSONObject().put("matches","[id='"+PKG+":id/skip']");
                if(scenario==0){condition.put("minimum",fixtureVersion.code+1);definition.put("versionCode",new org.json.JSONObject());}
                if(scenario==1)condition.put("include",new org.json.JSONArray());
                if(scenario==2)condition.put("exclude",fixtureVersion.code);
                if(scenario==8)group.put("versionNames",fixtureVersion.name);
                Rule codeRule=referenceSpec(definition,group);final int before=attempts.get();
                check(codeRule.gkd.versionCode!=null,"Modern version-code fixture lost v10 condition");
                on(handler,()->{
                    metadata.set(scenario==3?AppVersion.UNKNOWN:scenario==7?new AppVersion((long)Integer.MAX_VALUE+1,fixtureVersion.name)
                            :scenario==4?new AppVersion(fixtureVersion.code,null):fixtureVersion);
                    changeMetadata.set(scenario==5);metadataReads.set(0);
                    config.rules.clear();config.rules.add(codeRule);config.localRevision++;
                    engine.reset();stats.clear();beginTrace(orderedTrace,authorizationChecks,traceEpoch);
                    engine.event(WindowGate.STATE,PKG,ACTIVITY,codeWindow,0);
                });
                SystemClock.sleep(2400);on(handler,()->{});boolean hit=scenario==0 || scenario==4 || scenario==8;
                check(attempts.get()==before+(hit?1:0),"Modern code/unknown/update/input gate failed in "+scenario+": "+stats.json()+"; fixturePassLedger="+trace(orderedTrace));
                check(stats.json().getInt("samples")== (hit?1:3),"Modern code changed first-hit/three-pass cap in "+scenario+": "+stats.json()+"; fixturePassLedger="+trace(orderedTrace));
                assertClicks(automation,hit?1:0);assertNoMainBuffer(stats,"modern code "+scenario);
                int reads=metadataReads.get();
                if(hit || scenario==5)check(reads>=2,"Modern code was not re-read before action authorization");
                if(scenario==1 || scenario==2 || scenario==3 || scenario==7)check(reads==1,"Ineligible modern code repeatedly queried metadata");
                on(handler,()->{for(int i=0;i<100;i++)engine.event(WindowGate.STATE,PKG,ACTIVITY,codeWindow,0);});
                SystemClock.sleep(500);on(handler,()->{});
                check(metadataReads.get()==reads && attempts.get()==before+(hit?1:0),"Modern code duplicate event re-read metadata or rearmed action");
            }
        }finally{
            on(handler,engine::reset);thread.quitSafely();thread.join(3000);
        }
    }
    private static void beginTrace(java.util.ArrayDeque<String> ledger,AtomicInteger checks,AtomicLong epoch){
        synchronized(ledger){ledger.clear();}checks.set(0);epoch.set(SystemClock.elapsedRealtime());
    }
    private static String trace(java.util.ArrayDeque<String> ledger){synchronized(ledger){return ledger.toString();}}
    private static Rule referenceRule(String expectedCounter) throws Exception {
        return referenceExpression("@Button[text='跳过广告' && parent.getChild(0).text='"+expectedCounter+"'] <n FrameLayout[childCount=2]");
    }
    private static Rule referenceExpression(String expression) throws Exception {return referenceSpec(expression);}
    private static Rule referenceSpec(Object definition) throws Exception {return referenceSpec(definition,new org.json.JSONObject());}
    private static Rule referenceSpec(Object definition,org.json.JSONObject group) throws Exception {
        String source=new org.json.JSONObject().put("apps",new org.json.JSONArray().put(new org.json.JSONObject().put("id",PKG)
                .put("groups",new org.json.JSONArray().put(group.put("key",1).put("rules",new org.json.JSONArray().put(definition)))))).toString();
        RuleImport.Report report=RuleImport.parseForApps(source,java.util.Collections.emptyList(),null,io.github.adkiller.selector.SnapshotSelectors::validate);
        check(report.rules.size()==1,"Reference import rejected fixture relation: "+report.summary());
        Rule r=report.rules.get(0);check(r.gkd.reference,"Fixture relation silently downgraded");
        return new Rule(r.id,r.packageName,r.label,r.viewId,true,r.textOnly,r.gkd);
    }
    private static java.util.List<Rule> sharedRules(boolean ownMaximum)throws Exception{
        org.json.JSONObject donor=new org.json.JSONObject().put("key",0).put("matches","[text='never-present']").put("actionMaximum",0).put("actionCd",5000);
        org.json.JSONObject borrower=new org.json.JSONObject().put("key",1).put("matches","[text='跳过广告']").put("actionMaximumKey",0).put("actionCdKey",0);
        if(ownMaximum)borrower.put("actionMaximum",1).put("actionCd",0);
        String source=new org.json.JSONObject().put("apps",new org.json.JSONArray().put(new org.json.JSONObject().put("id",PKG)
                .put("groups",new org.json.JSONArray().put(new org.json.JSONObject().put("key",1)
                    .put("rules",new org.json.JSONArray().put(donor).put(borrower)))))).toString();
        RuleImport.Report report=RuleImport.parseForApps(source,java.util.Collections.emptyList(),null,io.github.adkiller.selector.SnapshotSelectors::validate);
        check(report.rules.size()==2,"Shared fixture rejected: "+report.summary());java.util.List<Rule> enabled=new java.util.ArrayList<>();
        for(Rule r:report.rules){check(r.gkd.sharing!=null && !r.enabled,"Shared import lost graph or enabled itself");
            enabled.add(new Rule(r.id,r.packageName,r.label,r.viewId,true,r.textOnly,r.gkd));}
        return enabled;
    }
    private static java.util.List<Rule> sourceSharedRules()throws Exception{
        org.json.JSONArray definitions=new org.json.JSONArray();
        for(int key=0;key<3;key++){
            org.json.JSONObject rule=new org.json.JSONObject().put("key",key).put("matches","[id='"+PKG+":id/skip']")
                    .put("order",key-3).put("actionMaximum",key==2?1:0);
            if(key<2)rule.put("actionMaximumKey",key+1);definitions.put(rule);
        }
        String source=new org.json.JSONObject().put("apps",new org.json.JSONArray().put(new org.json.JSONObject().put("id",PKG)
                .put("groups",new org.json.JSONArray().put(new org.json.JSONObject().put("matchRoot",true).put("rules",definitions))))).toString();
        RuleImport.Report report=RuleImport.parseForApps(source,java.util.Collections.emptyList(),null,io.github.adkiller.selector.SnapshotSelectors::validate);
        check(report.rules.size()==3,"Source-sharing fixture rejected: "+report.summary());java.util.List<Rule> result=new java.util.ArrayList<>();
        for(Rule r:report.rules){check(!r.enabled && r.gkd.sharing.sourceOrdered,"New sharing lost schema/default disabled state");
            result.add(new Rule(r.id,r.packageName,r.label,r.viewId,true,r.textOnly,r.gkd));}
        return result;
    }
    private static java.util.List<Rule> orderRules(int scenario)throws Exception{
        org.json.JSONObject a=new org.json.JSONObject().put("matches","[id='"+PKG+":id/skip']");
        org.json.JSONObject b=new org.json.JSONObject().put("matches","[id='"+PKG+":id/skip_second']");
        if(scenario==0){a.put("order",10);b.put("order",-10);}
        if(scenario==1)b.put("order",-1); // A deliberately remains the old SDK single-node format.
        if(scenario==2)b.put("order",1);
        if(scenario==3){a.put("order",0);b.put("order",0);}
        if(scenario==4){a.put("order",-10).put("actionMaximum",0);b.put("order",1);}
        if(scenario==5)b.put("order",-10);
        org.json.JSONArray definitions=new org.json.JSONArray();if(scenario==3)definitions.put(b).put(a);else definitions.put(a).put(b);
        String source=new org.json.JSONObject().put("apps",new org.json.JSONArray().put(new org.json.JSONObject().put("id",PKG)
                .put("groups",new org.json.JSONArray().put(new org.json.JSONObject().put("rules",definitions))))).toString();
        RuleImport.Report report=RuleImport.parseForApps(source,java.util.Collections.emptyList(),null,io.github.adkiller.selector.SnapshotSelectors::validate);
        check(report.rules.size()==2,"Ordered import lost fixture rules: "+report.summary());
        java.util.List<Rule> result=new java.util.ArrayList<>();
        for(Rule rule:report.rules){check(!rule.enabled,"Ordered import enabled itself");result.add(new Rule(rule.id,PKG,rule.label,"",true,true,rule.gkd));}
        if(scenario==1 || scenario==2)check(!result.get(0).gkd.reference,"Legacy fixture was silently migrated");
        if(scenario==5)result.add(new Rule("ordered-local",PKG,"跳过广告",PKG+":id/skip",true,true));
        return result;
    }
    // Counts exclude the separate complete reference trees and pre-action safety reads by design.
    private static void assertNoMainBuffer(PerformanceWindow stats,String scenario)throws Exception{
        org.json.JSONObject result=stats.json();
        check(result.getLong("nodesObserved")==0 && result.getLong("queries")==0,
                "Unused permissive main buffer/query in "+scenario+": "+result);
    }
    private static void assertSecondClicks(UiAutomation automation,int count){
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();check(root!=null,"Ordered fixture root missing");
        try{
            java.util.List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByViewId(PKG+":id/click_second_count");
            try{check(nodes.size()==1 && ("fixture-second-count:"+count).contentEquals(nodes.get(0).getText()),"Wrong ordered target clicked");}
            finally{for(AccessibilityNodeInfo node:nodes)node.recycle();}
        }finally{root.recycle();}
    }
    private static int launchFixture(Instrumentation test,UiAutomation automation,String activity)throws Exception{
        return launchFixture(test,automation,activity,false,false);
    }
    private static int launchFixture(Instrumentation test,UiAutomation automation,String activity,boolean ordered,boolean editable)throws Exception{
        // These cases isolate Activity clocks, not cold transition visibility. On API26 package/window
        // equality can precede the new tree (one observed node), so wait for idle and a visible target.
        test.getTargetContext().startActivity(new Intent(test.getTargetContext(),io.github.adkiller.ui.MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_NO_ANIMATION));
        waitWindow(automation,test.getTargetContext().getPackageName());
        test.getTargetContext().startActivity(new Intent().setComponent(new ComponentName(PKG,activity))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK|Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra("ordered",ordered).putExtra("editable",editable));
        waitWindow(automation,PKG);automation.waitForIdle(500,5000);
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();check(root!=null,"Settled fixture root missing");
        try{
            check(root.refresh() && PKG.contentEquals(root.getPackageName()),"Settled fixture root changed");
            List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByViewId(PKG+":id/skip");
            try{check(nodes.size()==1 && nodes.get(0).refresh() && nodes.get(0).isVisibleToUser(),"Fixture target not yet visible");}
            finally{for(AccessibilityNodeInfo node:nodes)node.recycle();}
            return root.getWindowId();
        }finally{root.recycle();}
    }
    private static int waitWindow(UiAutomation automation,String pkg){
        for(int tries=0;tries<80;tries++){
            AccessibilityNodeInfo root=automation.getRootInActiveWindow();
            try{if(root!=null && pkg.contentEquals(root.getPackageName()))return root.getWindowId();}
            finally{if(root!=null)root.recycle();}
            SystemClock.sleep(100);
        }
        throw new AssertionError("Expected active test window: "+pkg);
    }
    private static String fixtureState(UiAutomation automation){
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();if(root==null)return "no-root";
        try{
            android.graphics.Rect window=new android.graphics.Rect();root.getBoundsInScreen(window);
            List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByViewId(PKG+":id/skip");
            String state="window="+root.getWindowId()+" "+window+"; skipNodes="+nodes.size();
            try{for(AccessibilityNodeInfo node:nodes){android.graphics.Rect r=new android.graphics.Rect();node.getBoundsInScreen(r);
                state+=" bounds="+r+" visible="+node.isVisibleToUser()+" enabled="+node.isEnabled()+" clickable="+node.isClickable()
                    +" action="+node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
                    +" textMatches="+"跳过广告".contentEquals(node.getText()==null?"":node.getText());}}
            finally{for(AccessibilityNodeInfo node:nodes)node.recycle();}
            return state;
        }finally{root.recycle();}
    }
    private static void assertClicks(UiAutomation automation,int count){
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();check(root!=null,"Fixture root missing");
        try{
            List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByViewId(PKG+":id/click_count");
            try{check(nodes.size()==1 && ("fixture-click-count:"+count).contentEquals(nodes.get(0).getText()),"Unexpected fixture click count");}
            finally{for(AccessibilityNodeInfo node:nodes)node.recycle();}
        }finally{root.recycle();}
    }
    private static void on(Handler handler,Runnable work) throws Exception {
        CountDownLatch done=new CountDownLatch(1);Throwable[] failure={null};
        handler.post(()->{try{work.run();}catch(Throwable error){failure[0]=error;}finally{done.countDown();}});
        check(done.await(10,TimeUnit.SECONDS),"Engine thread timed out");
        if(failure[0]!=null)throw new AssertionError(failure[0]);
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
