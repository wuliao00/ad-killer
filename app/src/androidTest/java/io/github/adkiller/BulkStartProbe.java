package io.github.adkiller;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.widget.TextView;
import io.github.adkiller.core.BulkAppSelection;
import io.github.adkiller.core.Rule;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;
import io.github.adkiller.data.PrivateDnsJournal;
import io.github.adkiller.service.EngineHostService;
import java.util.*;

/** Actual bulk dialog cancel/stale/confirm at each UI locale. Confirms selection only, never starts engines. */
final class BulkStartProbe {
    static void run(UiSmokeInstrumentation test,Activity activity)throws Exception{
        SharedPreferences prefs=activity.getSharedPreferences("local",0);Map<String,?> original=prefs.getAll();
        Store store=new Store(activity);String dns=new PrivateDnsJournal(activity).read();
        java.lang.reflect.Field complete=activity.getClass().getDeclaredField("appsComplete");complete.setAccessible(true);
        long end=android.os.SystemClock.elapsedRealtime()+5000;boolean[] ready={false};
        do{
            onMain(test,()->ready[0]=complete.getBoolean(activity));
            if(!ready[0])android.os.SystemClock.sleep(40);
        }while(!ready[0] && android.os.SystemClock.elapsedRealtime()<end);
        check(ready[0],"Actual launcher-app list not complete");
        List<String> visible=new ArrayList<>();
        for(ResolveInfo info:activity.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0))
            if(!activity.getPackageName().equals(info.activityInfo.packageName))visible.add(info.activityInfo.packageName);
        java.lang.reflect.Method method=activity.getClass().getDeclaredMethod("bulkAppsDialog",boolean.class);method.setAccessible(true);
        AlertDialog[] dialog={null};
        try{
            Config config=new Config();config.master=false;config.builtin=false;config.enabledApps.add("com.example.previous");
            config.whitelist.add("io.github.adkiller.fixture");
            config.rules.add(new Rule("bulk-disabled","io.github.adkiller.fixture","跳过广告","",false));store.save(config);
            Map<String,?> before=prefs.getAll();int count=BulkAppSelection.additions(visible,activity.getPackageName(),store.load()).size();
            onMain(test,()->{
                dialog[0]=(AlertDialog)method.invoke(activity,true);check(dialog[0]!=null,"Bulk dialog missing");
                TextView message=dialog[0].findViewById(android.R.id.message);
                check(message!=null && message.getText().toString().equals(activity.getString(R.string.bulk_notice,count)),"Bulk snapshot/risk disclosure not localized");
                check(dialog[0].getButton(AlertDialog.BUTTON_POSITIVE).getText().toString().equals(activity.getString(R.string.bulk_confirm_start)),"Bulk primary action not localized");
                dialog[0].cancel();
            });test.waitForIdleSync();check(before.equals(prefs.getAll()),"Cancel changed scope/builtin/consent/preferences");

            onMain(test,()->dialog[0]=(AlertDialog)method.invoke(activity,false));
            Config changed=store.load();changed.whitelist.add("com.example.changed");store.save(changed);String stale=store.load().toJson().toString();
            onMain(test,()->dialog[0].getButton(AlertDialog.BUTTON_POSITIVE).performClick());test.waitForIdleSync();
            check(stale.equals(store.load().toJson().toString()) && !store.load().bulkScopeConfirmed,"Stale dialog overwrote new config/whitelist");

            Config expected=store.load();BulkAppSelection.apply(visible,activity.getPackageName(),expected);
            onMain(test,()->{
                dialog[0]=(AlertDialog)method.invoke(activity,false);
                check(dialog[0].getButton(AlertDialog.BUTTON_POSITIVE).getText().toString().equals(activity.getString(R.string.bulk_confirm)),"Selection-only action mislabeled as engine start");
                dialog[0].getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            });test.waitForIdleSync();Config after=store.load();
            check(expected.toJson().toString().equals(after.toJson().toString()),"Bulk confirmation did not use actual filtered app snapshot");
            check(!after.master && after.builtin && after.bulkScopeConfirmed,"Selection-only confirmation started engine or failed to enable builtin");
            check(!after.enabledApps.contains("io.github.adkiller.fixture") && after.whitelist.contains("io.github.adkiller.fixture"),"Bulk selection bypassed whitelist");
            check(!after.rules.get(0).enabled && after.advancedApps.isEmpty() && after.videoApps.isEmpty() && !after.privileged && !after.manualExit,"Bulk selection granted imported/advanced/video/privileged/BACK behavior");
            check(!EngineHostService.started && !EngineHostService.running,"Selection-only confirmation started Shizuku host");
            check(Objects.equals(dns,new PrivateDnsJournal(activity).read()),"Bulk dialog changed DNS recovery");
        }finally{
            onMain(test,()->{if(dialog[0]!=null)dialog[0].dismiss();});
            SharedPreferences.Editor restore=prefs.edit().clear();
            for(Map.Entry<String,?> entry:original.entrySet()){
                Object value=entry.getValue();String key=entry.getKey();
                if(value instanceof String)restore.putString(key,(String)value);else if(value instanceof Boolean)restore.putBoolean(key,(Boolean)value);
                else if(value instanceof Long)restore.putLong(key,(Long)value);else if(value instanceof Integer)restore.putInt(key,(Integer)value);
                else if(value instanceof Float)restore.putFloat(key,(Float)value);else throw new AssertionError("Unexpected preference type");
            }
            check(restore.commit(),"Could not restore bulk test preferences");
        }
    }
    private interface Work{void run()throws Exception;}
    private static void onMain(UiSmokeInstrumentation test,Work work)throws Exception{
        Throwable[] error={null};test.runOnMainSync(()->{try{work.run();}catch(Throwable failure){error[0]=failure;}});
        if(error[0]!=null)throw new AssertionError(error[0]);
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
