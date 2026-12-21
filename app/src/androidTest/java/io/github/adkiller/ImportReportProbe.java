package io.github.adkiller;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.widget.TextView;
import io.github.adkiller.core.*;
import io.github.adkiller.ui.ImportReportUi;
import io.github.adkiller.ui.MainActivity;
import java.util.*;
import org.json.*;

/** Synthetic report presentation only. No append, engine, browser, permission or capture action. */
final class ImportReportProbe {
    static void run(UiSmokeInstrumentation test,Activity activity)throws Exception{
        SharedPreferences prefs=test.getTargetContext().getSharedPreferences("local",0);
        Object previous=prefs.getAll().get("lastImportReport");
        Map<String,?> original=prefs.getAll();
        String dns=new io.github.adkiller.data.PrivateDnsJournal(test.getTargetContext()).read();
        char[] oversizedChars=new char[65537];Arrays.fill(oversizedChars,' ');String oversizedRaw=new String(oversizedChars);
        RuleImport.Report fixture=RuleImport.parse("{name:'原始来源',version:42,apps:[{id:'com.example.video',groups:[{rules:[\"[text='跳过广告']\"]}]}]}",Collections.emptyList());
        String[] diagnostics={"全局组不转换为全应用点击","无效或非普通应用包名","不在本机可启动应用列表，未转换",
            "含未实现的条件/关联/版本名称/位置或动作链，整条跳过","含未实现的优先/强制调度或无效排序，整条跳过","非控件 click 动作不执行",
            "多节点 matches / anyMatches / 缺失选择器不降级","达到 2000 条容量，未静默截断","选择器或上下文超出已实现安全子集",
            "共享组含悬空/重复/多跳/重置差异/未实现条件或超预算，整组跳过","李跳跳包名哈希未解析或碰撞：不猜测包名",
            "李跳跳存在未支持的应用行为设置","李跳跳弹窗/条件动作尚不支持","李跳跳仅接收 =精确跳过文字，不扩大包含/ID/组合匹配"};
        for(int i=0;i<diagnostics.length;i++){fixture.reasons.put(diagnostics[i],i+1);fixture.skipped+=i+1;}
        fixture.reasons.put("private-unknown-reason",7);fixture.skipped+=7;
        JSONObject summary=fixture.summary();String raw=summary.toString(2);
        try{
            check(prefs.edit().putString("lastImportReport",raw).commit(),"Could not set report fixture");
            Map<String,?> before=prefs.getAll();
            AlertDialog dialog=open(test,activity,"importReportDialog",new Class<?>[0]);
            try{
                main(test,()->{
                    String text=message(dialog);ImportReportDisplay.Result decoded=ImportReportDisplay.read(raw);
                    check(text.equals(ImportReportUi.text(activity,decoded)),"Report panel did not use typed localized presentation");
                    check(text.contains(activity.getString(R.string.report_source,"原始来源",42)),"Source name/version lost");
                    check(text.contains("com.example.video"),"Package data translated or omitted");
                    Set<Integer> resources=new HashSet<>();
                    for(ImportReportDisplay.Reason reason:ImportReportDisplay.Reason.values()){
                        int resource=ImportReportUi.reasonResource(reason);check(resources.add(resource),"Reason labels collapsed");
                        check(text.contains(activity.getString(resource)),"Unlocalized/missing reason: "+reason);
                    }
                    check(!text.contains("private-unknown-reason"),"Unknown diagnostic text echoed in summary");
                    check(dialog.getButton(AlertDialog.BUTTON_NEUTRAL).getText().equals(activity.getString(R.string.report_raw_action)),"Raw diagnostic action not localized");
                    dialog.cancel();
                });
            }finally{main(test,dialog::dismiss);}
            check(before.equals(prefs.getAll()),"Reading/canceling report mutated private preferences");
            AlertDialog rawDialog=open(test,activity,"rawImportReportDialog",new Class<?>[]{String.class},raw);
            try{main(test,()->{
                check(message(rawDialog).equals(activity.getString(R.string.report_raw_notice)+raw),"Raw diagnostics translated or rewritten");
                rawDialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            });}finally{main(test,rawDialog::dismiss);}
            check(before.equals(prefs.getAll()),"Reading raw diagnostics changed state");
            for(ImportReportDisplay.Format format:ImportReportDisplay.Format.values())
                check(activity.getString(ImportReportUi.formatResource(format)).length()>0,"Missing format label");
            for(ImportReportDisplay.Filter filter:ImportReportDisplay.Filter.values())
                check(activity.getString(ImportReportUi.filterResource(filter)).length()>0,"Missing filter label");
            for(String invalid:new String[]{"not-json",oversizedRaw}){
                check(prefs.edit().putString("lastImportReport",invalid).commit(),"Could not set unreadable fixture");
                Map<String,?> unchanged=prefs.getAll();AlertDialog unreadable=open(test,activity,"importReportDialog",new Class<?>[0]);
                try{main(test,()->{check(message(unreadable).equals(activity.getString(R.string.report_unreadable)),"Unreadable report shown as empty/success");unreadable.cancel();});}
                finally{main(test,unreadable::dismiss);}
                check(unchanged.equals(prefs.getAll()),"Unreadable report was rewritten or removed");
            }
            AlertDialog oversized=open(test,activity,"rawImportReportDialog",new Class<?>[]{String.class},oversizedRaw);
            try{main(test,()->{check(message(oversized).equals(activity.getString(R.string.report_raw_too_large)),"Oversized raw report silently truncated");oversized.cancel();});}
            finally{main(test,oversized::dismiss);}
            check(prefs.edit().remove("lastImportReport").commit(),"Could not remove report fixture");
            AlertDialog absent=open(test,activity,"importReportDialog",new Class<?>[0]);
            try{main(test,()->{check(message(absent).equals(activity.getString(R.string.tools_no_report)),"Absent report not localized");absent.cancel();});}
            finally{main(test,absent::dismiss);}
            // Also exercise the real external confirmation + nested raw dialog without appending.
            AlertDialog confirmation=open(test,activity,"confirmExternalImport",new Class<?>[]{RuleImport.Report.class},fixture);
            try{
                String recorded=prefs.getString("lastImportReport",null);Map<String,?> unchanged=prefs.getAll();
                AlertDialog nested=open(test,activity,"rawImportReportDialog",new Class<?>[]{String.class},recorded);
                try{main(test,()->{
                    check(confirmation.isShowing(),"Raw view dismissed the import confirmation");
                    check(message(nested).equals(activity.getString(R.string.report_raw_notice)+recorded),"Nested raw report changed");nested.cancel();
                    check(confirmation.isShowing(),"Closing raw view accepted or dismissed confirmation");
                    confirmation.cancel();
                });}finally{main(test,nested::dismiss);}
                check(unchanged.equals(prefs.getAll()),"Reading nested diagnostics imported rules or changed state");
            }finally{main(test,confirmation::dismiss);}
        }finally{
            SharedPreferences.Editor restore=prefs.edit();
            if(previous==null)restore.remove("lastImportReport");else restore.putString("lastImportReport",(String)previous);
            check(restore.commit(),"Cannot restore report fixture");
        }
        check(original.equals(prefs.getAll()),"Report probe left changed configuration, consent or other preferences");
        check(Objects.equals(dns,new io.github.adkiller.data.PrivateDnsJournal(test.getTargetContext()).read()),"Report probe changed DNS recovery journal");
    }
    private static AlertDialog open(UiSmokeInstrumentation test,Activity activity,String name,Class<?>[] types,Object...arguments)throws Exception{
        AlertDialog[] result={null};main(test,()->{
            try{java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod(name,types);method.setAccessible(true);result[0]=(AlertDialog)method.invoke(activity,arguments);}
            catch(ReflectiveOperationException error){throw new AssertionError(error);}
        });test.waitForIdleSync();return result[0];
    }
    private static String message(AlertDialog dialog){return ((TextView)dialog.findViewById(android.R.id.message)).getText().toString();}
    private static void main(UiSmokeInstrumentation test,Runnable action)throws Exception{
        Throwable[] failure={null};test.runOnMainSync(()->{try{action.run();}catch(Throwable error){failure[0]=error;}});
        if(failure[0]!=null)throw new AssertionError(failure[0]);
    }
    private static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
}
