package io.github.adkiller;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.LocaleManager;
import android.os.Build;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import io.github.adkiller.core.*;
import io.github.adkiller.data.*;
import io.github.adkiller.ui.*;
import java.util.Map;
import java.util.Objects;

/** Actual API26 local-context / API33+ platform app-locale changes, not merely synthetic Resources. */
final class LocaleProbe {
    static void run(UiSmokeInstrumentation test)throws Exception{
        UiLanguage original=AppLanguage.choice(test.getTargetContext());
        SharedPreferences prefs=test.getTargetContext().getSharedPreferences("local",0);
        Map<String,?> originalPreferences=prefs.getAll();
        String dnsRecord=new PrivateDnsJournal(test.getTargetContext()).read();
        try{
            for(UiLanguage language:new UiLanguage[]{UiLanguage.CHINESE,UiLanguage.ENGLISH,UiLanguage.JAPANESE,UiLanguage.SYSTEM}){
                Store store=new Store(test.getTargetContext());Config fixture=new Config();fixture.master=true;
                fixture.enabledApps.add("com.example.video");fixture.whitelist.add("com.example.safe");
                fixture.rules.add(new Rule("locale-fixed","com.example.video","跳过广告","com.example.video:id/skip",false));
                check(prefs.edit().remove("consent_v2").commit(),"Could not initialize consent fixture");
                store.save(fixture);String before=prefs.getString("config",null);long revision=store.load().localRevision;
                boolean consent=store.consented();
                onMain(test,()->AppLanguage.select(test.getTargetContext(),language));
                awaitChoice(test,language);
                Activity main=test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
                try{
                    test.waitForIdleSync();
                    onMain(test,()->{
                        assertActivityLocale(test,main,language);
                        check(main.findViewById(R.id.master_toggle).getContentDescription().equals(main.getString(R.string.home_toggle_accessibility)),"Unlocalized toggle description");
                        check(contains(main.getWindow().getDecorView(),main.getString(R.string.nav_home)),"Localized navigation missing");
                        check(contains(main.getWindow().getDecorView(),main.getString(R.string.home_toggle)),"Localized overview missing");
                        check(main.getString(R.string.learn_coordinates,875,130,.875,.065).contains("875"),"Broken coordinate format");
                        if(language==UiLanguage.ENGLISH)check(main.getString(R.string.home_toggle).equals("Auto-skip"),"English did not apply to Activity");
                        if(language==UiLanguage.JAPANESE)check(main.getString(R.string.home_toggle).equals("自動スキップ"),"Japanese did not apply to Activity");
                        if(language==UiLanguage.CHINESE)check(main.getString(R.string.home_toggle).equals("自动跳过"),"Chinese did not apply to Activity");
                    });
                    check(Objects.equals(before,prefs.getString("config",null)) && revision==store.load().localRevision,"Language mutated automation config/revision");
                    check(consent==store.consented(),"Language changed disclosure consent");
                    check(Objects.equals(dnsRecord,new PrivateDnsJournal(test.getTargetContext()).read()),"Language changed DNS recovery record");
                    exerciseConsent(test,main,store);
                }finally{onMain(test,main::finish);test.waitForIdleSync();}
                // Resource localization cannot translate or enable the saved Chinese matching literal.
                test.exerciseLearningPreview();
            }
        }finally{
            // Restore fixture preferences even when restoring/verifying the platform locale fails.
            try{
                onMain(test,()->AppLanguage.select(test.getTargetContext(),original));awaitChoice(test,original);
                Activity restored=test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
                try{test.waitForIdleSync();onMain(test,()->assertActivityLocale(test,restored,original));}
                finally{onMain(test,restored::finish);test.waitForIdleSync();}
            }finally{
                onMain(test,io.github.adkiller.learning.LearningBuffer::clear);
                SharedPreferences.Editor restore=prefs.edit().clear();
                for(Map.Entry<String,?> entry:originalPreferences.entrySet()){
                    Object value=entry.getValue();String key=entry.getKey();
                    if(value instanceof String)restore.putString(key,(String)value);else if(value instanceof Boolean)restore.putBoolean(key,(Boolean)value);
                    else if(value instanceof Long)restore.putLong(key,(Long)value);else if(value instanceof Integer)restore.putInt(key,(Integer)value);
                    else if(value instanceof Float)restore.putFloat(key,(Float)value);else throw new AssertionError("Unknown test preference type");
                }
                check(restore.commit(),"Could not restore test preferences");
            }
        }
    }
    private static void exerciseConsent(UiSmokeInstrumentation test,Activity activity,Store store)throws Exception{
        java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("consentDialog",Runnable.class);
        method.setAccessible(true);
        java.util.concurrent.atomic.AtomicInteger continued=new java.util.concurrent.atomic.AtomicInteger();
        // This callback intentionally does not open Settings or enable an engine.
        Runnable next=()->continued.incrementAndGet();
        AlertDialog[] current=new AlertDialog[1];
        try{
            for(int operation=0;operation<3;operation++){
                onMain(test,()->{
                    try{current[0]=(AlertDialog)method.invoke(activity,next);}
                    catch(ReflectiveOperationException error){throw new AssertionError(error);}
                });
                test.waitForIdleSync();
                final int choice=operation;
                onMain(test,()->{
                    AlertDialog dialog=current[0];
                    TextView message=dialog.findViewById(android.R.id.message);
                    check(message!=null && message.getText().toString().equals(activity.getString(R.string.consent_body)),"Consent disclosure missing or not localized");
                    check(dialog.getButton(AlertDialog.BUTTON_NEGATIVE).getText().toString().equals(activity.getString(R.string.consent_decline)),"Decline label not localized");
                    check(dialog.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString().equals(activity.getString(R.string.consent_accept)),"Agreement label not localized");
                    if(choice==0)dialog.cancel();
                    else dialog.getButton(choice==1?AlertDialog.BUTTON_NEGATIVE:AlertDialog.BUTTON_POSITIVE).performClick();
                });
                test.waitForIdleSync();
                check(store.consented()==(operation==2),"Dismissal/decline granted consent or explicit agreement failed");
                check(continued.get()==(operation==2?1:0),"Unexpected consent continuation");
                if(operation>0)check(!store.load().master,"Consent interaction enabled automation");
                Config config=store.load();
                check(config.enabledApps.contains("com.example.video") && config.whitelist.contains("com.example.safe")
                        && config.rules.size()==1 && config.rules.get(0).label.equals("跳过广告") && !config.rules.get(0).enabled,
                        "Consent interaction changed app scope or matching literal");
            }
        }finally{onMain(test,()->{if(current[0]!=null)current[0].dismiss();});}
    }
    private static void onMain(UiSmokeInstrumentation test,Runnable action){
        // Instrumentation.runOnMainSync does not forward unchecked failures to its caller.
        // Report an assertion on the instrumentation thread, so finally can restore fixtures/locales.
        java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
        test.runOnMainSync(()->{try{action.run();}catch(Throwable error){failure.set(error);}});
        if(failure.get()!=null)throw new AssertionError(failure.get());
    }
    private static String expectedLanguage(UiSmokeInstrumentation test,UiLanguage language){
        // Resources.getSystem() is process-local and is not authoritative for device preferences on API33+.
        return language==UiLanguage.SYSTEM?(Build.VERSION.SDK_INT>=33
                ?test.getTargetContext().getSystemService(LocaleManager.class).getSystemLocales().get(0).getLanguage()
                :Resources.getSystem().getConfiguration().getLocales().get(0).getLanguage())
                :java.util.Locale.forLanguageTag(language.tag).getLanguage();
    }
    private static void assertActivityLocale(UiSmokeInstrumentation test,Activity activity,UiLanguage language){
        String expected=expectedLanguage(test,language);
        String actual=activity.getResources().getConfiguration().getLocales().get(0).getLanguage();
        check(expected.equals(actual),"Activity locale mismatch: "+language+", expected="+expected+", actual="+actual);
    }
    private static void awaitChoice(UiSmokeInstrumentation test,UiLanguage language){
        // LocaleManager updates stopped app Activities on next launch. Instrumentation's target Context
        // can retain a stale Configuration; waiting for it before launching falsely times out.
        // Verify the stored request here, then assert effective resources on every launched Activity.
        long until=SystemClock.elapsedRealtime()+8000;
        while(SystemClock.elapsedRealtime()<until){
            test.waitForIdleSync();
            if(AppLanguage.choice(test.getTargetContext())==language)return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Application locale request timed out: "+language);
    }
    private static boolean contains(View view,String text){
        if(view instanceof TextView && ((TextView)view).getText().toString().equals(text))return true;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)if(contains(((ViewGroup)view).getChildAt(i),text))return true;
        return false;
    }
    private static void check(boolean condition,String reason){if(!condition)throw new AssertionError(reason);}
}
