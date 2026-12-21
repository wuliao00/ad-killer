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
public final class UiSmokeInstrumentation extends LearningCaptureInstrumentation {
    private String scenario;
    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); scenario = arguments.getString("scenario", "default"); start(); }
    @Override public void onStart() {
        if("locales".equals(scenario)){
            Bundle output=new Bundle();int code=Activity.RESULT_CANCELED;
            try{LocaleProbe.run(this);output.putString("stream","PASS: actual app locales, localized pages/editor/preview/disclosure, explicit consent and allowlist gates, unchanged rule literals/DNS state\n");code=Activity.RESULT_OK;}
            catch(Throwable failure){output.putString("stream","FAIL: "+failure+"\n");}
            finish(code,output);return;
        }
        if("private-dns".equals(scenario)){
            Bundle output=new Bundle();int code=Activity.RESULT_CANCELED;
            try{PrivateDnsProbe.run(this);output.putString("stream","PASS: private DNS UID guard, private recovery UI, exact settings-provider apply/restore on API29+; no Shizuku daemon acceptance claimed\n");code=Activity.RESULT_OK;}
            catch(Throwable failure){output.putString("stream","FAIL: "+failure+"\n");}
            finish(code,output);return;
        }
        if("capture".equals(scenario)){super.onStart();return;}
        if("advanced".equals(scenario)){
            Bundle output=new Bundle();int code=Activity.RESULT_CANCELED;
            try{AdvancedProbe.run(this);output.putString("stream","PASS: separately authorized advanced chains, real three-step confirmation, conservative default and revocation isolation\n");code=Activity.RESULT_OK;}
            catch(Throwable failure){output.putString("stream","FAIL: "+failure+"\n");}
            finish(code,output);return;
        }
        if("prerequisites".equals(scenario)){
            Bundle output=new Bundle();int code=Activity.RESULT_CANCELED;
            try{PrerequisitesProbe.run(this);output.putString("stream","PASS: bounded same-group prerequisites, blocked dependents, complete enabled graph and unchanged one-attempt/final authorization gates\n");code=Activity.RESULT_OK;}
            catch(Throwable failure){output.putString("stream","FAIL: "+failure+"\n");}
            finish(code,output);return;
        }
        if("activity-scope".equals(scenario)){
            Bundle output=new Bundle();int code=Activity.RESULT_CANCELED;
            try{ActivityScopeProbe.run(this);output.putString("stream","PASS: bounded Activity prefix scope, independent override, unknown-event refusal and final action gates\n");code=Activity.RESULT_OK;}
            catch(Throwable failure){output.putString("stream","FAIL: "+failure+"\n");}
            finish(code,output);return;
        }
        if("memo".equals(scenario)){
            Bundle output=new Bundle();int code=Activity.RESULT_CANCELED;
            try{AdDismissProbe.run(this);MemoProbe.run(this);output.putString("stream","PASS: scoped confirmed node hints, exact context/source, post-confirmation metadata and reset isolation; 18 explicit-ad-dismiss action/refusal scenes\n");code=Activity.RESULT_OK;}
            catch(Throwable failure){output.putString("stream","FAIL: "+failure+"\n");}
            finish(code,output);return;
        }
        if("cascade".equals(scenario)){
            Bundle output=new Bundle();int code=Activity.RESULT_CANCELED;
            try{CascadeProbe.run(this);output.putString("stream","PASS: bounded cascade, event storm, indexed node action, pause and one-attempt limit\n");code=Activity.RESULT_OK;}
            catch(Throwable failure){output.putString("stream","FAIL: "+failure+"\n");}
            finish(code,output);return;
        }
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
            if("default".equals(scenario))ManualFixtureProbe.run(this);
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
            String[] methods = {"residencyDialog", "appearanceDialog", "toolsDialog", "videoDialog", "selectorDiagnosticDialog", "subscriptionDialog", "learningDialog"};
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
            exerciseLearningPreview();
            // A full-size local catalog must render only a bounded rule page, not thousands of Views.
            runOnMainSync(() -> {
                io.github.adkiller.data.Config many=new io.github.adkiller.data.Config();
                for(int i=0;i<io.github.adkiller.data.Config.MAX_RULES;i++) many.rules.add(new io.github.adkiller.core.Rule("stress-"+i,"com.example.video","跳过广告","",false));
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
    void exerciseLearningPreview() throws Exception {
        if (android.os.Build.VERSION.SDK_INT < 34) return;
        io.github.adkiller.data.Store store=new io.github.adkiller.data.Store(getTargetContext());
        io.github.adkiller.data.Config c=new io.github.adkiller.data.Config();c.enabledApps.add("com.example.video");
        store.save(c);store.consent();
        long revision=store.load().localRevision;
        io.github.adkiller.core.LearningFrame.Target target=new io.github.adkiller.core.LearningFrame.Target(
                800,100,950,160,"跳过广告","com.example.video:id/skip",true);
        io.github.adkiller.core.LearningFrame frame=new io.github.adkiller.core.LearningFrame("com.example.video",0,0,1000,2000,
                revision,java.util.Collections.singletonList(target));
        runOnMainSync(()->{
            Bitmap image=Bitmap.createBitmap(1000,2000,Bitmap.Config.ARGB_8888);image.eraseColor(0xFFE5EAE7);
            for(int y=100;y<160;y++)for(int x=800;x<950;x++){
                int value=(x*47+y*89+x*y*13)&255;image.setPixel(x,y,0xff000000|value*0x010101);
            }
            io.github.adkiller.learning.LearningBuffer.publish(image,frame);
            check(io.github.adkiller.learning.LearningBuffer.available(),"Memory-only learning frame not published");
        });
        Activity learning=startActivitySync(new Intent(getTargetContext(),io.github.adkiller.ui.LearningActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            waitForIdleSync();
            runOnMainSync(()->{
                check((learning.getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_SECURE)!=0,"Preview is not secure");
                check(!io.github.adkiller.learning.LearningBuffer.available(),"Screenshot was not transferred once");
                android.widget.Button next=learning.findViewById(R.id.learning_next);
                android.widget.Button save=learning.findViewById(R.id.learning_save);
                check(next!=null && save!=null,"Learning controls missing");
                check(!save.isEnabled(),"Draft saving enabled without a selected target");
                android.widget.Button visual=learning.findViewById(R.id.learning_visual);
                check(visual!=null && !visual.isEnabled(),"Visual analysis enabled without a selected ROI");
                check(visual.getText().equals(learning.getString(R.string.learn_visual_analyze)),"Visual control not localized");
                io.github.adkiller.ui.LearningPreviewView image=findLearningImage(learning.getWindow().getDecorView());
                check(image!=null && image.getWidth()>0 && image.getHeight()>0,"Learning image did not lay out");
                float scale=Math.min(image.getWidth()/1000f,image.getHeight()/2000f);
                float x=(image.getWidth()-1000*scale)/2+875*scale;
                float y=(image.getHeight()-2000*scale)/2+130*scale;
                long time=android.os.SystemClock.uptimeMillis();
                android.view.MotionEvent touch=android.view.MotionEvent.obtain(time,time,android.view.MotionEvent.ACTION_DOWN,x,y,0);
                image.dispatchTouchEvent(touch);touch.recycle();
                check(save.isEnabled(),"Touch coordinate did not select the safe screenshot target");
                touch=android.view.MotionEvent.obtain(time,time,android.view.MotionEvent.ACTION_CANCEL,x,y,0);
                image.dispatchTouchEvent(touch);touch.recycle();
                check(!save.isEnabled(),"Canceled preview touch left a stale draft target");
                next.performClick();check(save.isEnabled(),"Safe candidate did not enable disabled-draft creation");
                check(visual.isEnabled(),"Selected candidate did not enable image check");visual.performClick();
                check(!visual.isEnabled(),"Image check queued duplicate work");
            });
            long visualDeadline=android.os.SystemClock.elapsedRealtime()+5000;boolean[] visualReady={false};
            while(!visualReady[0] && android.os.SystemClock.elapsedRealtime()<visualDeadline){
                runOnMainSync(()->{
                    CharSequence status=((android.widget.TextView)learning.findViewById(R.id.learning_visual_status)).getText();
                    visualReady[0]=status.equals(learning.getString(R.string.learn_visual_report,1,1))
                            || status.equals(learning.getString(R.string.learn_visual_incomplete));
                });
                if(!visualReady[0])android.os.SystemClock.sleep(50);
            }
            runOnMainSync(()->{
                android.widget.TextView visualResult=learning.findViewById(R.id.learning_visual_status);
                check(visualReady[0],"Visual ROI check did not finish: "+visualResult.getText());
                if(visualResult.getText().equals(learning.getString(R.string.learn_visual_report,1,1))){
                    check("NONE".equals(visualResult.getTag()),"Completed image report carried a failure");
                }else{
                    // A wall-clock deadline may legitimately expire on a contended emulator. Only
                    // TIME is accepted here; read/operation/cancellation/busy failures still fail.
                    check("TIME".equals(visualResult.getTag()),"Unexpected image failure: "+visualResult.getTag());
                    check(visualResult.getText().equals(learning.getString(R.string.learn_visual_incomplete)),"Timeout was reported as a successful recognition");
                }
                check(((android.widget.Button)learning.findViewById(R.id.learning_visual)).isEnabled(),"Completed or timed-out check left the control stuck");
                System.out.println("INFO: private frozen ROI preview outcome="+visualResult.getTag());
                check(store.load().rules.isEmpty() && !store.load().master,"Recognition saved/enabled automation");
                android.widget.Button visual=learning.findViewById(R.id.learning_visual);visual.performClick();
                ((android.widget.Button)learning.findViewById(R.id.learning_next)).performClick();
                check(visualResult.getText().equals(learning.getString(R.string.learn_visual_idle)),"Changed candidate retained stale analysis");
            });
            android.os.SystemClock.sleep(200);
            runOnMainSync(()->{
                check(((android.widget.TextView)learning.findViewById(R.id.learning_visual_status)).getText()
                        .equals(learning.getString(R.string.learn_visual_idle)),"Canceled visual result overwrote current selection");
                ((android.widget.Button)learning.findViewById(R.id.learning_save)).performClick();
            });
            waitForIdleSync();
            io.github.adkiller.data.Config saved=store.load();
            check(!saved.master && saved.rules.size()==1,"Learning changed master state or failed to save exactly one draft");
            io.github.adkiller.core.Rule draft=saved.rules.get(0);
            check(!draft.enabled && draft.textOnly && draft.viewId.equals(target.viewId) && draft.label.equals(target.label),"Learned rule was broadened or enabled");
            check(saved.enabledApps.size()==1 && saved.whitelist.isEmpty(),"Learning expanded application scope");
        } finally {runOnMainSync(learning::finish);runOnMainSync(io.github.adkiller.learning.LearningBuffer::clear);}
        runOnMainSync(()->{
            Bitmap discard=Bitmap.createBitmap(1000,2000,Bitmap.Config.ARGB_8888);
            io.github.adkiller.learning.LearningBuffer.publish(discard,frame);
            io.github.adkiller.learning.LearningBuffer.clear();
            check(discard.isRecycled() && !io.github.adkiller.learning.LearningBuffer.available(),"Unconsumed screenshot was not cleared");
        });
        VisualReferenceProbe.run(this);
        RoiComponentsProbe.run(this);
    }
    private static io.github.adkiller.ui.LearningPreviewView findLearningImage(View view) {
        if(view instanceof io.github.adkiller.ui.LearningPreviewView)return (io.github.adkiller.ui.LearningPreviewView)view;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){
            io.github.adkiller.ui.LearningPreviewView found=findLearningImage(((ViewGroup)view).getChildAt(i));if(found!=null)return found;
        }
        return null;
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
