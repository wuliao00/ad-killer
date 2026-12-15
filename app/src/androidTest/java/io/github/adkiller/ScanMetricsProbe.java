package io.github.adkiller;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.widget.TextView;
import io.github.adkiller.core.PerformanceWindow;
import io.github.adkiller.data.PrivateDnsJournal;
import io.github.adkiller.learning.LearningPerformance;
import io.github.adkiller.service.AdAccessibilityService;
import io.github.adkiller.service.EngineHostService;
import io.github.adkiller.ui.ScanPerformanceUi;
import io.github.adkiller.ui.MainActivity;
import java.text.NumberFormat;
import java.util.Map;
import java.util.Objects;

/** Synthetic formatting fixtures plus real read-only dialog; not latency/power or Shizuku evidence. */
final class ScanMetricsProbe {
    static void run(UiSmokeInstrumentation test,Activity activity)throws Exception{
        SharedPreferences prefs=test.getTargetContext().getSharedPreferences("local",0);Map<String,?> before=prefs.getAll();
        String dns=new PrivateDnsJournal(test.getTargetContext()).read();
        String ordinary=AdAccessibilityService.performanceReport(),privileged=EngineHostService.performanceReport();
        String components=LearningPerformance.components().json().toString();
        PerformanceWindow local=new PerformanceWindow(),remote=new PerformanceWindow();
        local.record(500000,1250000,1,11,7,70,4,true);
        local.record(5000000,200500000,1,13,8,71,5,false);
        // A different group must not be averaged into L1 percentiles or the other engine.
        local.record(9000000,9000000,2,3,2,72,6,false);
        for(int i=0;i<257;i++)remote.record(1000000,2000000,2,1,1,i,i/2,true);
        String localRaw=local.json().toString(),remoteRaw=remote.json().toString();
        NumberFormat integer=NumberFormat.getIntegerInstance(activity.getResources().getConfiguration().getLocales().get(0));integer.setGroupingUsed(false);
        NumberFormat number=NumberFormat.getNumberInstance(activity.getResources().getConfiguration().getLocales().get(0));
        number.setGroupingUsed(false);number.setMinimumFractionDigits(0);number.setMaximumFractionDigits(2);
        String rendered=ScanPerformanceUi.text(activity,local.snapshot(),remote.snapshot());
        check(rendered.contains(activity.getString(R.string.scan_metrics_notice)),"Scan scope/retention/privacy notice not localized");
        check(rendered.contains(activity.getString(R.string.scan_metrics_samples,integer.format(3),integer.format(256))),"Ordinary retained count incorrect");
        check(rendered.contains(activity.getString(R.string.scan_metrics_samples,integer.format(256),integer.format(256))),"Shizuku retained count incorrect");
        check(rendered.contains(activity.getString(R.string.scan_metrics_counters,integer.format(27),integer.format(17),integer.format(1))),"Ordinary counters lost/separated incorrectly");
        check(rendered.contains(activity.getString(R.string.scan_metrics_counters,integer.format(257),integer.format(257),integer.format(257))),"Lifetime counts confused with retained timings");
        check(rendered.contains(activity.getString(R.string.scan_metrics_events,integer.format(72),integer.format(6))),"Ordinary event high-water counters incorrect");
        check(rendered.contains(activity.getString(R.string.scan_metrics_events,integer.format(256),integer.format(128))),"Shizuku event high-water counters incorrect");
        check(rendered.contains(activity.getString(R.string.scan_metrics_path,integer.format(1),integer.format(2),
                number.format(1.25),number.format(200.5),number.format(.5),number.format(5))),"Nearest-rank independent CPU/wall formatting incorrect");
        check(rendered.contains(activity.getString(R.string.scan_metrics_path,integer.format(2),integer.format(256),
                number.format(2),number.format(2),number.format(1),number.format(1))),"Engine windows merged");
        for(int i=3;i<=6;i++)check(rendered.contains(activity.getString(R.string.scan_metrics_path,integer.format(i),integer.format(0),
                activity.getString(R.string.scan_metrics_unknown),activity.getString(R.string.scan_metrics_unknown),
                activity.getString(R.string.scan_metrics_unknown),activity.getString(R.string.scan_metrics_unknown))),"Empty tier reported as zero ms");
        check(rendered.indexOf(activity.getString(R.string.scan_metrics_ordinary))<rendered.indexOf(activity.getString(R.string.scan_metrics_privileged)),"Engine labels missing or swapped");
        check(rendered.contains(activity.getString(R.string.scan_metrics_not_measured)),"Unmeasured vision/power misrepresented");
        check(!rendered.contains("cpuP50Ms") && !rendered.contains("whole-pass-grouped-by-last-tier"),"Default display still contains machine schema");
        String missing=ScanPerformanceUi.text(activity,null,null);
        check(missing.contains(activity.getString(R.string.scan_metrics_unavailable)) && !missing.contains(activity.getString(R.string.scan_metrics_samples,integer.format(0),integer.format(256))),"Unavailable stats misrepresented as zero");
        PerformanceWindow empty=new PerformanceWindow();String emptyText=ScanPerformanceUi.text(activity,empty.snapshot(),empty.snapshot());
        check(emptyText.contains(activity.getString(R.string.scan_metrics_samples,integer.format(0),integer.format(256)))
                && emptyText.contains(activity.getString(R.string.scan_metrics_unknown)),"Empty scan window not localized");
        check(localRaw.equals(local.json().toString()) && remoteRaw.equals(remote.json().toString()),"Formatting changed diagnostic windows");
        // Genuine MainActivity panel uses the two detached service summaries, without synthetic injection.
        AlertDialog[] dialog={null};java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("scanPerformanceDialog");method.setAccessible(true);
        try{
            onMain(test,()->{
                dialog[0]=(AlertDialog)method.invoke(activity);
                TextView message=dialog[0].findViewById(android.R.id.message);
                check(message!=null && message.getText().toString().equals(ScanPerformanceUi.text(activity,
                        AdAccessibilityService.performanceSnapshot(),EngineHostService.performanceSnapshot())),"Actual scan dialog not localized or did not use both service snapshots");
                check(dialog[0].getButton(AlertDialog.BUTTON_POSITIVE).getText().toString().equals(activity.getString(R.string.common_done)),"Scan close button not localized");
                check(dialog[0].getButton(AlertDialog.BUTTON_NEUTRAL).getVisibility()!=android.view.View.VISIBLE,"Read-only dialog unexpectedly offers a mutation");
                dialog[0].cancel();
            });test.waitForIdleSync();
        }finally{if(dialog[0]!=null)onMain(test,dialog[0]::dismiss);}
        check(before.equals(prefs.getAll()),"Viewing scan statistics changed private preferences/config/revision");
        check(Objects.equals(dns,new PrivateDnsJournal(test.getTargetContext()).read()),"Viewing scan statistics changed DNS journal");
        check(ordinary.equals(AdAccessibilityService.performanceReport()) && privileged.equals(EngineHostService.performanceReport()),"Viewing/cancelling scan statistics changed real engine windows");
        check(components.equals(LearningPerformance.components().json().toString()),"Viewing scan statistics changed manual components");
    }
    private interface Work{void run()throws Exception;}
    private static void onMain(UiSmokeInstrumentation test,Work work)throws Exception{
        Throwable[] error={null};test.runOnMainSync(()->{try{work.run();}catch(Throwable failure){error[0]=failure;}});
        if(error[0]!=null)throw new AssertionError(error[0]);
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
