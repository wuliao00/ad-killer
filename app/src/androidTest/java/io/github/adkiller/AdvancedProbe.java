package io.github.adkiller;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.adkiller.core.*;
import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import io.github.adkiller.service.NodeEngine;
import java.util.*;
import java.util.concurrent.atomic.*;

/** Actual sequential target disappearance and fresh trees, never synthetic prerequisite triggers. */
final class AdvancedProbe {
    private static final String PKG="io.github.adkiller.fixture",ACT=PKG+".FixtureActivity";
    static void run(Instrumentation test)throws Exception {
        UiAutomation automation=test.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        android.accessibilityservice.AccessibilityServiceInfo info=automation.getServiceInfo();
        info.flags=android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                |android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        automation.setServiceInfo(info);
        Config config=new Config();config.master=true;config.builtin=false;config.enabledApps.add(PKG);
        String source="{apps:[{id:'"+PKG+"',groups:[{rules:[{key:0,matches:\"[vid='skip']\"},{key:1,preKeys:[0],matches:\"[vid='skip_second']\"},{key:2,preKeys:[1],matches:\"[vid='skip_third']\"}]}]}]}";
        List<Rule> rules=new ArrayList<>();for(Rule r:RuleImport.parseForApps(source,Collections.emptyList(),null,SnapshotSelectors::validate).rules)
            rules.add(new Rule(r.id,r.packageName,r.label,r.viewId,true,true,r.gkd));
        check(rules.size()==3,"Advanced fixture import rejected");
        AtomicReference<AppVersion> metadata=new AtomicReference<>(new AppVersion(7,"chain-v7"));
        AtomicInteger attempts=new AtomicInteger(),confirmed=new AtomicInteger(),scenario=new AtomicInteger(),window=new AtomicInteger();
        AtomicBoolean authorized=new AtomicBoolean(true),changed=new AtomicBoolean();
        NodeEngine[] engine=new NodeEngine[1];HandlerThread thread=new HandlerThread("advanced-chain-test");thread.start();Handler handler=new Handler(thread.getLooper());
        engine[0]=new NodeEngine(handler,new NodeEngine.Environment(){
            public Config config(){return config;}
            public boolean consented(){return true;}
            public boolean locked(){return false;}
            public AccessibilityNodeInfo root(){return automation.getRootInActiveWindow();}
            public long versionCode(String pkg){return metadata.get().code;}
            public AppVersion installedVersion(String pkg){return metadata.get();}
            public boolean mayClick(String pkg,Config c){return authorized.get() && config.master && PKG.equals(pkg);}
            public void windowEvents(){}
            public void onAttempt(String pkg,boolean success){
                attempts.incrementAndGet();if(success)confirmed.incrementAndGet();if(!changed.compareAndSet(false,true))return;
                switch(scenario.get()){
                    case 3: authorized.set(false);break;
                    case 4: config.master=false;config.localRevision++;break;
                    case 5: config.whitelist.add(PKG);config.localRevision++;break;
                    case 6: metadata.set(new AppVersion(8,"chain-v8"));break;
                    case 7: engine[0].event(WindowGate.STATE,PKG,null,window.get(),0);break;
                    case 9: config.advancedApps.clear();config.localRevision++;break;
                    case 10: engine[0].reset();engine[0].event(WindowGate.STATE,PKG,ACT,window.get(),0);break;
                    default:break;
                }
            }
        });
        try{
            for(int scene=0;scene<12;scene++){
                final int current=scene;int id=CascadeProbe.launchFixture(test,automation,ACT,false,false,true,scene==2);
                int before=attempts.get(),confirmedBefore=confirmed.get();
                CascadeProbe.on(handler,()->{
                    engine[0].reset();scenario.set(current);window.set(id);authorized.set(true);changed.set(false);metadata.set(new AppVersion(7,"chain-v7"));
                    config.master=true;config.builtin=current==11;config.whitelist.clear();config.advancedApps.clear();if(current!=0)config.advancedApps.add(PKG);
                    config.rules.clear();config.rules.addAll(current==8?rules.subList(1,3):rules);config.localRevision++;
                    engine[0].event(WindowGate.STATE,PKG,ACT,id,0);
                });
                SystemClock.sleep(6000);CascadeProbe.on(handler,()->{});
                int expected=scene==8?0:scene==1?3:1;
                check(attempts.get()==before+expected,"Advanced attempt count in scene "+scene+": "+(attempts.get()-before));
                check(confirmed.get()==confirmedBefore+(scene==2?0:expected),"Advanced confirmation count in scene "+scene);
                CascadeProbe.assertClicks(automation,expected>0?1:0);CascadeProbe.assertSecondClicks(automation,scene==1?1:0);assertThird(automation,scene==1?1:0);
                CascadeProbe.on(handler,()->{for(int i=0;i<100;i++)engine[0].event(WindowGate.STATE,PKG,ACT,id,0);});
                SystemClock.sleep(500);CascadeProbe.on(handler,()->{});
                check(attempts.get()==before+expected,"Advanced duplicate events rearmed a consumed/aborted chain in scene "+scene);
                CascadeProbe.assertClicks(automation,expected>0?1:0);CascadeProbe.assertSecondClicks(automation,scene==1?1:0);assertThird(automation,scene==1?1:0);
            }
        }finally{CascadeProbe.on(handler,engine[0]::reset);thread.quitSafely();thread.join(3000);}
    }
    private static void assertThird(UiAutomation automation,int expected){
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();check(root!=null,"Advanced fixture root missing");
        try{List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByViewId(PKG+":id/click_third_count");
            try{check(nodes.size()==1 && ("fixture-third-count:"+expected).contentEquals(nodes.get(0).getText()),"Wrong third target count");}
            finally{for(AccessibilityNodeInfo node:nodes)node.recycle();}
        }finally{root.recycle();}
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
