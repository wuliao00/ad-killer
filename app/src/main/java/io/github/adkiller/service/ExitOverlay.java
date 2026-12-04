package io.github.adkiller.service;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

/** Optional, small accessibility overlay. No SYSTEM_ALERT_WINDOW, wake lock, transparent full-screen window or timer. */
final class ExitOverlay {
    private final WindowManager windows;
    private TextView button;
    ExitOverlay(AccessibilityService service) { windows = service.getSystemService(WindowManager.class); }
    void show(AccessibilityService service, Runnable exit, Runnable pause) {
        android.content.Context display=io.github.adkiller.ui.AppLanguage.wrap(service);
        if (button != null) {
            button.setText(display.getString(io.github.adkiller.R.string.overlay_exit));
            button.setContentDescription(display.getString(io.github.adkiller.R.string.overlay_exit_description));return;
        }
        TextView view = new TextView(display);
        view.setText(display.getString(io.github.adkiller.R.string.overlay_exit)); view.setTextSize(14); view.setTextColor(0xFFFFFFFF);
        view.setBackgroundColor(0xE6176D59);
        int dp = (int)(48 * service.getResources().getDisplayMetrics().density + .5f);
        view.setMinWidth(dp * 2); view.setMinHeight(dp); view.setGravity(Gravity.CENTER);
        view.setContentDescription(display.getString(io.github.adkiller.R.string.overlay_exit_description));
        view.setOnClickListener(v -> exit.run());
        view.setOnLongClickListener(v -> { pause.run(); return true; });
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-2, -2,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        try { windows.addView(view,p); button=view; } catch (RuntimeException ignored) { /* Fail closed. */ }
    }
    void hide() {
        if (button != null) { try { windows.removeView(button); } catch (RuntimeException ignored) { } button=null; }
    }
}
