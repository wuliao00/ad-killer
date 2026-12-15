package io.github.adkiller.ui;

import android.content.Context;
import io.github.adkiller.R;
import io.github.adkiller.core.DeviceDiagnostics;
import io.github.adkiller.core.DeviceDiagnostics.Flag;
import java.text.NumberFormat;

/** Pure text from detached observations. No platform queries, store, engine or action authority. */
public final class DeviceDiagnosticsUi {
    private DeviceDiagnosticsUi(){}
    public static String text(Context context,DeviceDiagnostics snapshot,String version){
        StringBuilder text=new StringBuilder(context.getString(R.string.device_diag_notice));
        if(snapshot==null)return text.append("\n\n").append(context.getString(R.string.device_diag_unavailable)).toString();
        NumberFormat number=NumberFormat.getIntegerInstance(context.getResources().getConfiguration().getLocales().get(0));
        number.setGroupingUsed(false);
        DeviceDiagnostics.App app=snapshot.app;
        append(text,context.getString(R.string.device_diag_version,version,number.format(snapshot.api)));
        append(text,context.getString(R.string.device_diag_config,flag(context,Flag.of(app.master)),
                context.getString(app.privileged?R.string.device_diag_privileged:R.string.device_diag_ordinary),flag(context,app.consented)));
        append(text,context.getString(R.string.device_diag_counts,number.format(app.selected),number.format(app.whitelisted),
                number.format(app.rules),number.format(app.video),number.format(app.advanced)));
        append(text,context.getString(R.string.device_diag_next,context.getString(nextResource(snapshot.nextStep()))));
        append(text,context.getString(R.string.device_diag_accessibility,flag(context,snapshot.accessibility)));
        append(text,context.getString(R.string.device_diag_shizuku,context.getString(shizukuResource(snapshot.shizuku))));
        append(text,context.getString(R.string.device_diag_host,flag(context,snapshot.hostStarted),flag(context,snapshot.hostRunning)));
        append(text,context.getString(R.string.device_diag_lock,flag(context,snapshot.locked)));
        append(text,context.getString(R.string.device_diag_notifications,flag(context,snapshot.notifications)));
        append(text,context.getString(R.string.device_diag_battery,flag(context,snapshot.batteryExempt)));
        append(text,context.getString(snapshot.api>=34?R.string.device_diag_capture_supported:R.string.device_diag_capture_unsupported));
        append(text,context.getString(R.string.device_diag_oem));
        append(text,context.getString(R.string.device_diag_limits));
        return text.toString();
    }
    private static void append(StringBuilder text,String section){text.append("\n\n").append(section);}
    private static String flag(Context context,Flag flag){
        return context.getString(flag==Flag.YES?R.string.device_diag_yes:flag==Flag.NO?R.string.device_diag_no:R.string.device_diag_unknown);
    }
    private static int shizukuResource(DeviceDiagnostics.ShizukuState state){
        switch(state){
            case STOPPED:return R.string.device_diag_shizuku_stopped;
            case UNSUPPORTED:return R.string.device_diag_shizuku_old;
            case DENIED:return R.string.device_diag_shizuku_denied;
            case AUTHORIZED:return R.string.device_diag_shizuku_authorized;
            default:return R.string.device_diag_unknown;
        }
    }
    private static int nextResource(DeviceDiagnostics.NextStep step){
        switch(step){
            case PAUSED:return R.string.device_diag_next_paused;
            case CONSENT:return R.string.device_diag_next_consent;
            case UNLOCK:return R.string.device_diag_next_unlock;
            case CHECK_LOCK:return R.string.device_diag_next_lock;
            case ACCESSIBILITY:return R.string.device_diag_next_accessibility;
            case SHIZUKU:return R.string.device_diag_next_shizuku;
            case HOST:return R.string.device_diag_next_host;
            default:return R.string.device_diag_next_fixture;
        }
    }
}
