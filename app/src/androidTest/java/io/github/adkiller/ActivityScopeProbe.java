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
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;

/** Independent real-node action/refusal scenes; event names are injected, not top-task lookup proof. */
final class ActivityScopeProbe {
    private static final String PKG="io.github.adkiller.fixture",ACT=PKG+".FixtureActivity";
    static void run(Instrumentation test)throws Exception {
        UiAutomation automation=test.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        Config config=new Config();config.master=true;config.builtin=false;config.enabledApps.add(PKG);
        AtomicInteger attempts=new AtomicInteger();AtomicBoolean authorized=new AtomicBoolean(true);
        PerformanceWindow stats=new PerformanceWindow();
        HandlerThread thread=new HandlerThread("activity-scope-test");thread.start();Handler handler=new Handler(thread.getLooper());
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
            for(int scene=0;scene<10;scene++){
                final int current=scene;
                int window=CascadeProbe.launchFixture(test,automation,ACT,false,scene==9);
                JSONObject group=new JSONObject().put("activityIds",".Never"),definition=new JSONObject().put("matches","[text='跳过广告']");
                // 0: child replaces group, literal prefix matches actual Activity suffix.
                // 1: inherited exclude wins; 2: [] clears include; 3: [] clears exclude only.
                // 4: unknown STATE revokes before dedup; 5: same-window WINDOWS retains known name.
                // 6: WINDOWS alone has no Activity; 7: wrong prefix; 8: final authorization; 9: editable tree.
                if(scene==2)definition.put("activityIds",new JSONArray());
                else definition.put("activityIds",scene==7?".Other":".Fixture");
                if(scene==1 || scene==3)group.put("excludeActivityIds",".Fixture");
                if(scene==3)definition.put("excludeActivityIds",new JSONArray());
                JSONArray sourceRules=new JSONArray().put(definition);
                JSONObject source=new JSONObject().put("apps",new JSONArray().put(new JSONObject().put("id",PKG)
                        .put("groups",new JSONArray().put(group.put("rules",sourceRules)))));
                RuleImport.Report report=RuleImport.parseForApps(source.toString(),Collections.emptyList(),null,SnapshotSelectors::validate);
                check(report.rules.size()==1 && report.rules.get(0).gkd.activityScope!=null,"Fixture Activity scope failed import");
                Rule imported=report.rules.get(0),enabled=new Rule(imported.id,PKG,imported.label,imported.viewId,true,true,imported.gkd);
                int before=attempts.get();boolean hit=scene==0 || scene==2 || scene==3 || scene==5;
                CascadeProbe.on(handler,()->{
                    engine.reset();stats.clear();authorized.set(current!=8);config.rules.clear();config.rules.add(enabled);config.localRevision++;
                    engine.event(current==6?WindowGate.WINDOWS:WindowGate.STATE,PKG,current==6?null:ACT,window,current==6?1:0);
                    if(current==4)engine.event(WindowGate.STATE,PKG,null,window,0);
                    if(current==5)engine.event(WindowGate.WINDOWS,PKG,null,window,1);
                });
                SystemClock.sleep(2400);CascadeProbe.on(handler,()->{});
                check(attempts.get()==before+(hit?1:0),"Activity action/refusal changed in scene "+scene+": "+stats.json());
                CascadeProbe.assertClicks(automation,hit?1:0);
                CascadeProbe.on(handler,()->{for(int i=0;i<100;i++)engine.event(current==6?WindowGate.WINDOWS:WindowGate.STATE,PKG,current==4 || current==6?null:ACT,window,current==6?1:0);});
                SystemClock.sleep(500);CascadeProbe.on(handler,()->{});
                check(attempts.get()==before+(hit?1:0),"Duplicate event rearmed Activity action in scene "+scene);
            }
        }finally{CascadeProbe.on(handler,engine::reset);thread.quitSafely();thread.join(3000);}
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
