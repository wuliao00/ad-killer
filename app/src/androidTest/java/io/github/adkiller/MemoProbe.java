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
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Explicitly injected metadata on real fixture nodes. No persistent config or synthetic success hints. */
final class MemoProbe {
    private static final String PKG="io.github.adkiller.fixture",ACT=PKG+".FixtureActivity";
    static void run(Instrumentation test)throws Exception {
        UiAutomation automation=test.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        Config config=new Config();config.master=true;config.builtin=false;config.enabledApps.add(PKG);
        config.rules.add(new Rule("memo-skip",PKG,"跳过广告",PKG+":id/skip",true,false));
        config.rules.add(new Rule("memo-alt",PKG,"Skip ad",PKG+":id/skip",true,false));
        AtomicReference<AppVersion> metadata=new AtomicReference<>(new AppVersion(7,"memo-v7"));
        AtomicInteger attempts=new AtomicInteger(),confirmed=new AtomicInteger(),reads=new AtomicInteger();
        AtomicBoolean resetOnOutcome=new AtomicBoolean(),changeOnConfirmation=new AtomicBoolean();PerformanceWindow stats=new PerformanceWindow();
        NodeEngine[] engine=new NodeEngine[1];HandlerThread thread=new HandlerThread("memo-test");thread.start();Handler handler=new Handler(thread.getLooper());
        engine[0]=new NodeEngine(handler,new NodeEngine.Environment(){
            public Config config(){return config;}
            public boolean consented(){return true;}
            public boolean locked(){return false;}
            public AccessibilityNodeInfo root(){return automation.getRootInActiveWindow();}
            public long versionCode(String pkg){return metadata.get().code;}
            public AppVersion installedVersion(String pkg){
                int read=reads.incrementAndGet();AppVersion value=metadata.get();
                return changeOnConfirmation.get() && read>1?new AppVersion(value.code,value.name+"-changed"):value;
            }
            public boolean mayClick(String pkg,Config candidate){return PKG.equals(pkg) && config.master;}
            public void windowEvents(){}
            public void onAttempt(String pkg,boolean success){attempts.incrementAndGet();if(success)confirmed.incrementAndGet();if(resetOnOutcome.get())engine[0].reset();}
            public void performance(long cpu,long wall,int tier,int nodes,int queries,long events,long rejected,boolean memoHit){stats.record(cpu,wall,tier,nodes,queries,events,rejected,memoHit);}
        });
        try{
            for(int scenario=0;scenario<13;scenario++){
                final int current=scenario;
                // Real foreground round-trip, NOT reset: retain only organically confirmed hints.
                test.getTargetContext().startActivity(new Intent(test.getTargetContext(),io.github.adkiller.ui.MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_NO_ANIMATION));
                int home=waitWindow(automation,test.getTargetContext().getPackageName());
                on(handler,()->engine[0].event(WindowGate.STATE,test.getTargetContext().getPackageName(),null,home,0));
                test.getTargetContext().startActivity(new Intent().setComponent(new ComponentName(PKG,ACT))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK|Intent.FLAG_ACTIVITY_NO_ANIMATION)
                        .putExtra("memoHideOnClick",true).putExtra("memoAlternateLabel",scenario==2)
                        .putExtra("memoDescription",scenario==4 || scenario==5));
                int window=waitWindow(automation,PKG);automation.waitForIdle(500,5000);assertCounter(automation,0);
                assertLabel(automation,scenario==2?"Skip ad":"跳过广告",scenario==4 || scenario==5);
                boolean hit=scenario!=6;
                long expectedMemo=(scenario==1 || scenario==5)?1:0;
                int before=attempts.get(),confirmedBefore=confirmed.get();
                on(handler,()->{
                    metadata.set(current==9 || current==10?new AppVersion(7,"publish-v9"):current==11 || current==12?new AppVersion(7,"reset-v11"):current==3?new AppVersion(7,"memo-v8"):current==7?new AppVersion(7,null):new AppVersion(7,"memo-v7"));
                    if(current==6){config.rules.clear();config.localRevision++;}
                    if(current==7){config.rules.add(new Rule("memo-skip",PKG,"跳过广告",PKG+":id/skip",true,false));config.localRevision++;}
                    resetOnOutcome.set(current==7 || current==11);changeOnConfirmation.set(current==9);stats.clear();reads.set(0);
                    engine[0].event(WindowGate.STATE,PKG,ACT,window,0);
                });
                SystemClock.sleep(2400);on(handler,()->{});
                check(stats.json().getInt("samples")== (hit?1:3),"Memo altered strict first-hit/three-pass schedule in "+scenario+": "+stats.json());
                check(stats.json().getLong("memoHits")==expectedMemo,"Memo crossed context/source/label/reset or failed exact reuse in "+scenario+": "+stats.json());
                check(attempts.get()==before+(hit?1:0) && confirmed.get()==confirmedBefore+(hit?1:0),"Memo bypassed confirmation/rule gate in "+scenario);
                assertCounter(automation,hit?1:0);
                if(hit && scenario!=7)check(reads.get()==2,"Hint publication did not refresh metadata once after confirmation in "+scenario);
                if(scenario==7)check(reads.get()==1,"Unknown-name context created a pending memo");
                int observed=reads.get();
                // resetOnOutcome deliberately clears the session; only other scenes send duplicates.
                if(scenario!=7 && scenario!=11){
                    on(handler,()->{for(int i=0;i<100;i++)engine[0].event(WindowGate.STATE,PKG,ACT,window,0);});
                    SystemClock.sleep(500);on(handler,()->{});
                    check(attempts.get()==before+(hit?1:0) && reads.get()==observed,"Memo duplicate event rearmed action/metadata in "+scenario);
                }
            }
        }finally{on(handler,engine[0]::reset);thread.quitSafely();thread.join(3000);}
    }
    private static int waitWindow(UiAutomation automation,String pkg){
        for(int i=0;i<80;i++){
            AccessibilityNodeInfo root=automation.getRootInActiveWindow();
            try{if(root!=null && root.refresh() && pkg.contentEquals(root.getPackageName()))return root.getWindowId();}
            finally{if(root!=null)root.recycle();}
            SystemClock.sleep(100);
        }
        throw new AssertionError("Memo fixture foreground missing");
    }
    private static void assertLabel(UiAutomation automation,String expected,boolean description){
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();check(root!=null,"Memo fixture root missing");
        try{
            List<AccessibilityNodeInfo> targets=root.findAccessibilityNodeInfosByViewId(PKG+":id/skip");
            try{
                check(targets.size()==1 && targets.get(0).refresh() && targets.get(0).isVisibleToUser(),"Memo fixture not ready");
                AccessibilityNodeInfo node=targets.get(0);CharSequence text=node.getText(),desc=node.getContentDescription();
                check(expected.contentEquals(description?desc==null?"":desc:text==null?"":text),"Memo fixture literal transformed: text="+text+" desc="+desc);
                if(description)check(text==null || text.toString().trim().isEmpty(),"Memo description fixture still has text");
            }finally{for(AccessibilityNodeInfo node:targets)node.recycle();}
        }finally{root.recycle();}
    }
    private static void assertCounter(UiAutomation automation,int expected){
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();check(root!=null,"Memo fixture root missing");
        try{
            List<AccessibilityNodeInfo> counters=root.findAccessibilityNodeInfosByViewId(PKG+":id/click_count");
            try{check(counters.size()==1 && ("fixture-click-count:"+expected).contentEquals(counters.get(0).getText()),"Memo fixture click count mismatch");}
            finally{for(AccessibilityNodeInfo node:counters)node.recycle();}
        }finally{root.recycle();}
    }
    private static void on(Handler handler,Runnable runnable)throws Exception {
        CountDownLatch done=new CountDownLatch(1);Throwable[] failure={null};
        handler.post(()->{try{runnable.run();}catch(Throwable error){failure[0]=error;}finally{done.countDown();}});
        check(done.await(10,TimeUnit.SECONDS),"Memo engine thread timed out");if(failure[0]!=null)throw new AssertionError(failure[0]);
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
