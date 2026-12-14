package io.github.adkiller.service;

import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Keep-alive lifecycle glue owned by the accessibility service.
 *
 * The accessibility service is the single authority for keep-alive: while it is alive it drives the
 * engine host foreground service, grants battery exemption and schedules boot/power-on auto start.
 * There are no wake locks, no keep-alive alarms and no background start shenanigans; when the
 * accessibility service disconnects, every keep-alive channel stops with it and the user restarts
 * explicitly through the 净启 tile or the app.
 */
public final class KeepAliveController {
    /** Action carried by the keep-alive foreground service self-restart intent. */
    public static final String ACTION_RESTART = "io.github.adkiller.action.KEEPALIVE_RESTART";

    /** SharedPreferences name used for the keep-alive "auto start on boot" switch. */
    public static final String PREF = "local";
    public static final String KEY_AUTOSTART = "autostart";

    private KeepAliveController() {
    }

    public static boolean autoStartEnabled(Context context) {
        return context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_AUTOSTART, true);
    }

    public static void setAutoStart(Context context, boolean on) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_AUTOSTART, on).apply();
    }

    /** Start (or restart) the keep-alive foreground service so the accessibility process stays alive. */
    public static void restart(Context context) {
        Intent intent = new Intent(context, KeepAliveService.class).setAction(ACTION_RESTART);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Exception ignored) {
            // Best-effort: if the process cannot be brought up the accessibility service reports it.
        }
    }
}
