package io.github.adkiller.ui;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import io.github.adkiller.data.Store;
import io.github.adkiller.service.AdAccessibilityService;
import io.github.adkiller.service.EngineHostService;

/** Notification activity trampolines are prohibited, so use an explicit private Activity.
 * It closes itself before requesting one guarded BACK against the then-current allowed window. */
public final class ExitAdActivity extends LocalizedActivity {
    public static PendingIntent pending(Context context) {
        return PendingIntent.getActivity(context, 40, new Intent(context, ExitAdActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        finish();
        if (state == null) new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (new Store(getApplicationContext()).load().privileged) EngineHostService.requestBack();
            else AdAccessibilityService.requestBack();
        }, 500);
    }
}
