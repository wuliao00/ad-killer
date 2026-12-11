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

/** Actual NodeEngine actions/refusals on synthetic Android controls; NOT real-ad/OEM/Shizuku proof. */
final class AdDismissProbe {
    private static final String PKG="io.github.adkiller.fixture",ACT=PKG+".DismissFixtureActivity";
    static void run(Instrumentation test)throws Exception {
        UiAutomation automation=test.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        android.accessibilityservice.AccessibilityServiceInfo info=automation.getServiceInfo();int flags=info.flags;
        info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
        automation.setServiceInfo(info);
        HandlerThread thread=new HandlerThread("ad-dismiss-test");thread.start();Handler handler=new Handler(thread.getLooper());
        try {
            for(int scenario=0;scenario<18;scenario++) {
                final int scene=scenario;
                test.getTargetContext().startActivity(new Intent(test.getTargetContext(),io.github.adkiller.ui.MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_NO_ANIMATION));
                waitWindow(automation,test.getTargetContext().getPackageName());
                test.getTargetContext().startActivity(new Intent().setComponent(new ComponentName(PKG,ACT))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK|Intent.FLAG_ACTIVITY_NO_ANIMATION)
                        .putExtra("dismissCase",scene));
                int window=waitWindow(automation,PKG);
                SystemClock.sleep(150);automation.waitForIdle(300,5000);assertCount(automation,0);
                Config config=new Config();config.master=true;config.builtin=scene!=6 && scene!=9 && scene!=12;config.enabledApps.add(PKG);
                if(scene==7)config.whitelist.add(PKG);
                if(scene==9 || scene==17)config.rules.add(new Rule("custom-close",PKG,"关闭广告",PKG+":id/skip",true));
                AtomicInteger attempts=new AtomicInteger(),confirmed=new AtomicInteger(),reads=new AtomicInteger();
                NodeEngine engine=new NodeEngine(handler,new NodeEngine.Environment(){
                    public Config config(){if(scene==12 && reads.incrementAndGet()>=3)config.builtin=false;return config;}
                    public boolean consented(){return scene!=16;}
                    public boolean locked(){return scene==11;}
                    public AccessibilityNodeInfo root(){return automation.getRootInActiveWindow();}
                    public boolean mayClick(String pkg,Config candidate){return scene!=8 && config.master && PKG.equals(pkg);}
                    public void windowEvents(){}
                    public void onAttempt(String pkg,boolean success){attempts.incrementAndGet();if(success)confirmed.incrementAndGet();}
                });
                try {
                    on(handler,()->engine.event(WindowGate.STATE,PKG,ACT,window,0));
                    SystemClock.sleep(2400);on(handler,()->{});
                    boolean hit=scene==0 || scene==1 || scene==2 || scene==15;
                    assertCount(automation,hit?1:0);
                    check(attempts.get()==(hit?1:0) && confirmed.get()==(hit?1:0),"Dismiss outcome mismatch scene="+scene);
                    on(handler,()->{for(int i=0;i<100;i++)engine.event(WindowGate.STATE,PKG,ACT,window,0);});
                    SystemClock.sleep(100);on(handler,()->{});
                    assertCount(automation,hit?1:0);
                    check(attempts.get()==(hit?1:0),"Duplicate events rearmed dismissal scene="+scene);
                } finally {on(handler,engine::reset);}
            }
        } finally {
            thread.quitSafely();thread.join(3000);
            info=automation.getServiceInfo();info.flags=flags;automation.setServiceInfo(info);
        }
    }
    private static int waitWindow(UiAutomation automation,String pkg) {
        for(int i=0;i<80;i++) {
            AccessibilityNodeInfo root=automation.getRootInActiveWindow();
            try {if(root!=null && root.refresh() && pkg.contentEquals(root.getPackageName()))return root.getWindowId();}
            finally {if(root!=null)root.recycle();}
            SystemClock.sleep(100);
        }
        throw new AssertionError("Dismiss fixture foreground missing: "+pkg);
    }
    private static void assertCount(UiAutomation automation,int expected) {
        AccessibilityNodeInfo root=automation.getRootInActiveWindow();check(root!=null,"Dismiss root missing");
        try {
            List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByViewId(PKG+":id/click_count");
            try {check(nodes.size()==1 && ("fixture-click-count:"+expected).contentEquals(nodes.get(0).getText()),"Dismiss fixture counter mismatch expected="+expected);}
            finally {for(AccessibilityNodeInfo node:nodes)node.recycle();}
        } finally {root.recycle();}
    }
    private static void on(Handler handler,Runnable task)throws Exception {
        CountDownLatch done=new CountDownLatch(1);Throwable[] failure={null};
        handler.post(()->{try{task.run();}catch(Throwable error){failure[0]=error;}finally{done.countDown();}});
        check(done.await(10,TimeUnit.SECONDS),"Dismiss handler timed out");
        if(failure[0]!=null)throw new AssertionError(failure[0]);
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
