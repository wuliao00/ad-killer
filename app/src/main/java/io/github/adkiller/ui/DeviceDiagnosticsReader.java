package io.github.adkiller.ui;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.PowerManager;
import android.view.accessibility.AccessibilityManager;
import io.github.adkiller.core.DeviceDiagnostics;
import io.github.adkiller.core.DeviceDiagnostics.Flag;
import io.github.adkiller.core.DeviceDiagnostics.ShizukuState;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;
import io.github.adkiller.service.AdAccessibilityService;
import io.github.adkiller.service.EngineHostService;
import rikka.shizuku.Shizuku;

/** One user-requested read, no sampler or persistence. Each unavailable query stays UNKNOWN.
 * No permission request, binder listener/bind, engine start, capture, intent or system-setting write.
 * Independent sequential reads are NOT an atomic system/daemon snapshot.
 */
public final class DeviceDiagnosticsReader {
    private DeviceDiagnosticsReader(){}
    private interface Read { boolean get(); }
    private static Flag flag(Read read){
        try{return Flag.of(read.get());}catch(RuntimeException unavailable){return Flag.UNKNOWN;}
    }
    public static DeviceDiagnostics read(Context context){
        Store store=new Store(context);Config config=store.load();
        DeviceDiagnostics.App app=new DeviceDiagnostics.App(config.master,config.privileged,flag(store::consented),
                config.enabledApps.size(),config.whitelist.size(),config.rules.size(),config.videoApps.size(),config.advancedApps.size());
        Flag accessibility=flag(()->{
            AccessibilityManager manager=context.getSystemService(AccessibilityManager.class);
            if(manager==null)throw new IllegalStateException();
            java.util.List<AccessibilityServiceInfo> services=manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
            if(services==null)throw new IllegalStateException();
            for(AccessibilityServiceInfo service:services){
                android.content.pm.ResolveInfo resolve=service.getResolveInfo();
                if(resolve!=null && resolve.serviceInfo!=null && context.getPackageName().equals(resolve.serviceInfo.packageName)
                        && AdAccessibilityService.class.getName().equals(resolve.serviceInfo.name))return true;
            }
            return false;
        });
        ShizukuState shizuku;
        try{
            if(!Shizuku.pingBinder())shizuku=ShizukuState.STOPPED;
            else if(Shizuku.isPreV11())shizuku=ShizukuState.UNSUPPORTED;
            else shizuku=Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED?ShizukuState.AUTHORIZED:ShizukuState.DENIED;
        }catch(RuntimeException unavailable){shizuku=ShizukuState.UNKNOWN;}
        return new DeviceDiagnostics(Build.VERSION.SDK_INT,app,accessibility,shizuku,
                flag(()->context.getSystemService(NotificationManager.class).areNotificationsEnabled()),
                flag(()->context.getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(context.getPackageName())),
                flag(()->context.getSystemService(KeyguardManager.class).isDeviceLocked()),
                Flag.of(EngineHostService.started),Flag.of(EngineHostService.running));
    }
}
