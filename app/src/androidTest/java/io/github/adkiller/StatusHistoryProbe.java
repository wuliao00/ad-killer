package io.github.adkiller;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import io.github.adkiller.core.EngineStatus;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;
import io.github.adkiller.ui.EngineStatusUi;
import io.github.adkiller.ui.MainActivity;
import io.github.adkiller.service.EngineHostService;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.DateFormat;
import java.util.Date;
import java.util.Map;

/** UI-only stored diagnostics, no Shizuku authorization, service start or PendingIntent execution. */
final class StatusHistoryProbe {
    static void run(UiSmokeInstrumentation test,Activity activity)throws Exception{
        SharedPreferences prefs=activity.getSharedPreferences("local",0);Map<String,?> before=prefs.getAll();
        Store store=new Store(activity);String dnsBefore=new io.github.adkiller.data.PrivateDnsJournal(activity).read();
        check(!EngineHostService.started && !EngineHostService.running,"Unexpected live privileged engine in UI fixture");
        java.lang.reflect.Method render=MainActivity.class.getDeclaredMethod("render");render.setAccessible(true);
        java.lang.reflect.Method history=MainActivity.class.getDeclaredMethod("historyDialog");history.setAccessible(true);
        AlertDialog[] current={null};
        try{
            main(test,()->{
                Config config=store.load();config.master=false;config.privileged=true;store.save(config);
                activity.findViewById(R.id.nav_home).performClick();
            });test.waitForIdleSync();
            String fixed=store.load().toJson().toString();long revision=store.load().localRevision;
            for(EngineStatus state:EngineStatus.values()){
                String diagnostic=state==EngineStatus.UNKNOWN?"运行中 · unrecognized extension":state.diagnostic;
                main(test,()->{
                    store.engineStatus(diagnostic);render.invoke(activity);
                    int expected=activity.getResources().getIdentifier("engine_status_"+state.name().toLowerCase(java.util.Locale.ROOT),"string",activity.getPackageName());
                    check(expected!=0 && EngineStatusUi.text(activity,diagnostic).equals(activity.getString(expected)),"Engine state mapped to wrong resource: "+state);
                    check(contains(activity.getWindow().getDecorView(),activity.getString(R.string.home_shizuku)+activity.getString(expected)),"Overview did not localize engine status: "+state);
                    check(!activity.findViewById(R.id.master_toggle).isSelected() && ((Button)activity.findViewById(R.id.master_toggle)).getText().toString().equals(activity.getString(R.string.start_one_tap)),"Status display enabled master or hid the start action");
                    check(contains(activity.getWindow().getDecorView(),activity.getString(R.string.home_paused)),"Stored running diagnostic became active authorization");
                    check(diagnostic.equals(store.engineStatus()),"Display overwrote raw diagnostic");
                });
            }
            JSONArray rows=new JSONArray();
            for(int i=0;i<5;i++){
                JSONObject row=new JSONObject().put("time",1700000000000L+i*1000).put("package","com.example.history"+i).put("success",i!=1 && i!=3);
                if(i<2)row.put("verification","two-absence-v1");else if(i==4)row.put("verification","future-version");rows.put(row);
            }
            String fixture=rows.toString();main(test,()->{
                check(prefs.edit().putString("events",fixture).commit(),"Cannot write history fixture");current[0]=(AlertDialog)history.invoke(activity);
                View root=current[0].getWindow().getDecorView();
                for(int id:new int[]{R.string.history_verification_hint,R.string.history_outcome_confirmed,R.string.history_outcome_unconfirmed,
                        R.string.history_outcome_legacy_accepted,R.string.history_outcome_legacy_rejected,R.string.history_outcome_unknown})
                    check(contains(root,activity.getString(id)),"Unlocalized history outcome: "+id);
                for(int i=0;i<5;i++)check(contains(root,"com.example.history"+i),"History package identifier changed");
                DateFormat format=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.MEDIUM,activity.getResources().getConfiguration().getLocales().get(0));
                check(contains(root,format.format(new Date(1700000000000L))),"Date ignored Activity locale");
                check(fixture.equals(prefs.getString("events",null)),"Viewing history rewrote raw records");current[0].cancel();
            });test.waitForIdleSync();
            for(String source:new String[]{"[{\"time\":0,\"package\":\"com.example.video\",\"success\":\"true\"}]","[]"}){
                main(test,()->{
                    check(prefs.edit().putString("events",source).commit(),"Cannot write history error fixture");current[0]=(AlertDialog)history.invoke(activity);
                    check(contains(current[0].getWindow().getDecorView(),activity.getString(source.equals("[]")?R.string.history_empty:R.string.history_unreadable)),"History empty/read-failure states conflated");
                    check(source.equals(prefs.getString("events",null)),"Reading failed history deleted data");current[0].cancel();
                });test.waitForIdleSync();
            }
            check(fixed.equals(store.load().toJson().toString()) && revision==store.load().localRevision,"Reading status/history changed config or revision");
            check(java.util.Objects.equals(dnsBefore,new io.github.adkiller.data.PrivateDnsJournal(activity).read()),"Reading history changed DNS record");
            check(!EngineHostService.started && !EngineHostService.running,"Display started a privileged service");
        }finally{
            main(test,()->{
                if(current[0]!=null)current[0].dismiss();SharedPreferences.Editor restore=prefs.edit();
                for(String key:new String[]{"config","configVersion","events","engineStatus"}){
                    Object value=before.get(key);
                    if(value==null)restore.remove(key);else if(value instanceof Long)restore.putLong(key,(Long)value);
                    else if(value instanceof String)restore.putString(key,(String)value);else throw new AssertionError("Unexpected fixture type");
                }
                check(restore.commit(),"Cannot restore display fixtures");render.invoke(activity);
            });test.waitForIdleSync();
            check(before.equals(prefs.getAll()),"Status/history UI left private state changed");
        }
    }
    private static boolean contains(View view,String text){
        if(view instanceof TextView && ((TextView)view).getText().toString().contains(text))return true;
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)if(contains(((ViewGroup)view).getChildAt(i),text))return true;
        return false;
    }
    private interface Work{void run()throws Exception;}
    private static void main(UiSmokeInstrumentation test,Work work)throws Exception{
        Throwable[] error={null};test.runOnMainSync(()->{try{work.run();}catch(Throwable failure){error[0]=failure;}});
        if(error[0]!=null)throw new AssertionError(error[0]);
    }
    private static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
}
