package io.github.adkiller.learning;

import android.accessibilityservice.AccessibilityService;
import android.os.Build;
import android.os.Handler;

/** Keep API 30/34 screenshot types out of the Android 8 service's field and method signatures. */
public final class LearningControllers {
    private LearningControllers() {}
    public static LearningController create(AccessibilityService service,Handler worker,Runnable changed) {
        return Build.VERSION.SDK_INT>=34?Api34.create(service,worker,changed):null;
    }
    @android.annotation.TargetApi(34)
    private static final class Api34 {
        static LearningController create(AccessibilityService service,Handler worker,Runnable changed) {
            return new LearningCapture(service,worker,changed);
        }
    }
}
