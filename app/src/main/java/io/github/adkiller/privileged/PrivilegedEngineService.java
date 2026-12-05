package io.github.adkiller.privileged;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.app.UiAutomation;
import android.content.Context;
import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.RemoteException;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.adkiller.data.Config;
import io.github.adkiller.service.NodeEngine;
import java.util.concurrent.atomic.AtomicLong;

/** Runs ONLY in the Shizuku UserService process (shell/root), never in the ordinary app UID. */
public final class PrivilegedEngineService extends IPrivilegedEngine.Stub {
    private final Context context;
    private final int appUid;
    private final HandlerThread thread = new HandlerThread("jingqi-privileged-events");
    private final HandlerThread callbacks = new HandlerThread("jingqi-ui-callbacks");
    private final Handler handler;
    private final AtomicLong revision = new AtomicLong();
    private final Config disabled = new Config();
    private volatile boolean active;
    private Config config = new Config();
    private java.lang.reflect.Method currentUser;
    private UiAutomation automation;
    private NodeEngine engine;
    private IEngineCallback callback;
    private IBinder.DeathRecipient clientDeath;

    // Shizuku API 13 supplies a package context belonging to the connecting app/user.
    public PrivilegedEngineService(Context context) {
        this.context = context;
        this.appUid = context.getApplicationInfo().uid;
        thread.start();
        callbacks.start();
        handler = new Handler(thread.getLooper());
    }

    @Override public void manualBack() {
        requireApp();
        handler.post(() -> { if (active && engine != null) engine.manualBack(); });
    }

    private void requireApp() {
        if (Binder.getCallingUid() != appUid) throw new SecurityException("Only the owning app may control this engine");
    }

    @Override public void configure(String json, long configVersion, IEngineCallback next) {
        requireApp();
        active = false;
        long token = revision.incrementAndGet();
        handler.post(() -> start(json, configVersion, next, token));
    }

