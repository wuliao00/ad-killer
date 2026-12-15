package io.github.adkiller;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;
import io.github.adkiller.learning.LearningBuffer;
import io.github.adkiller.service.AdAccessibilityService;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Emulator-only real service/API handshake. Shell is test setup only; never shipped in main APK. */
public class LearningCaptureInstrumentation extends Instrumentation {
    private UiAutomation automation;
    @Override public void onStart(){
        Bundle output=new Bundle();int code=Activity.RESULT_CANCELED;boolean configured=false;
        try {
            automation=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            check("1".equals(shell("getprop ro.kernel.qemu").trim()),"Refusing to alter accessibility settings on a non-emulator device");
            Store store=new Store(getTargetContext());Config c=new Config();c.enabledApps.add("io.github.adkiller.fixture");store.save(c);store.consent();
            configured=true;
            shell("settings put secure enabled_accessibility_services io.github.adkiller/io.github.adkiller.service.AdAccessibilityService");
            shell("settings put secure accessibility_enabled 1");
            waitUntil(()->!AdAccessibilityService.learningStatus().contains("未运行"),10000,"Accessibility service did not connect");
            if(android.os.Build.VERSION.SDK_INT>=34){
                runCapture(false,false,true);
                runCapture(true,false,false);
                runCapture(false,true,false);
            }else{
                String[] reason={null};runOnMainSync(()->reason[0]=AdAccessibilityService.armLearningCapture());
                check(reason[0]!=null && reason[0].contains("Android 14+"),"Legacy system did not reject window capture");
                check(!LearningBuffer.available(),"Legacy system silently fell back to screenshot capture");
            }
            check(!store.load().master && store.load().rules.isEmpty(),"Screenshot handshake clicked, enabled or saved a rule");
            OcrProbe.run(this);
            output.putString("stream",android.os.Build.VERSION.SDK_INT>=34
                    ?"PASS: real window screenshot service/API handshake, editable and secure-window rejection; no image exported\n"
                    :"PASS: legacy ordinary service connects; window screenshot learning refused without fallback\n");
            code=Activity.RESULT_OK;
        }catch(Throwable failure){
            output.putString("stream","FAIL: "+failure+"; status="+AdAccessibilityService.learningStatus()+"\n");
        }finally {
            if(configured){
                runOnMainSync(AdAccessibilityService::clearLearningCapture);
                try{shell("settings put secure accessibility_enabled 0");shell("settings delete secure enabled_accessibility_services");}
                catch(Exception ignored){code=Activity.RESULT_CANCELED;output.putString("stream","FAIL: could not restore emulator accessibility settings\n");}
                new Store(getTargetContext()).save(new Config());
            }
        }
        finish(code,output);
    }
    private void runCapture(boolean editable,boolean secure,boolean expectImage) throws Exception {
        // Build the exact test window before arming. A cold task transition can legitimately
        // change candidate geometry across capture, which the production guard must reject.
        android.view.accessibility.AccessibilityNodeInfo oldRoot=automation.getRootInActiveWindow();
        final int oldWindow;
        try{oldWindow=oldRoot==null?-1:oldRoot.getWindowId();}finally{if(oldRoot!=null)oldRoot.recycle();}
        Intent fixture=new Intent().setComponent(new ComponentName("io.github.adkiller.fixture","io.github.adkiller.fixture.FixtureActivity"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra("editable",editable).putExtra("secure",secure);
        getTargetContext().startActivity(fixture);
        waitUntil(()->{
            android.view.accessibility.AccessibilityNodeInfo root=automation.getRootInActiveWindow();
            try{return root!=null && root.getWindowId()!=oldWindow && "io.github.adkiller.fixture".contentEquals(root.getPackageName());}
            finally{if(root!=null)root.recycle();}
        },10000,"Fixture did not become active before arming");
        SystemClock.sleep(1000);
        getTargetContext().startActivity(new Intent(getTargetContext(),io.github.adkiller.ui.MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        waitForIdleSync();
        waitUntil(()->{
            android.view.accessibility.AccessibilityNodeInfo root=automation.getRootInActiveWindow();
            try{return root!=null && getTargetContext().getPackageName().contentEquals(root.getPackageName());}
            finally{if(root!=null)root.recycle();}
        },10000,"App did not become active before arming");
        String[] armed={null};runOnMainSync(()->armed[0]=AdAccessibilityService.armLearningCapture());
        check(armed[0]!=null && armed[0].contains("15 秒"),"Learning did not arm: "+armed[0]);
        // arm() enqueues engine reconfiguration. Wait for the system's actual dynamic event
        // subscription, not a fixed sleep, or a fast task switch can precede STATE delivery.
        waitUntil(()->{
            android.view.accessibility.AccessibilityManager manager=getTargetContext().getSystemService(android.view.accessibility.AccessibilityManager.class);
            for(android.accessibilityservice.AccessibilityServiceInfo info:manager.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)){
                if(info.getResolveInfo()!=null && getTargetContext().getPackageName().equals(info.getResolveInfo().serviceInfo.packageName)
                        && (info.eventTypes & (android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        |android.view.accessibility.AccessibilityEvent.TYPE_WINDOWS_CHANGED))==(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        |android.view.accessibility.AccessibilityEvent.TYPE_WINDOWS_CHANGED))return true;
            }
            return false;
        },5000,"Learning window-event subscription did not become ready");
        // Bring back the existing, already laid-out fixture task; do not replace it after arming.
        getTargetContext().startActivity(new Intent().setComponent(new ComponentName("io.github.adkiller.fixture","io.github.adkiller.fixture.FixtureActivity"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        waitUntil(()->{
            android.view.accessibility.AccessibilityNodeInfo root=automation.getRootInActiveWindow();
            try{return root!=null && "io.github.adkiller.fixture".contentEquals(root.getPackageName());}
            finally{if(root!=null)root.recycle();}
        },5000,"Prepared fixture task did not return to foreground after arming");
        waitUntil(()->LearningBuffer.available() || !AdAccessibilityService.learningStatus().contains("15 秒"),10000,"Screenshot callback timed out");
        check(LearningBuffer.available()==expectImage,"Unexpected capture result: "+AdAccessibilityService.learningStatus());
        if(expectImage){
            LearningBuffer.Result[] captured={null};runOnMainSync(()->captured[0]=LearningBuffer.take());
            check(captured[0]!=null && captured[0].frame.packageName.equals("io.github.adkiller.fixture") && captured[0].frame.targets.size()==1,
                    "Window screenshot did not preserve the exact safe skip target");
            check(captured[0].bitmap.getWidth()==captured[0].frame.width && captured[0].bitmap.getHeight()==captured[0].frame.height,"Image/node coordinate mismatch");
            // A callback/latch (or FutureTask completion) can precede the executor worker's
            // return to SynchronousQueue.poll. Explicitly serialize this fixture's independent
            // operations; busy rejection is intentional, not permission to retry a kernel.
            java.util.concurrent.atomic.AtomicReference<Thread> visualWorker=new java.util.concurrent.atomic.AtomicReference<>();
            java.util.function.BooleanSupplier activeWorker=()->{visualWorker.set(Thread.currentThread());return true;};
            java.util.concurrent.CountDownLatch visualDone=new java.util.concurrent.CountDownLatch(1);
            final io.github.adkiller.core.RoiTemplate.Result[] visual={null};
            java.util.concurrent.Future<?> visualTask=io.github.adkiller.learning.LearningVisual.analyze(captured[0].bitmap,captured[0].frame,
                    captured[0].frame.targets.get(0),activeWorker,report->{visual[0]=report;visualDone.countDown();});
            check(visualTask!=null && visualDone.await(5,java.util.concurrent.TimeUnit.SECONDS),"Actual captured ROI analysis did not finish");
            check(visual[0]!=null && visual[0].status==io.github.adkiller.core.RoiTemplate.Status.COMPLETE && visual[0].scores.size()==1,
                    "Actual captured image failed bounded ROI processing");
            awaitVisualWorkerReturn(visualTask,visualWorker);
            // No late completion is allowed to consume a revoked/expired private frame.
            java.util.concurrent.atomic.AtomicInteger stale=new java.util.concurrent.atomic.AtomicInteger();
            java.util.concurrent.Future<?> canceled=io.github.adkiller.learning.LearningVisual.analyze(captured[0].bitmap,captured[0].frame,
                    captured[0].frame.targets.get(0),()->{activeWorker.getAsBoolean();return false;},report->stale.incrementAndGet());
            check(canceled!=null,"Canceled analysis was unexpectedly queued");awaitVisualWorkerReturn(canceled,visualWorker);
            check(stale.get()==0,"Revoked visual request published a result");
            java.util.concurrent.CountDownLatch extracted=new java.util.concurrent.CountDownLatch(1);
            final io.github.adkiller.core.RoiTemplate.Extraction[] reference={null};
            java.util.concurrent.Future<?> extraction=io.github.adkiller.learning.LearningVisual.remember(captured[0].bitmap,captured[0].frame,
                    captured[0].frame.targets.get(0),activeWorker,result->{reference[0]=result;extracted.countDown();});
            check(extraction!=null && extracted.await(5,java.util.concurrent.TimeUnit.SECONDS),"Actual reference extraction did not finish");
            check(reference[0]!=null && reference[0].template!=null && reference[0].failure==io.github.adkiller.core.RoiTemplate.Failure.NONE,
                    "Actual screenshot did not produce a complete reference descriptor");
            awaitVisualWorkerReturn(extraction,visualWorker);
            io.github.adkiller.learning.LearningPerformance.clear();
            java.util.concurrent.CountDownLatch componentsDone=new java.util.concurrent.CountDownLatch(1);
            final io.github.adkiller.learning.LearningVisual.ComponentInspection[] components={null};
            java.util.concurrent.Future<?> componentTask=io.github.adkiller.learning.LearningVisual.components(captured[0].bitmap,captured[0].frame,
                    captured[0].frame.targets.get(0),activeWorker,report->{components[0]=report;componentsDone.countDown();});
            boolean componentAdmitted=componentTask!=null;
            boolean componentCallback=componentAdmitted && componentsDone.await(5,java.util.concurrent.TimeUnit.SECONDS);
            check(componentAdmitted && componentCallback,"Actual captured components did not finish; admitted="+componentAdmitted
                    +" workerDone="+(componentTask!=null && componentTask.isDone())
                    +" workerCancelled="+(componentTask!=null && componentTask.isCancelled()));
            String componentTiming=components[0]==null?"timing=UNAVAILABLE":components[0].timing.diagnostic();
            String componentPhase=components[0]==null || components[0].result==null?"UNAVAILABLE":components[0].result.stage.name();
            String componentOutcome=components[0]==null || components[0].result==null?"UNAVAILABLE":components[0].result.failure.name();
            String componentCheckpoint=components[0]==null || components[0].result==null || components[0].result.checkpoint==null
                    ?"checkpoint=UNAVAILABLE":components[0].result.checkpoint.diagnostic();
            String componentRuntime=components[0]==null?"runtime=UNAVAILABLE":components[0].runtimeDelta.diagnostic();
            String pixelReads=components[0]==null?"sourceReads=UNAVAILABLE":"sourceReads="+components[0].sourceReads+" bufferedPixels="+components[0].bufferedPixels;
            Bundle metrics=new Bundle();metrics.putString("stream","INFO: captured component worker "+componentTiming+" phase="+componentPhase
                    +" outcome="+componentOutcome+" "+componentCheckpoint+" "+pixelReads+" "+componentRuntime+"\n");sendStatus(0,metrics);
            check(components[0]!=null && components[0].result!=null && components[0].result.complete(),
                    "Actual screenshot did not produce a complete structural report: "+componentOutcome+" phase="+componentPhase+" "+componentTiming+" "+componentCheckpoint+" "+pixelReads+" "+componentRuntime);
            check(components[0].timing.wallNanos>=0 && components[0].timing.cpuNanos>=0,"Actual component worker clocks unavailable");
            check(components[0].result.checkpoint!=null
                    && components[0].result.checkpoint.basis==io.github.adkiller.core.RoiTemplate.Checkpoint.Basis.LAST_ACCEPTED
                    && components[0].result.checkpoint.observedElapsedNanos>=0
                    && components[0].result.checkpoint.gapSinceAcceptedNanos==-1,"Actual budget checkpoint unavailable: "+componentCheckpoint);
            check(io.github.adkiller.learning.LearningPerformance.components().all.samples==1
                    && io.github.adkiller.learning.LearningPerformance.components().complete.samples==1,"Actual complete worker did not enter manual metrics");
            awaitVisualWorkerReturn(componentTask,visualWorker);
            java.util.concurrent.Future<?> revokedComponents=io.github.adkiller.learning.LearningVisual.components(captured[0].bitmap,captured[0].frame,
                    captured[0].frame.targets.get(0),()->{activeWorker.getAsBoolean();return false;},report->stale.incrementAndGet());
            check(revokedComponents!=null,"Revoked component inspection was unexpectedly queued");awaitVisualWorkerReturn(revokedComponents,visualWorker);
            check(stale.get()==0,"Revoked components published a result");
            check(io.github.adkiller.learning.LearningPerformance.components().all.samples==1,"Revoked-before-start work entered manual worker metrics");
            java.util.concurrent.atomic.AtomicInteger checks=new java.util.concurrent.atomic.AtomicInteger();
            java.util.concurrent.Future<?> revokedAfterStart=io.github.adkiller.learning.LearningVisual.components(captured[0].bitmap,captured[0].frame,
                    captured[0].frame.targets.get(0),()->activeWorker.getAsBoolean() && checks.incrementAndGet()==1,report->stale.incrementAndGet());
            check(revokedAfterStart!=null,"Revoked-after-start component task was unexpectedly queued");awaitVisualWorkerReturn(revokedAfterStart,visualWorker);
            io.github.adkiller.core.ComponentPerformanceWindow.Snapshot manual=io.github.adkiller.learning.LearningPerformance.components();
            check(stale.get()==0 && manual.all.samples==2 && manual.incomplete.samples==1 && manual.callbackEligible==1,
                    "Revoked-at-end work was dropped from metrics or delivered a stale callback");
            check(io.github.adkiller.learning.LearningVisual.components(null,captured[0].frame,captured[0].frame.targets.get(0),activeWorker,report->stale.incrementAndGet())==null,
                    "Invalid manual component request was accepted");
            check(io.github.adkiller.learning.LearningPerformance.components().all.samples==2,"Invalid unstarted work entered manual metrics");
            io.github.adkiller.learning.LearningPerformance.clear();check(io.github.adkiller.learning.LearningPerformance.components().all.samples==0,"Manual metrics clear failed");
            captured[0].bitmap.recycle();captured[0]=null;
            android.view.accessibility.AccessibilityNodeInfo root=automation.getRootInActiveWindow();
            check(root!=null,"Fixture window disappeared before click-counter assertion");
            try{
                java.util.List<android.view.accessibility.AccessibilityNodeInfo> counters=root.findAccessibilityNodeInfosByViewId("io.github.adkiller.fixture:id/click_count");
                try{check(counters.size()==1 && "fixture-click-count:0".contentEquals(counters.get(0).getText()),"Capture clicked the source fixture");}
                finally{for(android.view.accessibility.AccessibilityNodeInfo n:counters)n.recycle();}
            }finally{root.recycle();}
        }
        runOnMainSync(AdAccessibilityService::clearLearningCapture);
    }
    /** Test synchronization only: no image request/resubmission, deadline change or warmup. */
    private void awaitVisualWorkerReturn(java.util.concurrent.Future<?> task,
            java.util.concurrent.atomic.AtomicReference<Thread> observed) throws Exception {
        check(task!=null,"Visual fixture task was not admitted");
        task.get(5,java.util.concurrent.TimeUnit.SECONDS);
        Thread worker=observed.get();check(worker!=null,"Visual fixture did not observe its own worker");
        waitUntil(()->{
            if(!worker.isAlive())return true; // Existing idle timeout; never force a worker exit.
            Thread.State state=worker.getState();
            if(state!=Thread.State.WAITING && state!=Thread.State.TIMED_WAITING)return false;
            for(StackTraceElement frame:worker.getStackTrace())
                if(frame.getClassName().startsWith("java.util.concurrent.SynchronousQueue"))return true;
            return false;
        },5000,"Completed visual worker did not return to the no-queue handoff");
    }
    private String shell(String command) throws Exception {
        try(InputStream input=new ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command));ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            byte[] buffer=new byte[1024];int n;while((n=input.read(buffer))!=-1){if(bytes.size()+n>16384)throw new IllegalStateException("Unexpected shell output");bytes.write(buffer,0,n);}
            return new String(bytes.toByteArray(),StandardCharsets.UTF_8);
        }
    }
    private interface Condition{boolean ready();}
    private void waitUntil(Condition condition,long timeout,String reason){
        long until=SystemClock.elapsedRealtime()+timeout;
        while(SystemClock.elapsedRealtime()<until){if(condition.ready())return;SystemClock.sleep(100);}
        throw new AssertionError(reason);
    }
    private static void check(boolean condition,String reason){if(!condition)throw new AssertionError(reason);}
}
