package io.github.adkiller.service;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.adkiller.R;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;
import io.github.adkiller.ui.MainActivity;

public final class AdAccessibilityService extends AccessibilityService {
    private static volatile AdAccessibilityService instance;
    private static final io.github.adkiller.core.PerformanceWindow performance=new io.github.adkiller.core.PerformanceWindow();
    public static String performanceReport(){try{return performance.json().toString(2);}catch(org.json.JSONException invalid){return "诊断不可用";}}
    public static void clearPerformance(){performance.clear();}
    private ExitOverlay overlay;
    private volatile io.github.adkiller.learning.LearningController learning;
    private boolean screenReceiverRegistered;
    private final android.content.BroadcastReceiver screenOff = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context context, Intent intent) {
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
                    done ? "已发送一次返回；奖励与位置由原应用决定" : "未返回：请检查总开关、应用选择、白名单与窗口状态", android.widget.Toast.LENGTH_SHORT).show());
        });
    }
    private Store store;
    private SharedPreferences preferences;
    private volatile Config config;
    private volatile boolean alive;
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
            public long versionCode(String pkg) {
                    try {
                        android.content.pm.PackageInfo info = getPackageManager().getPackageInfo(pkg, 0);
                        return android.os.Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
                    } catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException missing) { return -1; }
                }
                public boolean back() { return performGlobalAction(GLOBAL_ACTION_BACK); }
            public void windowEvents() {
                android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
                if (info == null) return;
                int events = (config.master && !config.privileged ? AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED | AccessibilityEvent.TYPE_WINDOWS_CHANGED : 0)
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
                new NotificationChannel("service", "运行状态与紧急暂停", NotificationManager.IMPORTANCE_LOW));
        handler.post(engine::reset);
        updateNotification();
    }

    private void updateNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (!config.master || config.privileged || !getSharedPreferences("local", MODE_PRIVATE).getBoolean("ongoingNotification", true)) { manager.cancel(1); return; }
        PendingIntent pause = PendingIntent.getBroadcast(this, 1, new Intent(this, PauseReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this, 2, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = new Notification.Builder(this, "service").setSmallIcon(R.drawable.ic_shield)
                .setContentTitle("净启 · 无障碍引擎").setContentText("仅处理已选应用 · 点击管理或立即暂停")
                .setContentIntent(open).addAction(new Notification.Action.Builder(null, "立即暂停", pause).build())
                .setOngoing(true).setShowWhen(false);
        if (config.manualExit) builder.addAction(new Notification.Action.Builder(null, "退出广告（返回一次）", io.github.adkiller.ui.ExitAdActivity.pending(this)).build());
        try { manager.notify(1, builder.build()); } catch (SecurityException ignored) { /* Optional notification permission. */ }
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        int changes=android.os.Build.VERSION.SDK_INT>=28 ? event.getWindowChanges() : io.github.adkiller.core.WindowGate.RELEVANT_CHANGES;
        if (engine != null && io.github.adkiller.core.WindowGate.relevant(event.getEventType(),changes)) {
            int type = event.getEventType();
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
        if (learning != null) learning.cancel("服务已中断，截图学习已清除");
        if (store != null) store.setMaster(false);
    }
    @Override public void onDestroy() {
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