    private void start(String json, long configVersion, IEngineCallback next, long token) {
        if (token != revision.get()) return;
        close();
        try {
            config = Config.fromJson(json);
            if (!config.master || !config.privileged || next == null) return;
            currentUser = android.app.ActivityManager.class.getMethod("getCurrentUser");
            if (!primaryUser()) throw new IllegalStateException("Primary user only");
            callback = next;
            clientDeath = () -> {
                if (revision.compareAndSet(token, token + 1)) {
                    active = false;
                    handler.post(this::close);
                }
            };
            callback.asBinder().linkToDeath(clientDeath, 0);
            // Hidden constructors are deliberately isolated to the privileged app_process UID.
            // Never call connect(0): that would suppress the user's other accessibility services.
            Class<?> connectionType = Class.forName("android.app.IUiAutomationConnection");
            Object connection = Class.forName("android.app.UiAutomationConnection").getDeclaredConstructor().newInstance();
            automation = (UiAutomation) UiAutomation.class.getDeclaredConstructor(Looper.class, connectionType)
                    .newInstance(callbacks.getLooper(), connection);
            UiAutomation.class.getMethod("connect", int.class).invoke(automation, 1 /* DONT_SUPPRESS_ACCESSIBILITY_SERVICES */);
            if (token != revision.get()) { close(); return; }
            engine = new NodeEngine(handler, new NodeEngine.Environment() {
                public Config config() { return active && revision.get() == token ? config : disabled; }
                public boolean consented() { return active && revision.get() == token; }
                public boolean locked() {
                    return !primaryUser() || context.getSystemService(KeyguardManager.class).isKeyguardLocked()
                            || !context.getSystemService(PowerManager.class).isInteractive();
                }
                public AccessibilityNodeInfo root() { return automation == null ? null : automation.getRootInActiveWindow(); }
                public void onAttempt(String pkg, boolean success) {
                    try { if (callback != null) callback.onAttempt(pkg, success); }
                    catch (RemoteException dead) { active = false; handler.post(PrivilegedEngineService.this::close); }
                }
                public boolean mayClick(String pkg, Config candidate) {
                    if (!active || revision.get() != token || !primaryUser()) return false;
                    try { return callback != null && callback.mayClick(pkg, configVersion); }
                    catch (RemoteException dead) { active = false; handler.post(PrivilegedEngineService.this::close); return false; }
                }
                public void windowEvents() { setEvents(); }
                public void performance(long cpu,long wall,int tier,int nodes,int queries,long events,long rejected,boolean memoHit){
                    try{if(callback!=null)callback.onPerformance(cpu,wall,tier,nodes,queries,events,rejected,memoHit);}
                    catch(RemoteException dead){active=false;handler.post(PrivilegedEngineService.this::close);}
                }
                public io.github.adkiller.core.AppVersion installedVersion(String pkg) {
                    try {
                        android.content.pm.PackageInfo info = context.getPackageManager().getPackageInfo(pkg, 0);
                        long code=android.os.Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
                        return new io.github.adkiller.core.AppVersion(code,info.versionName);
                    } catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException missing) { return io.github.adkiller.core.AppVersion.UNKNOWN; }
                }
                public boolean back() { return automation != null && automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); }
            });
            active = true;
            engine.reset();
            automation.setOnAccessibilityEventListener(event -> {
                int type = event.getEventType();
                int windowId=event.getWindowId();
                int changes=android.os.Build.VERSION.SDK_INT>=28 ? event.getWindowChanges() : io.github.adkiller.core.WindowGate.RELEVANT_CHANGES;
                if(!io.github.adkiller.core.WindowGate.relevant(type,changes))return;
                String pkg = event.getPackageName() == null ? null : event.getPackageName().toString();
                String activity = event.getClassName() == null ? null : event.getClassName().toString();
                // Only immutable minimal event metadata crosses threads. Never retain a pooled event.
                handler.post(() -> {
                    if (active && token == revision.get() && engine != null) {
                        try { engine.event(type, pkg, activity, windowId, changes); }
                        catch (RuntimeException unavailable) { fail(); }
                    }
                });
            });
            callback.onState("运行中 · Shizuku 特权引擎");
        } catch (Exception | LinkageError unsupported) { fail(); }
    }

    private boolean primaryUser() {
        try { return currentUser != null && Integer.valueOf(0).equals(currentUser.invoke(null)); }
        catch (Exception unavailable) { return false; }
    }

    private void setEvents() {
        if (automation == null) return;
        AccessibilityServiceInfo info = automation.getServiceInfo();
        if (info == null) return;
        int events = active ? AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                | AccessibilityEvent.TYPE_WINDOWS_CHANGED : 0;
        int flags=AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        if(info.eventTypes==events && info.flags==flags && info.notificationTimeout==150)return;
        info.eventTypes=events;info.flags=flags;info.notificationTimeout=150;
        automation.setServiceInfo(info);
    }

    private void fail() {
        active = false;
        try { if (callback != null) callback.onState("连接失败 · 系统不兼容或其他 UI 自动化工具占用，请手动切换无障碍引擎"); }
        catch (RemoteException ignored) { /* Client already gone. */ }
        close();
    }

    private void close() {
        active = false;
        if (engine != null) {
            try { engine.reset(); } catch (RuntimeException ignored) { /* Connection may already be dead. */ }
            engine = null;
        }
        if (automation != null) {
            try {
                automation.setOnAccessibilityEventListener(null);
                UiAutomation.class.getMethod("disconnect").invoke(automation);
            } catch (Exception ignored) { /* No reconnection loop or coordinate fallback. */ }
            automation = null;
        }
        if (callback != null && clientDeath != null) try { callback.asBinder().unlinkToDeath(clientDeath, 0); }
        catch (RuntimeException ignored) { /* Binder may already have unlinked a dead recipient. */ }
        callback = null;
        clientDeath = null;
    }

    @Override public void stop() {
        requireApp();
        active = false;
        revision.incrementAndGet();
        handler.post(this::close);
    }

    @Override public void destroy() {
        int caller = Binder.getCallingUid();
        if (caller != appUid && caller != 2000 && caller != 0) throw new SecurityException("Not an engine owner");
        active = false;
        revision.incrementAndGet();
        handler.post(() -> { close(); thread.quitSafely(); callbacks.quitSafely(); System.exit(0); });
    }
}
