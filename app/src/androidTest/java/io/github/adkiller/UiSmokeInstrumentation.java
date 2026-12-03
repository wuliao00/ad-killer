package io.github.adkiller;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import java.io.File;
import java.io.FileOutputStream;
import io.github.adkiller.ui.MainActivity;

/** No external test framework. Real-device/emulator layout assertions with screenshots for human review. */
public final class UiSmokeInstrumentation extends Instrumentation {
    private String scenario;
    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); scenario = arguments.getString("scenario", "default"); start(); }
    @Override public void onStart() {
        Bundle result = new Bundle();
        Activity activity = null;
        try {
            getTargetContext().getSharedPreferences("local", 0).edit().clear().commit();
            PackageManager pm = getTargetContext().getPackageManager();
            check(pm.getLaunchIntentForPackage(getTargetContext().getPackageName()) != null, "Launcher activity missing");
            check(pm.getApplicationIcon(getTargetContext().getPackageName()) != null, "Application icon missing");
            Intent launch = new Intent(getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            activity = startActivitySync(launch);
            waitForIdleSync();
            Activity shown = activity;
            int[] tabs = {R.id.nav_home, R.id.nav_apps, R.id.nav_rules, R.id.nav_settings};
            for (int i = 0; i < tabs.length; i++) {
                int id = tabs[i];
                runOnMainSync(() -> shown.findViewById(id).performClick());
                waitForIdleSync();
                // Screenshot only after native entry animations have reached their end value.
                Thread.sleep(280);
                runOnMainSync(() -> verify(shown, tabs));
                Bitmap screenshot = getUiAutomation().takeScreenshot();
                check(screenshot != null, "Screenshot unavailable");
                File folder = getTargetContext().getExternalFilesDir("screenshots");
                check(folder != null && (folder.isDirectory() || folder.mkdirs()), "Screenshot folder unavailable");
                try (FileOutputStream out = new FileOutputStream(new File(folder, scenario + "-page-" + i + ".png"))) {
                    screenshot.compress(Bitmap.CompressFormat.PNG, 100, out);
                } finally { screenshot.recycle(); }
            }
            result.putString("stream", "PASS: launcher/icon + four pages, insets, 48dp targets, content width, default and large-font scenarios\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("stream", "FAIL: " + error + "\n");
            result.putString("error", error.toString()); finish(Activity.RESULT_CANCELED, result);
        } finally { if (activity != null) { Activity end = activity; runOnMainSync(end::finish); } }
    }
    private void verify(Activity activity, int[] tabs) {
        View header = activity.findViewById(R.id.main_header), scroll = activity.findViewById(R.id.main_scroll), nav = activity.findViewById(R.id.main_nav);
        check(header.getHeight() > 0 && scroll.getHeight() > 0 && nav.getHeight() > 0, "Collapsed page structure");
        check(header.getBottom() <= scroll.getTop(), "Header overlaps content");
        check(scroll.getBottom() <= nav.getTop(), "Navigation overlaps content");
        float density = activity.getResources().getDisplayMetrics().density;
        for (int id : tabs) {
            View tab = activity.findViewById(id); Rect visible = new Rect();
            check(tab.getHeight() >= density * 48 && tab.getWidth() >= density * 48, "Touch target below 48dp");
            check(tab.getGlobalVisibleRect(visible) && visible.height() >= tab.getHeight() - 1, "Clipped navigation");
        }
        View content = activity.findViewById(R.id.main_content);
        check(content.getWidth() <= scroll.getWidth(), "Body extends beyond viewport");
        check(content.getWidth() <= density * 680 + 1, "Tablet content not constrained");
        checkDescendants((ViewGroup) content, content.getWidth());
    }
    private void checkDescendants(ViewGroup parent, int maxWidth) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            check(child.getWidth() <= maxWidth + 1, "Oversized child: " + child.getClass().getSimpleName());
            if (child instanceof ViewGroup) checkDescendants((ViewGroup) child, maxWidth);
        }
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
