package io.github.adkiller.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Auto-start entry point: re-arms the keep-alive service after boot/power-on. Only fires when the
 * user has enabled auto start and the accessibility service had requested it. The keep-alive service
 * is a foreground service, so starting it from a boot receiver is the supported auto-start channel;
 * if a device blocks the start, the accessibility service remains the primary keep-alive authority
 * and the next accessibility connection restarts it.
 */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_LOCKED_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            if (KeepAliveController.autoStartEnabled(context)
                    && AdAccessibilityService.isEnabled(context)) {
                KeepAliveController.restart(context);
            }
        }
    }
}
