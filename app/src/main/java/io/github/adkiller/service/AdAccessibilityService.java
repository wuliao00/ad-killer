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
            handler.post(engine::reset); updateNotification();
        }
        else if ("notificationRefresh".equals(key)) updateNotification();
    };

    @Override protected void onServiceConnected() {
        store = new Store(this);
        config = store.load();

        alive = true;
        if (!thread.isAlive()) thread.start();
        handler = new Handler(thread.getLooper());
        engine = new NodeEngine(handler, new NodeEngine.Environment() {
            public Config config() { return alive ? config : disabled; }
            public boolean consented() { return alive && store.consented() && !config.privileged; }
            public boolean locked() {
                return getSystemService(KeyguardManager.class).isKeyguardLocked()
                        || !getSystemService(PowerManager.class).isInteractive();
            }
            public AccessibilityNodeInfo root() { return getRootInActiveWindow(); }
            public void onAttempt(String pkg, boolean success) { store.record(pkg, success); }
            public boolean mayClick(String pkg, Config candidate) {
                Config latest = store.load();
                return alive && latest.localRevision == candidate.localRevision && latest.master
                        && !latest.privileged && store.consented() && io.github.adkiller.core.Policy.allowedPackage(
                                pkg, getPackageName(), latest.enabledApps, latest.whitelist);
            }
            public void contentEvents(boolean enabled) {
                android.accessibilityservice.AccessibilityServiceInfo info = getServiceInfo();
                if (info == null) return;
                info.eventTypes = config.master && !config.privileged ? AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        | (enabled ? AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED : 0) : 0;
                setServiceInfo(info);
            }
        });
        preferences = getSharedPreferences("local", MODE_PRIVATE);
        preferences.registerOnSharedPreferenceChangeListener(listener);
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("service", "运行状态与紧急暂停", NotificationManager.IMPORTANCE_LOW));
        handler.post(engine::reset);
        updateNotification();
    }

    private void updateNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (!config.master || config.privileged) { manager.cancel(1); return; }
        PendingIntent pause = PendingIntent.getBroadcast(this, 1, new Intent(this, PauseReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this, 2, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, "service").setSmallIcon(R.drawable.ic_shield)
                .setContentTitle("净启 · 无障碍引擎").setContentText("仅处理已选应用 · 点击管理或立即暂停")
                .setContentIntent(open).addAction(new Notification.Action.Builder(null, "立即暂停", pause).build())
                .setOngoing(true).setShowWhen(false).build();
        try { manager.notify(1, notification); } catch (SecurityException ignored) { /* Optional notification permission. */ }
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (engine != null && event.getPackageName() != null) {
            int type = event.getEventType();
            String pkg = event.getPackageName().toString();
            String activity = event.getClassName() == null ? null : event.getClassName().toString();
            handler.post(() -> { if (alive) engine.event(type, pkg, activity); });
        }
    }
    @Override public void onInterrupt() { if (store != null) store.setMaster(false); }
    @Override public void onDestroy() {
        alive = false;
        if (handler != null && engine != null) handler.post(engine::reset);
        thread.quitSafely();
        if (preferences != null) preferences.unregisterOnSharedPreferenceChangeListener(listener);
        getSystemService(NotificationManager.class).cancel(1);
        super.onDestroy();
    }
}
