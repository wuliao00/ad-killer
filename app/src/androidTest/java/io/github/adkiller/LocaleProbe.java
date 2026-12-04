package io.github.adkiller;

import android.app.Activity;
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
                store.save(fixture);String before=prefs.getString("config",null);long revision=store.load().localRevision;
                boolean consent=store.consented();
                test.runOnMainSync(()->AppLanguage.select(test.getTargetContext(),language));
                awaitLocale(test,language);
                Activity main=test.startActivitySync(new Intent(test.getTargetContext(),MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
                try{
                    test.waitForIdleSync();
                    test.runOnMainSync(()->{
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
                }finally{test.runOnMainSync(main::finish);test.waitForIdleSync();}
                // Resource localization cannot translate or enable the saved Chinese matching literal.
                test.exerciseLearningPreview();
            }
        }finally{
            // Restore fixture preferences even when restoring/verifying the platform locale fails.
            try{
                test.runOnMainSync(()->AppLanguage.select(test.getTargetContext(),original));awaitLocale(test,original);
            }finally{
            test.runOnMainSync(io.github.adkiller.learning.LearningBuffer::clear);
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
    private static void awaitLocale(UiSmokeInstrumentation test,UiLanguage language){
        // Resources.getSystem() is process-local and can reflect the previous app override on API33+.
        // LocaleManager is the authoritative device preference, independent of this app's override.
        String expected=language==UiLanguage.SYSTEM?(Build.VERSION.SDK_INT>=33
                ?test.getTargetContext().getSystemService(LocaleManager.class).getSystemLocales().get(0).getLanguage()
                :Resources.getSystem().getConfiguration().getLocales().get(0).getLanguage())
                :java.util.Locale.forLanguageTag(language.tag).getLanguage();
        long until=SystemClock.elapsedRealtime()+8000;
        String actual="",choice="";
        while(SystemClock.elapsedRealtime()<until){
            test.waitForIdleSync();
            actual=AppLanguage.wrap(test.getTargetContext()).getResources().getConfiguration().getLocales().get(0).getLanguage();
            choice=AppLanguage.choice(test.getTargetContext()).name();
            if(expected.equals(actual) && choice.equals(language.name()))return;
            SystemClock.sleep(100);
        }
        throw new AssertionError("Application locale transition timed out: "+language+", expected="+expected+", actual="+actual+", choice="+choice);
    }
    private static boolean contains(View view,String text){
        if(view instanceof TextView && ((TextView)view).getText().toString().equals(text))return true;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)if(contains(((ViewGroup)view).getChildAt(i),text))return true;
        return false;
    }
    private static void check(boolean condition,String reason){if(!condition)throw new AssertionError(reason);}
}
