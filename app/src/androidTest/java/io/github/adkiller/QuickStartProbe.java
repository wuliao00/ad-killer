package io.github.adkiller;

import android.app.Activity;
import android.content.SharedPreferences;
import android.widget.Button;
import android.widget.TextView;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;
import io.github.adkiller.data.PrivateDnsJournal;
import io.github.adkiller.core.Rule;
import io.github.adkiller.service.EngineHostService;
import java.util.Map;
import java.util.Objects;

/** Real home action/navigation/pause only. Does not grant permission or pretend to start Shizuku. */
final class QuickStartProbe {
    static void run(UiSmokeInstrumentation test,Activity activity)throws Exception{
        SharedPreferences prefs=activity.getSharedPreferences("local",0);Map<String,?> original=prefs.getAll();
        String dns=new PrivateDnsJournal(activity).read();Store store=new Store(activity);
        java.lang.reflect.Method render=activity.getClass().getDeclaredMethod("render");render.setAccessible(true);
        try{
            Config config=new Config();config.privileged=true;
            config.whitelist.add("com.example.safe");config.advancedApps.add("com.example.existing");
            config.rules.add(new Rule("untouched","com.example.test","跳过广告","",false));store.save(config);
            String before=store.load().toJson().toString();
            onMain(test,()->{
                activity.findViewById(R.id.nav_home).performClick();render.invoke(activity);
                Button start=activity.findViewById(R.id.master_toggle);
                check(start.getText().toString().equals(activity.getString(R.string.bulk_start)),"Primary start label is not localized");
                check(((TextView)activity.findViewById(R.id.home_next_step)).getText().toString().equals(activity.getString(R.string.bulk_first_hint)),"Empty scope has no clear next step");
                check(start.getMinHeight()>=60*activity.getResources().getDisplayMetrics().density-1,"Primary action below 60dp");
                activity.findViewById(R.id.home_start_selected).performClick();check(activity.findViewById(R.id.nav_apps).isSelected(),"Start did not direct empty scope to app selection");
            });test.waitForIdleSync();
            check(before.equals(store.load().toJson().toString()),"Empty-scope action changed rules/grants/master");

            Config noRules=store.load();noRules.enabledApps.add("com.example.test");noRules.builtin=false;store.save(noRules);
            String noRulesBefore=store.load().toJson().toString();
            onMain(test,()->{
                activity.findViewById(R.id.nav_home).performClick();render.invoke(activity);
                check(((TextView)activity.findViewById(R.id.home_next_step)).getText().toString().equals(activity.getString(R.string.bulk_first_hint)),"Bulk scope confirmation is missing");
                activity.findViewById(R.id.home_start_selected).performClick();
                check(activity.findViewById(R.id.nav_rules).isSelected(),"Start did not direct empty rule set to rules");
            });test.waitForIdleSync();
            check(noRulesBefore.equals(store.load().toJson().toString()),"Start silently enabled builtin/imported rules or advanced mode");

            // Active configuration is a display fixture, not an actual connected engine.
            Config paused=store.load();paused.master=true;store.save(paused);
            onMain(test,()->{
                activity.findViewById(R.id.nav_home).performClick();render.invoke(activity);
                Button action=activity.findViewById(R.id.master_toggle);
                check(action.getText().toString().equals(activity.getString(R.string.start_pause)),"Pause action hidden when permissions/rules missing");
                check(action.isSelected(),"Button state does not reflect configured switch");action.performClick();
                check(((Button)activity.findViewById(R.id.master_toggle)).getText().toString().equals(activity.getString(R.string.bulk_start)),"Pause did not restore primary start label");
            });test.waitForIdleSync();
            Config after=store.load();paused.master=false;
            check(!after.master && paused.toJson().toString().equals(after.toJson().toString()),"Pause changed scope/rules/builtin/advanced grants");
            check(!EngineHostService.started && !EngineHostService.running,"Navigation/pause started privileged host");
            check(Objects.equals(dns,new PrivateDnsJournal(activity).read()),"Home actions changed DNS recovery");
        }finally{
            SharedPreferences.Editor restore=prefs.edit().clear();
            for(Map.Entry<String,?> entry:original.entrySet()){
                Object value=entry.getValue();String key=entry.getKey();
                if(value instanceof String)restore.putString(key,(String)value);else if(value instanceof Boolean)restore.putBoolean(key,(Boolean)value);
                else if(value instanceof Long)restore.putLong(key,(Long)value);else if(value instanceof Integer)restore.putInt(key,(Integer)value);
                else if(value instanceof Float)restore.putFloat(key,(Float)value);else throw new AssertionError("Unexpected test preference type");
            }
            check(restore.commit(),"Could not restore home UI fixture");
            onMain(test,()->{activity.findViewById(R.id.nav_home).performClick();render.invoke(activity);});
        }
    }
    private interface Work{void run()throws Exception;}
    private static void onMain(UiSmokeInstrumentation test,Work work)throws Exception{
        Throwable[] error={null};test.runOnMainSync(()->{try{work.run();}catch(Throwable failure){error[0]=failure;}});
        if(error[0]!=null)throw new AssertionError(error[0]);
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
