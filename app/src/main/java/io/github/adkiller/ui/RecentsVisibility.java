package io.github.adkiller.ui;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;

/**
 * Local, device-only "hide from recent tasks" preference (never part of Config / imports).
 * Applies only to this app's MainActivity task so Control/Exit/Learning tasks keep their own
 * static excludeFromRecents behavior.
 */
public final class RecentsVisibility {
    public static final String KEY = "hideFromRecents";
    private RecentsVisibility() {}

    public static boolean enabled(Context context) {
        return context.getSharedPreferences("local", Context.MODE_PRIVATE).getBoolean(KEY, false);
    }

    /** Applies the flag to MainActivity tasks. Returns whether a main task was found and changed. */
    public static boolean apply(Activity activity, boolean excluded) {
        try {
            ActivityManager manager = activity.getSystemService(ActivityManager.class);
            if (manager == null) return false;
            ComponentName main = new ComponentName(activity, MainActivity.class);
            boolean changed = false;
            for (ActivityManager.AppTask task : manager.getAppTasks()) {
                ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                if (info != null && main.equals(info.baseActivity)) {
                    task.setExcludeFromRecents(excluded);
                    changed = true;
                }
            }
            return changed;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    public static boolean applyEnabled(Activity activity) {
        return apply(activity, enabled(activity));
    }
}
