package io.github.adkiller.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import io.github.adkiller.R;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;
import io.github.adkiller.privileged.IEngineCallback;
import io.github.adkiller.privileged.IPrivilegedEngine;
import io.github.adkiller.privileged.PrivilegedEngineService;
import io.github.adkiller.ui.MainActivity;
import rikka.shizuku.Shizuku;

/** User-visible foreground lifetime; no wake locks, boot receiver, alarms or background restart loops. */
public final class EngineHostService extends Service {
    private static volatile EngineHostService instance;
    private static final io.github.adkiller.core.PerformanceWindow performance=new io.github.adkiller.core.PerformanceWindow();
    public static String performanceReport(){try{return performance.json().toString(2);}catch(org.json.JSONException invalid){return "诊断不可用";}}
    public static void clearPerformance(){performance.clear();}
    public static void requestBack() {
        EngineHostService host = instance;
        if (host == null) return;
        host.main.post(() -> {
            Config c = host.store.load();
            if (host.running && c.master && c.privileged && c.manualExit && host.permitted() && host.remote != null)
                try { host.remote.manualBack(); } catch (RemoteException ignored) { host.fail("退出请求失败 · 已暂停"); }
        });
    }
    public static volatile boolean started;
    public static volatile boolean running;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Store store;
    private SharedPreferences preferences;
    private IPrivilegedEngine remote;
    private Shizuku.UserServiceArgs args;
    private boolean binding;
    private volatile boolean destroyed;
    private final Runnable timeout = () -> fail("连接超时 · 已暂停，请检查 Shizuku 或切换无障碍引擎");
    private final Shizuku.OnBinderDeadListener binderDead = () -> main.post(() -> fail("Shizuku 已断开 · 已暂停"));
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (prefs, key) -> {
        if (key == null || "config".equals(key)) update();
    };
    private final IEngineCallback callback = new IEngineCallback.Stub() {
        @Override public void onState(String state) {
            if (!privilegedCaller()) return;
            main.post(() -> {
                if (destroyed || !store.load().master || !store.load().privileged) return;
                main.removeCallbacks(timeout);
                if (!state.startsWith("运行中")) { fail(state); return; }
                running = true;
                store.engineStatus(state);
                try { getSystemService(NotificationManager.class).notify(2, notification(state)); }
                catch (SecurityException ignored) { /* Notification permission may have been denied. */ }
            });
        }
        @Override public void onAttempt(String pkg, boolean accepted) {
            if (!privilegedCaller()) return;
            main.post(() -> {
                if (destroyed) return;
                Config current = store.load();
                if (current.master && current.privileged && io.github.adkiller.core.Policy.allowedPackage(pkg,
                        getPackageName(), current.enabledApps, current.whitelist)) store.record(pkg, accepted);
            });
        }
        @Override public void onPerformance(long cpu,long wall,int tier,int nodes,int queries,long events,long rejected,boolean memoHit){
            if(privilegedCaller() && !destroyed)performance.record(cpu,wall,tier,nodes,queries,events,rejected,memoHit);
        }
        @Override public boolean mayClick(String pkg, long version) {
            if (!privilegedCaller() || destroyed) return false;
            long identity = android.os.Binder.clearCallingIdentity();
            try {
                Config current = store.load();
                if (version != current.localRevision || !current.master || !current.privileged || !store.consented()) return false;
                if (!permitted()) { main.post(() -> fail("Shizuku 授权已失效 · 已暂停")); return false; }
                return io.github.adkiller.core.Policy.allowedPackage(pkg, getPackageName(), current.enabledApps, current.whitelist);
            } finally { android.os.Binder.restoreCallingIdentity(identity); }
        }
    };
    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            if (destroyed) return;
            remote = IPrivilegedEngine.Stub.asInterface(binder);
            try { binder.linkToDeath(() -> main.post(() -> fail("特权进程已退出 · 已暂停")), 0); }
            catch (RemoteException dead) { fail("特权进程连接失败 · 已暂停"); return; }
            update();
        }
        @Override public void onServiceDisconnected(ComponentName name) { remote = null; fail("特权连接已断开 · 已暂停"); }
    };

    public static void start(Context context) { context.startForegroundService(new Intent(context, EngineHostService.class)); }

    @Override public void onCreate() {
        super.onCreate();
        store = new Store(this);
        performance.clear();
        instance = this;
        started = true;
        running = false;
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                "privileged", "Shizuku 特权引擎常驻与暂停", NotificationManager.IMPORTANCE_LOW));
        startForeground(2, notification("正在连接 Shizuku…"));
        preferences = getSharedPreferences("local", MODE_PRIVATE);
        preferences.registerOnSharedPreferenceChangeListener(listener);
        Shizuku.addBinderDeadListener(binderDead);
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) { update(); return START_NOT_STICKY; }

    private boolean privilegedCaller() {
        int uid = android.os.Binder.getCallingUid();
        return uid == 2000 || uid == 0;
    }
    private boolean permitted() {
        // Bypass API's positive permission cache for actual execution authorization.
        // A previously granted session must not keep acting after permission is revoked.
        try {
            IBinder binder = Shizuku.getBinder();
            return binder != null && !Shizuku.isPreV11()
                    && moe.shizuku.server.IShizukuService.Stub.asInterface(binder).checkSelfPermission();
        } catch (RemoteException | RuntimeException unavailable) { return false; }
    }
    private void update() {
        if (destroyed) return;
        Config config = store.load();
        if (!config.master || !config.privileged || !store.consented()) { stopSelf(); return; }
        if (android.os.Process.myUid() / 100000 != 0) { fail("特权模式暂仅支持主用户，不支持工作资料 · 已暂停"); return; }
        if (!permitted()) { fail("Shizuku 未授权或未运行 · 已暂停"); return; }
        if (remote != null) {
            try {
                main.removeCallbacks(timeout);
                main.postDelayed(timeout, 15_000);
                remote.configure(config.toJson().toString(), config.localRevision, callback);
            } catch (Exception error) { fail("特权引擎配置失败 · 已暂停"); }
        } else if (!binding) {
            binding = true;
            store.engineStatus("正在连接 Shizuku…");
            args = new Shizuku.UserServiceArgs(new ComponentName(this, PrivilegedEngineService.class))
                    .daemon(false).processNameSuffix("privileged").version(5);
            main.postDelayed(timeout, 15_000);
            try { Shizuku.bindUserService(args, connection); }
            catch (RuntimeException unavailable) { fail("无法绑定 Shizuku 特权进程 · 已暂停"); }
        }
    }
    private void fail(String state) {
        if (destroyed) return;
        running = false;
        store.engineStatus(state);
        store.setMaster(false);
        stopSelf();
    }
    private Notification notification(String status) {
        PendingIntent pause = PendingIntent.getBroadcast(this, 3, new Intent(this, PauseReceiver.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this, 4, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = new Notification.Builder(this, "privileged").setSmallIcon(R.drawable.ic_shield)
                .setContentTitle("净启 · 特权后台服务").setContentText(status).setContentIntent(open)
                .addAction(new Notification.Action.Builder(null, "立即暂停", pause).build())
                .setOngoing(true).setShowWhen(false);
        if (store.load().manualExit) builder.addAction(new Notification.Action.Builder(null, "退出广告（返回一次）",
                io.github.adkiller.ui.ExitAdActivity.pending(this)).build());
        return builder.build();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public void onDestroy() {
        destroyed = true;
        instance = null;
        started = false;
        running = false;
        if (store.engineStatus().startsWith("运行中") || store.engineStatus().startsWith("正在连接"))
            store.engineStatus("已暂停 · 特权连接已释放");
        main.removeCallbacksAndMessages(null);
        if (preferences != null) preferences.unregisterOnSharedPreferenceChangeListener(listener);
        Shizuku.removeBinderDeadListener(binderDead);
        if (remote != null) try { remote.stop(); } catch (RemoteException ignored) { /* Already disconnected. */ }
        if (binding && args != null) try { Shizuku.unbindUserService(args, connection, true); }
        catch (RuntimeException ignored) { /* The server died; its process is no longer usable. */ }
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
