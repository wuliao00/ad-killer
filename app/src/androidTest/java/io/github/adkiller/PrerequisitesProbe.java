package io.github.adkiller;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.adkiller.core.*;
import io.github.adkiller.data.Config;
import io.github.adkiller.selector.SnapshotSelectors;
import io.github.adkiller.service.NodeEngine;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;

/** Real nodes, no synthetic trigger injection; multi-click chains deliberately remain forbidden. */
final class PrerequisitesProbe {
    private static final String PKG="io.github.adkiller.fixture",ACT=PKG+".FixtureActivity";
    static void run(Instrumentation test)throws Exception {
        UiAutomation automation=test.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        Config config=new Config();config.master=true;config.builtin=false;config.enabledApps.add(PKG);
        AtomicInteger attempts=new AtomicInteger();AtomicBoolean authorized=new AtomicBoolean(true);
        PerformanceWindow stats=new PerformanceWindow();
        HandlerThread thread=new HandlerThread("prerequisites-test");thread.start();Handler handler=new Handler(thread.getLooper());
        NodeEngine engine=new NodeEngine(handler,new NodeEngine.Environment(){
            public Config config(){return config;}
            public boolean consented(){return true;}
            public boolean locked(){return false;}
            public AccessibilityNodeInfo root(){return automation.getRootInActiveWindow();}
            public long versionCode(String pkg){return 1;}
            public boolean mayClick(String pkg,Config candidate){return authorized.get() && config.master && PKG.equals(pkg);}
            public void onAttempt(String pkg,boolean success){attempts.incrementAndGet();}
            public void windowEvents(){}
            public void performance(long cpu,long wall,int tier,int nodes,int queries,long events,long rejected,boolean memoHit){stats.record(cpu,wall,tier,nodes,queries,events,rejected,memoHit);}
        });
        try{
            for(int scene=0;scene<8;scene++){
                final int current=scene;int window=CascadeProbe.launchFixture(test,automation,ACT,true,scene==7);
                JSONObject root=new JSONObject().put("key",0).put("matches",scene==0 || scene==4?"[text='never-present']":"[id='"+PKG+":id/skip_second']");
                JSONObject child=new JSONObject().put("key",1).put("preKeys",scene==4?new JSONArray():new JSONArray().put(0))
                        .put("matches","[id='"+PKG+":id/skip']").put("order",-10);
                if(scene==5)root.put("preKeys",new JSONArray().put(1));
                JSONObject source=new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id",PKG)
                        .put("groups",new JSONArray().put(new JSONObject().put("rules",new JSONArray().put(root).put(child))))));
                RuleImport.Report report=RuleImport.parseForApps(source.toString(),Collections.emptyList(),null,SnapshotSelectors::validate);
                check(report.rules.size()==2,"Prerequisite fixture import rejected: "+report.summary());
                List<Rule> enabled=new ArrayList<>();
                for(int i=0;i<2;i++){Rule r=report.rules.get(i);check(!r.enabled && r.gkd.prerequisites!=null,"Prerequisite graph lost or auto-enabled");
                    if(scene!=3 || i!=0)enabled.add(new Rule(r.id,PKG,r.label,r.viewId,scene!=2 || i!=0,true,r.gkd));}
                boolean hit=scene==1 || scene==4;int before=attempts.get();
                CascadeProbe.on(handler,()->{
                    engine.reset();stats.clear();authorized.set(current!=6);config.rules.clear();config.rules.addAll(enabled);config.localRevision++;
                    engine.event(WindowGate.STATE,PKG,ACT,window,0);
                });
                SystemClock.sleep(2400);CascadeProbe.on(handler,()->{});
                check(attempts.get()==before+(hit?1:0),"Prerequisite action/refusal changed in scene "+scene+": "+stats.json());
                CascadeProbe.assertClicks(automation,scene==4?1:0);CascadeProbe.assertSecondClicks(automation,scene==1?1:0);
                // Child has higher order priority, but a selector hit is NOT a prerequisite trigger;
                // after root acceptance the independent once-per-session gate still forbids a chain.
                CascadeProbe.on(handler,()->{for(int i=0;i<100;i++)engine.event(WindowGate.STATE,PKG,ACT,window,0);});
                SystemClock.sleep(500);CascadeProbe.on(handler,()->{});
                check(attempts.get()==before+(hit?1:0),"Prerequisite rearmed one-attempt gate in scene "+scene);
                CascadeProbe.assertClicks(automation,scene==4?1:0);CascadeProbe.assertSecondClicks(automation,scene==1?1:0);
            }
        }finally{CascadeProbe.on(handler,engine::reset);thread.quitSafely();thread.join(3000);}
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
