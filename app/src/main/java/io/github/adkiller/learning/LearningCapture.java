package io.github.adkiller.learning;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.adkiller.core.LearningFrame;
import io.github.adkiller.core.Policy;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Explicit single capture only. Node traversal and bitmap conversion never run on the UI thread. */
public final class LearningCapture implements LearningController {
    private final AccessibilityService service;
    private final Store store;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable changed;
    private volatile boolean armed;
    private final Handler worker;
    private boolean busy;
    private volatile long revision,deadline,generation;
    private volatile String status="尚未采集截图";
    private final Runnable timeout=()->cancel("采集已超时；仍保持暂停");
    public LearningCapture(AccessibilityService service,Handler worker,Runnable changed) {
        this.service=service;this.store=new Store(service);this.worker=worker;this.changed=changed;
    }
    public boolean listening() { return armed && SystemClock.elapsedRealtime()<deadline; }
    public String status() {
        if(LearningBuffer.available())return "定格已就绪 · 60 秒内打开预览";
        return status;
    }
    public synchronized String arm() {
        if(Build.VERSION.SDK_INT<34)return "窗口级截图学习需要 Android 14+；不会降级为整屏采集";
        Config c=store.load();
        if(c.privileged || !store.consented())return "仅支持已同意披露的普通无障碍引擎";
        boolean allowed=false;
        for(String pkg:c.enabledApps)if(Policy.allowedPackage(pkg,service.getPackageName(),c.enabledApps,c.whitelist))allowed=true;
        if(!allowed || locked())return "请先选择非白名单应用，并保持屏幕解锁";
        cancel("准备采集");
        // Pause first, before arming: the engine cannot click while a screenshot is being learned.
        store.setMaster(false);
        revision=store.load().localRevision;
        busy=false;deadline=SystemClock.elapsedRealtime()+LearningFrame.ARM_MS;armed=true;generation++;
        status="已暂停 · 请在 15 秒内切换至已选应用";
        main.postDelayed(timeout,LearningFrame.ARM_MS);
        changed.run();
        return status;
    }
    public void onConfigChanged() {
        if((armed || LearningBuffer.available()) && store.load().localRevision!=revision)cancel("配置已变化，截图学习已清除");
    }
    public void onWindowEvent(int type,String pkg) {
        if((type!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && type!=AccessibilityEvent.TYPE_WINDOWS_CHANGED) || !armed)return;
        main.post(()->{
            Config c=store.load();
            if(!listening() || busy)return;
            // WINDOWS_CHANGED can carry no package (or a system package); its payload never grants access.
            if(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !valid(c,pkg))return;
            busy=true;
            long token=generation;
            // One scheduled attempt, not polling; lets the foreground window settle briefly.
            main.postDelayed(()->{
                if(token==generation && !worker.post(()->observeForeground(token)))fail(token,"采集线程已停止，未采集");
            },500);
        });
    }
    @android.annotation.TargetApi(34)
    private void observeForeground(long token) {
        if(token!=generation || !listening())return;
        // Event-driven metadata read only. Do not trust the event package or capture an unselected window.
        String activePackage=null;
        try{
            service.clearCache();
            AccessibilityNodeInfo root=service.getRootInActiveWindow();
            if(root!=null)try{if(root.getPackageName()!=null)activePackage=root.getPackageName().toString();}
            finally{root.recycle();}
        }catch(RuntimeException unavailable){fail(token,"窗口不可读取，未采集");return;}
        if(!valid(store.load(),activePackage)){
            main.post(()->{if(token==generation)busy=false;});return;
        }
        begin(activePackage,token);
    }
    public synchronized void cancel(String reason) {
        generation++;armed=false;busy=false;main.removeCallbacks(timeout);
        LearningBuffer.clear();status=reason;changed.run();
    }
    public void destroy() { cancel("服务已停止，截图学习已清除");main.removeCallbacksAndMessages(null); }
    private boolean locked() {
        return service.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()
                || !service.getSystemService(android.os.PowerManager.class).isInteractive();
    }
    private boolean valid(Config c,String pkg) {
        return io.github.adkiller.core.LearningGuard.allowed(pkg,service.getPackageName(),c.enabledApps,c.whitelist,
                !c.master,!c.privileged,store.consented(),!locked(),c.localRevision==revision);
    }
    private void fail(long token,String reason) {
        main.post(()->{synchronized(LearningCapture.this){if(token==generation)cancel(reason);}});
    }
    @android.annotation.TargetApi(34)
    private void begin(String pkg,long token) {
        if(token!=generation)return;
        if(!listening() || !valid(store.load(),pkg)){fail(token,"授权、屏幕或配置变化，未采集");return;}
        // Content events are deliberately unsubscribed. Do not compare a cached pre-layout tree
        // with a later fresh tree; each side of the screenshot boundary must be freshly queried.
        service.clearCache();
        AccessibilityNodeInfo root=service.getRootInActiveWindow();
        if(root==null){fail(token,"当前窗口不可读取，未采集");return;}
        final int windowId;
        final LearningFrame frame;
        try {
            windowId=root.getWindowId();frame=readFrame(root,pkg,revision,()->token==generation && listening());
        }catch(RuntimeException unsafe){fail(token,"窗口含输入/密码、结构不完整或过大，未采集");return;}
        finally {root.recycle();}
        if(token!=generation || !listening())return;
        try {
            service.takeScreenshotOfWindow(windowId,service.getMainExecutor(),new AccessibilityService.TakeScreenshotCallback(){
                @Override public void onSuccess(AccessibilityService.ScreenshotResult screenshot) {
                    if(!worker.post(()->accept(screenshot,pkg,windowId,frame,token)))screenshot.getHardwareBuffer().close();
                }
                @Override public void onFailure(int errorCode) {fail(token,"系统拒绝窗口截图（可能是安全窗口），未采集");}
            });
        }catch(RuntimeException denied){fail(token,"系统不支持或拒绝截图，未采集");}
    }
    @android.annotation.TargetApi(34)
    private void accept(AccessibilityService.ScreenshotResult screenshot,String pkg,int windowId,LearningFrame frame,long token) {
        HardwareBuffer buffer=screenshot.getHardwareBuffer();Bitmap wrapped=null,copy=null;
        String outcome="窗口或授权变化，截图未保留";
        boolean published=false;
        try {
            if(token!=generation || !listening() || !valid(store.load(),pkg))return;
            service.clearCache();
            AccessibilityNodeInfo current=service.getRootInActiveWindow();
            if(current==null){outcome="当前窗口已不可读取，截图未保留";return;}
            try {
                if(current.getWindowId()!=windowId){outcome="活动窗口已替换，截图未保留";return;}
                String difference=frameDifference(frame,readFrame(current,pkg,revision,()->token==generation && listening()));
                if(difference!=null){outcome="截图前后"+difference+"变化，截图未保留";return;}
            }finally {current.recycle();}
            if(buffer.getWidth()!=frame.width || buffer.getHeight()!=frame.height
                    || (long)buffer.getWidth()*buffer.getHeight()>8000000L) {
                outcome="截图 "+buffer.getWidth()+"×"+buffer.getHeight()+" 与节点窗口 "+frame.width+"×"+frame.height+" 尺寸不一致或超出像素预算，未保留";return;
            }
            wrapped=Bitmap.wrapHardwareBuffer(buffer,screenshot.getColorSpace());if(wrapped==null)return;
            copy=wrapped.copy(Bitmap.Config.ARGB_8888,false);if(copy==null)return;
            synchronized(this){
                if(token!=generation || !listening() || !valid(store.load(),pkg))return;
                LearningBuffer.publish(copy,frame);copy=null;published=true;
            }
            outcome="最近一次定格已完成（预览限 60 秒）；未点击任何控件";
        }catch(RuntimeException unsafe){outcome="截图校验未通过，未保留";}
        catch(OutOfMemoryError exhausted){outcome="截图超出可用内存，未保留";}
        finally {
            if(copy!=null)copy.recycle();if(wrapped!=null)wrapped.recycle();buffer.close();
            synchronized(this){
                if(token==generation){armed=false;busy=false;status=outcome;main.removeCallbacks(timeout);changed.run();}
            }
            if(published)main.post(()->{
                if(token==generation && LearningBuffer.available())android.widget.Toast.makeText(service,
                        io.github.adkiller.ui.ServiceMessageUi.captureReady(service),android.widget.Toast.LENGTH_LONG).show();
            });
        }
    }
    private static LearningFrame readFrame(AccessibilityNodeInfo root,String pkg,long revision,java.util.function.BooleanSupplier current) {
        Rect window=new Rect();root.getBoundsInScreen(window);
        if(window.width()<1 || window.height()<1 || (long)window.width()*window.height()>8000000L)throw new IllegalArgumentException();
        List<LearningFrame.Target> targets=new ArrayList<>();
        ArrayDeque<AccessibilityNodeInfo> queue=new ArrayDeque<>();queue.add(AccessibilityNodeInfo.obtain(root));
        int visited=0;
        try {
            while(!queue.isEmpty()) {
                if(!current.getAsBoolean() || ++visited>LearningFrame.MAX_NODES)throw new IllegalArgumentException();
                AccessibilityNodeInfo node=queue.removeFirst();
                try {
                    if(!node.isVisibleToUser())continue;
                    if(node.isPassword() || node.isEditable() || node.getInputType()!=0
                            || (node.getClassName()!=null && node.getClassName().toString().contains("EditText"))
                            || node.getPackageName()==null || !pkg.contentEquals(node.getPackageName()))throw new IllegalArgumentException();
                    CharSequence text=node.getText();boolean textOnly=text!=null && text.length()>0;
                    CharSequence label=textOnly?text:node.getContentDescription();
                    Rect r=new Rect();node.getBoundsInScreen(r);
                    if(label!=null && label.length()<=32 && Policy.builtInMatches(label.toString())
                            && node.isEnabled() && node.isClickable() && !node.isCheckable() && !node.isScrollable()
                            && node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
                            && Policy.safeBounds(r.left,r.top,r.right,r.bottom,window.left,window.top,window.right,window.bottom)) {
                        String id=node.getViewIdResourceName();
                        // Foreign/non-native IDs are not silently weakened into text-only rules.
                        try {
                            LearningFrame.Target t=new LearningFrame.Target(r.left,r.top,r.right,r.bottom,label.toString().trim(),id==null?"":id,textOnly);
                            new io.github.adkiller.core.Rule("candidate",pkg,t.label,t.viewId,false,textOnly);targets.add(t);
                        }catch(IllegalArgumentException invalidId){ /* Not a safe native candidate. */ }
                    }
                    int count=node.getChildCount();
                    if(count>LearningFrame.MAX_NODES || queue.size()+count>LearningFrame.MAX_NODES)throw new IllegalArgumentException();
                    for(int i=0;i<count;i++){
                        if(!current.getAsBoolean())throw new IllegalArgumentException();
                        AccessibilityNodeInfo child=node.getChild(i);
                        if(child==null)throw new IllegalArgumentException();
                        queue.addLast(child);
                    }
                }finally {node.recycle();}
            }
        }finally {while(!queue.isEmpty())queue.removeFirst().recycle();}
        return new LearningFrame(pkg,window.left,window.top,window.width(),window.height(),revision,targets);
    }
    /** Category-only failure diagnostics: never disclose target text, IDs or coordinates. */
    private static String frameDifference(LearningFrame a,LearningFrame b) {
        if(a.left!=b.left || a.top!=b.top || a.width!=b.width || a.height!=b.height)return "窗口边界";
        if(a.targets.size()!=b.targets.size())return "安全候选数量";
        for(int i=0;i<a.targets.size();i++){
            LearningFrame.Target x=a.targets.get(i),y=b.targets.get(i);
            if(x.left!=y.left || x.top!=y.top || x.right!=y.right || x.bottom!=y.bottom)return "候选边界";
            if(!x.label.equals(y.label) || !x.viewId.equals(y.viewId) || x.textOnly!=y.textOnly)return "候选身份";
        }
        return null;
    }
}
