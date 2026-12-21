package io.github.adkiller.service;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.accessibilityservice.AccessibilityServiceInfo;
import io.github.adkiller.R;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;

import java.util.List;

public final class AdAccessibilityService extends AccessibilityService {
    private static volatile AdAccessibilityService instance;
    private static final io.github.adkiller.core.PerformanceWindow performance=new io.github.adkiller.core.PerformanceWindow();
    public static String performanceReport(){try{return performance.json().toString(2);}catch(org.json.JSONException invalid){return "诊断不可用";}}
    public static io.github.adkiller.core.PerformanceWindow.Snapshot performanceSnapshot(){return performance.snapshot();}
    public static void clearPerformance(){performance.clear();}
    private ExitOverlay overlay;
    private volatile io.github.adkiller.learning.LearningController learning;
    private boolean screenReceiverRegistered;
    private final android.content.BroadcastReceiver screenOff = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context context, Intent intent) {
            io.github.adkiller.learning.LearningReference.clear();
            if (learning != null) learning.cancel("屏幕已关闭，截图学习已清除");
        }
    };
    public static String armLearningCapture() {
        if(android.os.Build.VERSION.SDK_INT<34)return "窗口级截图学习需要 Android 14+；不会降级为整屏采集";
        AdAccessibilityService s=instance;
        if(s==null || !s.alive || s.learning==null)return "请先开启普通无障碍服务";
        if(s.overlay!=null)s.overlay.hide();
        return s.learning.arm();
    }
    public static String learningStatus() {
        AdAccessibilityService s=instance;
        if(s==null || !s.alive)return "普通无障碍服务未运行";
        if(android.os.Build.VERSION.SDK_INT<34)return "当前系统不支持窗口级截图学习（需 Android 14+）";
        return s.learning==null ? "截图学习尚未初始化" : s.learning.status();
    }
    public static void clearLearningCapture() {
        io.github.adkiller.learning.LearningReference.clear();
        AdAccessibilityService s=instance;
        if(s!=null && s.learning!=null)s.learning.cancel("截图学习已清除");
        else io.github.adkiller.learning.LearningBuffer.clear();
    }
    private volatile long snapshotDeadline;
    private String lastWindowPackage;
    public static boolean armSnapshot() {
        AdAccessibilityService service = instance;
        if (service == null || !service.alive || !service.config.master || service.config.privileged || !service.store.consented()) return false;
        service.snapshotDeadline = android.os.SystemClock.elapsedRealtime() + 15000;
        return true;
    }
    private void toolsEvent(int type, String pkg) {
        Config c = store.load();
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || !c.master || c.privileged || !store.consented()
                || getSystemService(KeyguardManager.class).isKeyguardLocked()
                || !io.github.adkiller.core.Policy.allowedPackage(pkg, getPackageName(), c.enabledApps, c.whitelist)) return;
        try {
            if (preferences.getBoolean("windowLogging", false) && !pkg.equals(lastWindowPackage)) {
                org.json.JSONArray next = new org.json.JSONArray();
                next.put(new org.json.JSONObject().put("time",System.currentTimeMillis()).put("package",pkg).put("type",type));
                org.json.JSONArray old = new org.json.JSONArray(preferences.getString("windowEvents","[]"));
                for(int i=0;i<Math.min(99,old.length());i++) next.put(old.get(i));
                preferences.edit().putString("windowEvents",next.toString()).apply();
            }
            lastWindowPackage = pkg;
            if (snapshotDeadline == 0 || android.os.SystemClock.elapsedRealtime() > snapshotDeadline) { snapshotDeadline=0; return; }
            AccessibilityNodeInfo root=getRootInActiveWindow();
            if(root==null) return;
            java.util.ArrayDeque<AccessibilityNodeInfo> nodes=new java.util.ArrayDeque<>();
            try {
                if(root.getPackageName()==null || !pkg.contentEquals(root.getPackageName())) return;
                snapshotDeadline=0;
                android.graphics.Rect window=new android.graphics.Rect(); root.getBoundsInScreen(window);
                int count=0;nodes.add(AccessibilityNodeInfo.obtain(root));
                while(!nodes.isEmpty() && count<150) {
                    AccessibilityNodeInfo n=nodes.removeFirst();count++;
                    try {
                        if(!n.isPassword() && !n.isEditable() && n.isVisibleToUser())
                            for(int i=0;i<n.getChildCount() && nodes.size()<150;i++) { AccessibilityNodeInfo child=n.getChild(i);if(child!=null) nodes.add(child); }
                    } finally {n.recycle();}
                }
                // Recheck config after reading the window, before persisting any metadata.
                Config latest=store.load();
                if(latest.localRevision!=c.localRevision || !latest.master || latest.privileged || !store.consented()) return;
                String data=new org.json.JSONObject().put("time",System.currentTimeMillis()).put("package",pkg)
                    .put("windowWidth",window.width()).put("windowHeight",window.height()).put("visitedNodes",count)
                    .put("limit",150).put("textOrImagesSaved",false).toString(2);
                preferences.edit().putString("structureSnapshot",data).apply();
            } finally {root.recycle();while(!nodes.isEmpty())nodes.removeFirst().recycle();}
        } catch (RuntimeException | org.json.JSONException ignored) { /* No raw content in diagnostics. */ }
    }
    public static void requestBack() {
        AdAccessibilityService service = instance;
        if (service != null && service.alive) service.handler.post(() -> {
            boolean done = service.engine.manualBack();
            new Handler(android.os.Looper.getMainLooper()).post(() -> android.widget.Toast.makeText(service,
                    io.github.adkiller.ui.ServiceMessageUi.backResult(service,done), android.widget.Toast.LENGTH_SHORT).show());
        });
    }
    /** Request programmatic battery-optimization exemption, driven by the live accessibility service.
     *  The system confirmation is user-driven; no wake lock, no polling, no coordinate or privilege guessing. */
    public static final int REQ_KEEPALIVE = 102;
    public static void requestKeepAlive(Activity activity) {
        PowerManager pm = activity.getSystemService(PowerManager.class);
        String pkg = activity.getPackageName();
        if (pm != null && pm.isIgnoringBatteryOptimizations(pkg)) {
            android.widget.Toast.makeText(activity, activity.getString(R.string.residency_battery_exempt), android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            activity.startActivityForResult(
                    new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + pkg)),
                    REQ_KEEPALIVE);
            return;
        } catch (RuntimeException ignored) { /* Fall through to the battery-optimization settings page. */ }
        try { activity.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
        catch (RuntimeException ignored) { /* No battery-optimization entry on this device. */ }
    }
    private Store store;
    private SharedPreferences preferences;
    private volatile Config config;
    private volatile boolean alive;
    private volatile boolean contentPending;
    private final Config disabled = new Config();
    private NodeEngine engine;
    private final HandlerThread thread = new HandlerThread("jingqi-accessibility-events");
    private Handler handler;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (prefs, key) -> {
        if (key == null || "config".equals(key)) {
            config = store.load();
            if (learning != null) learning.onConfigChanged();
            handler.post(engine::reset); updateNotification();
        }
        else if ("notificationRefresh".equals(key)) updateNotification();
        if (overlay != null && (!config.master || !config.manualExit || config.privileged || !prefs.getBoolean("exitOverlay", false))) overlay.hide();
    };

    @Override protected void onServiceConnected() {
        store = new Store(this);
        config = store.load();

        alive = true;
        performance.clear();
        instance = this;
        overlay = new ExitOverlay(this);
        if (!thread.isAlive()) thread.start();
        handler = new Handler(thread.getLooper());
        engine = new NodeEngine(handler, new NodeEngine.Environment() {
            public Config config() { return alive ? config : disabled; }
            public boolean consented() { return alive && store.consented() && !config.privileged; }
            public boolean locked() {
                return getSystemService(KeyguardManager.class).isKeyguardLocked()
                        || !getSystemService(PowerManager.class).isInteractive();
            }
            public AccessibilityNodeInfo root() {
                return android.os.Build.VERSION.SDK_INT>=33
                    ? getRootInActiveWindow(AccessibilityNodeInfo.FLAG_PREFETCH_DESCENDANTS_HYBRID) : getRootInActiveWindow();
            }
            public void performance(long cpu,long wall,int tier,int nodes,int queries,long events,long rejected,boolean memoHit){
                performance.record(cpu,wall,tier,nodes,queries,events,rejected,memoHit);
            }
            public void onAttempt(String pkg, boolean success) { store.record(pkg, success); }
            public boolean mayClick(String pkg, Config candidate) {
                Config latest = store.load();
                return alive && latest.localRevision == candidate.localRevision && latest.master
                        && !latest.privileged && store.consented() && io.github.adkiller.core.Policy.allowedPackage(
                                pkg, getPackageName(), latest.enabledApps, latest.whitelist);
            }
                public io.github.adkiller.core.AppVersion installedVersion(String pkg) {
                    try {
                        android.content.pm.PackageInfo info = getPackageManager().getPackageInfo(pkg, 0);
                        long code=android.os.Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
                        return new io.github.adkiller.core.AppVersion(code,info.versionName);
                    } catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException missing) { return io.github.adkiller.core.AppVersion.UNKNOWN; }
                }
                public boolean back() { return performGlobalAction(GLOBAL_ACTION_BACK); }
                // Centre tap/long-press: opt-in only (Config.fullSemantics), never coordinates from outside the matched node.
                public boolean tapCenter(android.graphics.Rect bounds, boolean longPress) {
                    if (bounds == null || bounds.isEmpty() || config == null || !config.fullSemantics || !config.master) return false;
                    android.graphics.Path path = new android.graphics.Path();
                    path.moveTo(bounds.centerX(), bounds.centerY());
                    android.accessibilityservice.GestureDescription.Builder gesture = new android.accessibilityservice.GestureDescription.Builder();
                    gesture.addStroke(new android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, longPress ? 500 : 100));
                    return dispatchGesture(gesture.build(), null, null);
                }
            public void windowEvents() {
                android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
                if (info == null) return;
                int events = (config.master && !config.privileged ? AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | AccessibilityEvent.TYPE_WINDOWS_CHANGED : 0)
                        | (config.master && !config.privileged && config.biliPause ? AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED : 0)
                        | (learning != null && learning.listening() ? AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | AccessibilityEvent.TYPE_WINDOWS_CHANGED : 0);
                int flags=android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                        | android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
                if(info.eventTypes==events && info.notificationTimeout==150 && info.flags==flags)return;
                info.eventTypes=events;info.notificationTimeout=150;
                // Interactive window metadata only; never opt into unimportant views or touch exploration.
                info.flags=flags;
                setServiceInfo(info);
            }
        });
        learning = io.github.adkiller.learning.LearningControllers.create(this, handler, () -> handler.post(engine::reset));
        android.content.IntentFilter screenFilter = new android.content.IntentFilter(Intent.ACTION_SCREEN_OFF);
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(screenOff, screenFilter, RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenOff, screenFilter);
        screenReceiverRegistered = true;
        preferences = getSharedPreferences("local", MODE_PRIVATE);
        preferences.registerOnSharedPreferenceChangeListener(listener);
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("service", io.github.adkiller.ui.AppLanguage.wrap(this).getString(R.string.notification_channel_ordinary), NotificationManager.IMPORTANCE_LOW));
        handler.post(engine::reset);
        // Drive the full keep-alive set from the accessibility authority: the foreground keep-alive
        // service (process kept alive + foreground exemption) and the engine host. Boot auto-start is
        // armed by BootReceiver from the persisted auto-start switch; battery exemption is requested
        // through the user-gesture UI/tile path.
        try {
            KeepAliveController.restart(getApplicationContext());
            EngineHostService.start(getApplicationContext());
        } catch (RuntimeException ignored) {
            // Keep-alive is best effort; never let a background FGS restriction crash the service.
        }
        updateNotification();
    }

    @Override public boolean onUnbind(Intent intent) {
        alive = false;
        instance = null;
        if (store != null) store.refreshStatus();
        // Stop every keep-alive channel when the accessibility service is shut down.
        stopService(new Intent(this, KeepAliveService.class));
        return super.onUnbind(intent);
    }

    /** True when this app's accessibility service is currently enabled in the system settings. */
    public static boolean isEnabled(Context context) {
        List<AccessibilityServiceInfo> enabled = context.getSystemService(AccessibilityManager.class)
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
        for (AccessibilityServiceInfo info : enabled) {
            if (info.getResolveInfo() != null
                    && context.getPackageName().equals(info.getResolveInfo().serviceInfo.packageName)
                    && AdAccessibilityService.class.getName().equals(info.getResolveInfo().serviceInfo.name)) {
                return true;
            }
        }
        return false;
    }

    private void updateNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (!config.master || config.privileged || !getSharedPreferences("local", MODE_PRIVATE).getBoolean("ongoingNotification", true)) { manager.cancel(1); return; }
        Notification notification=io.github.adkiller.ui.NotificationUi.ordinary(this,config.manualExit);
        try { manager.notify(1, notification); } catch (SecurityException ignored) { /* Optional notification permission. */ }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        int type = event.getEventType();
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            // Only the explicitly enabled Bilibili pause scenario listens to content changes.
            // Filter by package before posting and coalesce a burst into one pending call;
            // NodeEngine.contentEvent still applies the contextual checks and PauseGate's
            // 750ms throttle before the bounded pause matcher runs. A copy of the event lets
            // the handler-side source-hint prefilter read the changed leaf (never a click).
            if (engine != null && alive && config.master && !config.privileged && config.biliPause) {
                String pkg = event.getPackageName()==null?null:event.getPackageName().toString();
                if (io.github.adkiller.core.PausePolicy.PACKAGE.equals(pkg) && !contentPending) {
                    contentPending = true;
                    final AccessibilityEvent snapshot = AccessibilityEvent.obtain(event);
                    handler.post(() -> {
                        contentPending = false;
                        try { if (alive) engine.contentEvent(pkg, snapshot); }
                        finally { snapshot.recycle(); }
                    });
                }
            }
            return;
        }
        int changes=android.os.Build.VERSION.SDK_INT>=28 ? event.getWindowChanges() : io.github.adkiller.core.WindowGate.RELEVANT_CHANGES;
        if (engine != null && io.github.adkiller.core.WindowGate.relevant(type,changes)) {
            String pkg = event.getPackageName()==null?null:event.getPackageName().toString();
            int windowId=event.getWindowId();
            String activity = event.getClassName() == null ? null : event.getClassName().toString();
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && overlay != null) {
                boolean show = config.master && !config.privileged && config.manualExit && store.consented()
                        && preferences.getBoolean("exitOverlay", false)
                        && !getSystemService(KeyguardManager.class).isKeyguardLocked()
                        && io.github.adkiller.core.Policy.allowedPackage(pkg, getPackageName(), config.enabledApps, config.whitelist);
                if (show) overlay.show(this, AdAccessibilityService::requestBack, () -> store.setMaster(false)); else overlay.hide();
            }
            handler.post(() -> { if (alive) { toolsEvent(type, pkg); if (learning != null) learning.onWindowEvent(type, pkg); engine.event(type, pkg, activity, windowId, changes); } });
        }
    }
    @Override public void onInterrupt() {
        io.github.adkiller.learning.LearningReference.clear();
        if (learning != null) learning.cancel("服务已中断，截图学习已清除");
        if (store != null) store.setMaster(false);
    }
    @Override public void onDestroy() {
        io.github.adkiller.learning.LearningReference.clear();
        alive = false;
        instance = null;
        if (learning != null) learning.destroy();
        if (screenReceiverRegistered) { unregisterReceiver(screenOff); screenReceiverRegistered=false; }
        if (overlay != null) overlay.hide();
        if (handler != null && engine != null) handler.post(engine::reset);
        thread.quitSafely();
        if (preferences != null) preferences.unregisterOnSharedPreferenceChangeListener(listener);
        getSystemService(NotificationManager.class).cancel(1);
        super.onDestroy();
    }
}
