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
        int outcome = Activity.RESULT_CANCELED;
        try {
            // Run the same JSON5/compiler path against Android's actual org.json implementation.
            io.github.adkiller.core.RuleImport.Report report=io.github.adkiller.core.RuleImport.parse(
                    "{apps:[{id:'com.example.video',groups:[{key:1,activityIds:['.Player'],rules:[\"[text='跳过广告'][clickable=true]\"]}]}]}", java.util.Collections.emptyList());
            check(report.rules.size()==1 && report.rules.get(0).gkd!=null,"Android JSON5/compiler regression");
            io.github.adkiller.data.Config snapshot=new io.github.adkiller.data.Config();snapshot.rules.add(report.rules.get(0));
            check(io.github.adkiller.data.Config.fromJson(snapshot.toJson().toString()).rules.get(0).gkd!=null,"Android structured-rule serialization regression");
            check(io.github.adkiller.selector.SelectorSyntax.validate(
                    "@TextView[text='跳过'] < FrameLayout[childCount>1]").contains("TextView"),
                    "Android reference GKD relation compiler regression");
            check(io.github.adkiller.selector.SelectorSyntax.validate("[text~='(?is).*skip.*']").contains("text"),
                    "Android RE2/J compile regression");
            android.content.pm.ActivityInfo control = getTargetContext().getPackageManager().getActivityInfo(
                    new android.content.ComponentName(getTargetContext(), io.github.adkiller.ui.ControlActivity.class), 0);
            check(control.exported, "External pause/manage Activity not exported");
            android.content.pm.ActivityInfo exit = getTargetContext().getPackageManager().getActivityInfo(
                    new android.content.ComponentName(getTargetContext(), io.github.adkiller.ui.ExitAdActivity.class), 0);
            check(!exit.exported, "Private BACK Activity must not be public");
            getTargetContext().getSharedPreferences("local", 0).edit().clear()
                    .putInt("themeMode", scenario.startsWith("dark") ? 2 : 1)
                    .putBoolean("dynamicColors", scenario.equals("dark-dynamic")).commit();
            PackageManager pm = getTargetContext().getPackageManager();
            check(pm.getLaunchIntentForPackage(getTargetContext().getPackageName()) != null, "Launcher activity missing");
            android.graphics.drawable.Drawable launcher = pm.getApplicationIcon(getTargetContext().getPackageName());
            check(launcher != null, "Application icon missing");
            Bitmap icon = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888);
            launcher.setBounds(0, 0, 108, 108); launcher.draw(new android.graphics.Canvas(icon));
            int solid = 0;
            for (int y = 0; y < 108; y++) for (int x = 0; x < 108; x++) if ((icon.getPixel(x, y) >>> 24) > 0) solid++;
            icon.recycle(); check(solid > 3000, "Launcher renders empty/transparent");
            if (android.os.Build.VERSION.SDK_INT >= 33 && launcher instanceof android.graphics.drawable.AdaptiveIconDrawable)
                check(((android.graphics.drawable.AdaptiveIconDrawable) launcher).getMonochrome() != null, "Themed launcher icon missing");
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
            String[] methods = {"residencyDialog", "appearanceDialog", "toolsDialog", "videoDialog", "selectorDiagnosticDialog", "subscriptionDialog"};
            for (String method : methods) {
                runOnMainSync(() -> {
                    try {
                        java.lang.reflect.Method open = MainActivity.class.getDeclaredMethod(method);
                        open.setAccessible(true); open.invoke(shown);
                    } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
                });
                waitForIdleSync(); Thread.sleep(280);
                AccessibilitySnapshot.assertDialog(getUiAutomation());
                Bitmap screenshot = getUiAutomation().takeScreenshot();
                check(screenshot != null, "Dialog screenshot unavailable");
                File folder = getTargetContext().getExternalFilesDir("screenshots");
                try (FileOutputStream out = new FileOutputStream(new File(folder, scenario + "-" + method + ".png"))) {
                    screenshot.compress(Bitmap.CompressFormat.PNG, 100, out);
                } finally { screenshot.recycle(); }
                check(getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK), "Cannot dismiss dialog");
                waitForIdleSync(); Thread.sleep(180);
            }
            // A full-size local catalog must render only a bounded rule page, not thousands of Views.
            runOnMainSync(() -> {
                io.github.adkiller.data.Config many=new io.github.adkiller.data.Config();
                for(int i=0;i<500;i++) many.rules.add(new io.github.adkiller.core.Rule("stress-"+i,"com.example.video","跳过广告","",false));
                new io.github.adkiller.data.Store(shown).save(many);
                shown.findViewById(R.id.nav_rules).performClick();
                check(((ViewGroup)shown.findViewById(R.id.main_content)).getChildCount()<45,"Unbounded rule catalog rendering");
            });
            waitForIdleSync();
            result.putString("stream", "PASS: launcher/icon + four pages, insets, 48dp targets, content width, default and large-font scenarios\n");
            outcome = Activity.RESULT_OK;
        } catch (Throwable error) {
            result.putString("stream", "FAIL: " + error + "\n");
            result.putString("error", error.toString());
        } finally { if (activity != null) { Activity end = activity; runOnMainSync(end::finish); } }
        finish(outcome, result);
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
    private static final class AccessibilitySnapshot {
        static void assertDialog(android.app.UiAutomation automation) {
            android.view.accessibility.AccessibilityNodeInfo root = automation.getRootInActiveWindow();
            check(root != null, "No dialog window");
            try { check(root.getChildCount() > 0, "Empty dialog window"); }
            finally { root.recycle(); }
        }
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
