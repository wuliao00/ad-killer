package io.github.adkiller;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.widget.TextView;
import io.github.adkiller.core.DeviceDiagnostics;
import io.github.adkiller.core.DeviceDiagnostics.Flag;
import io.github.adkiller.core.DeviceDiagnostics.ShizukuState;
import io.github.adkiller.data.PrivateDnsJournal;
import io.github.adkiller.learning.LearningPerformance;
import io.github.adkiller.service.AdAccessibilityService;
import io.github.adkiller.service.EngineHostService;
import io.github.adkiller.ui.DeviceDiagnosticsReader;
import io.github.adkiller.ui.DeviceDiagnosticsUi;
import io.github.adkiller.ui.MainActivity;
import java.text.NumberFormat;
import java.util.Map;
import java.util.Objects;

/** Display fixtures + actual read-only queries/dialog. Not physical OEM, power or daemon acceptance. */
final class DeviceDiagnosticsProbe {
    static void run(UiSmokeInstrumentation test,Activity activity)throws Exception{
        SharedPreferences prefs=test.getTargetContext().getSharedPreferences("local",0);
        Map<String,?> before=prefs.getAll();String dns=new PrivateDnsJournal(test.getTargetContext()).read();
        String ordinary=AdAccessibilityService.performanceReport(),privileged=EngineHostService.performanceReport();
        String components=LearningPerformance.components().json().toString();
        boolean hostStarted=EngineHostService.started,hostRunning=EngineHostService.running;
        String learning=AdAccessibilityService.learningStatus();
        DeviceDiagnostics.App config=new DeviceDiagnostics.App(true,true,Flag.YES,123,4,56,7,8);
        NumberFormat number=NumberFormat.getIntegerInstance(activity.getResources().getConfiguration().getLocales().get(0));
        number.setGroupingUsed(false);
        int[] shizukuLabels={R.string.device_diag_shizuku_stopped,R.string.device_diag_shizuku_old,
                R.string.device_diag_shizuku_denied,R.string.device_diag_shizuku_authorized,R.string.device_diag_unknown};
        for(ShizukuState state:ShizukuState.values()){
            DeviceDiagnostics snapshot=new DeviceDiagnostics(35,config,Flag.NO,state,Flag.NO,Flag.YES,Flag.NO,Flag.YES,Flag.YES);
            String text=DeviceDiagnosticsUi.text(activity,snapshot,"test-version");
            check(text.contains(activity.getString(R.string.device_diag_shizuku,activity.getString(shizukuLabels[state.ordinal()]))),"Shizuku observation not localized");
            check(text.contains(activity.getString(R.string.device_diag_counts,number.format(123),number.format(4),number.format(56),number.format(7),number.format(8))),"Diagnostic counts changed meaning/locale");
            check(text.contains(activity.getString(R.string.device_diag_next,activity.getString(state==ShizukuState.AUTHORIZED?R.string.device_diag_next_fixture:R.string.device_diag_next_shizuku))),"Manual advice conflated permission with host execution");
            check(text.contains(activity.getString(R.string.device_diag_capture_supported)),"API capability disclosure missing");
            check(text.contains(activity.getString(R.string.device_diag_notice)) && text.contains(activity.getString(R.string.device_diag_oem))
                    && text.contains(activity.getString(R.string.device_diag_limits)),"OEM/privacy/measurement limitations missing");
        }
        for(Flag flag:Flag.values()){
            DeviceDiagnostics snapshot=new DeviceDiagnostics(26,config,flag,null,flag,flag,flag,flag,flag);
            String text=DeviceDiagnosticsUi.text(activity,snapshot,"test-version");
            String value=activity.getString(flag==Flag.YES?R.string.device_diag_yes:flag==Flag.NO?R.string.device_diag_no:R.string.device_diag_unknown);
            check(text.contains(activity.getString(R.string.device_diag_accessibility,value)),"Accessibility unknown reported as enabled/disabled");
            check(text.contains(activity.getString(R.string.device_diag_battery,value)),"Battery optimization disclosure not localized");
            check(text.contains(activity.getString(R.string.device_diag_notifications,value)),"App notification scope missing");
            check(text.contains(activity.getString(R.string.device_diag_lock,value)),"Lock state not localized");
            check(text.contains(activity.getString(R.string.device_diag_host,value,value)),"Host markers misrepresented");
            check(text.contains(activity.getString(R.string.device_diag_capture_unsupported)) && !text.contains(activity.getString(R.string.device_diag_capture_supported)),"Unsupported API reported as capture success");
        }
        DeviceDiagnostics[] advice={
            observation(false,false,Flag.YES,Flag.YES,Flag.NO,Flag.YES),
            observation(true,false,Flag.UNKNOWN,Flag.YES,Flag.NO,Flag.YES),
            observation(true,false,Flag.YES,Flag.YES,Flag.YES,Flag.YES),
            observation(true,false,Flag.YES,Flag.YES,Flag.UNKNOWN,Flag.YES),
            observation(true,false,Flag.YES,Flag.UNKNOWN,Flag.NO,Flag.YES),
            observation(true,true,Flag.YES,Flag.YES,Flag.NO,Flag.NO)
        };
        int[] adviceLabels={R.string.device_diag_next_paused,R.string.device_diag_next_consent,R.string.device_diag_next_unlock,
                R.string.device_diag_next_lock,R.string.device_diag_next_accessibility,R.string.device_diag_next_host};
        for(int i=0;i<advice.length;i++)check(DeviceDiagnosticsUi.text(activity,advice[i],"test-version").contains(
                activity.getString(R.string.device_diag_next,activity.getString(adviceLabels[i]))),"Manual next-check advice not localized");
        String missing=DeviceDiagnosticsUi.text(activity,null,"test-version");
        check(missing.contains(activity.getString(R.string.device_diag_unavailable)) && !missing.contains("test-version"),"Absent diagnostics fabricated observations");
        // Real system reads must not start/bind the host, request consent, arm a capture or mutate data.
        DeviceDiagnostics actual=DeviceDiagnosticsReader.read(activity);
        check(actual.api==android.os.Build.VERSION.SDK_INT,"System API not observed");
        check(actual.app.master==new io.github.adkiller.data.Store(activity).load().master,"Local switch observation changed configuration");
        AlertDialog[] dialog={null};java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("diagnosticsDialog");method.setAccessible(true);
        try{
            onMain(test,()->{
                dialog[0]=(AlertDialog)method.invoke(activity);
                TextView message=dialog[0].findViewById(android.R.id.message);
                check(message!=null,"Diagnostic dialog body missing");String text=message.getText().toString();
                check(text.contains(activity.getString(R.string.device_diag_notice)) && text.contains(activity.getString(R.string.device_diag_limits))
                        && text.contains(activity.getString(R.string.device_diag_oem)),"Actual dialog bypassed localized diagnostics");
                check(!text.contains("true") && !text.contains("false") && !text.contains("原始状态"),"Default diagnostic UI echoes raw booleans/status");
                check(dialog[0].getButton(AlertDialog.BUTTON_POSITIVE).getText().toString().equals(activity.getString(R.string.common_done)),"Diagnostic close action not localized");
                check(dialog[0].getButton(AlertDialog.BUTTON_NEUTRAL).getVisibility()!=android.view.View.VISIBLE
                        && dialog[0].getButton(AlertDialog.BUTTON_NEGATIVE).getVisibility()!=android.view.View.VISIBLE,"Diagnostics gained an action/permission button");
                dialog[0].cancel();
            });test.waitForIdleSync();
        }finally{if(dialog[0]!=null)onMain(test,dialog[0]::dismiss);}
        check(before.equals(prefs.getAll()),"Diagnostic view changed config/revision/consent/preferences");
        check(Objects.equals(dns,new PrivateDnsJournal(test.getTargetContext()).read()),"Diagnostic view changed DNS recovery");
        check(hostStarted==EngineHostService.started && hostRunning==EngineHostService.running,"Diagnostic view started/changed host");
        check(learning.equals(AdAccessibilityService.learningStatus()),"Diagnostic view armed/changed learning capture");
        check(ordinary.equals(AdAccessibilityService.performanceReport()) && privileged.equals(EngineHostService.performanceReport()),"Diagnostic view changed engine observations");
        check(components.equals(LearningPerformance.components().json().toString()),"Diagnostic view changed component window");
    }
    private static DeviceDiagnostics observation(boolean master,boolean privileged,Flag consent,Flag access,Flag lock,Flag running){
        return new DeviceDiagnostics(35,new DeviceDiagnostics.App(master,privileged,consent,1,0,1,0,0),
                access,ShizukuState.AUTHORIZED,Flag.NO,Flag.NO,lock,Flag.YES,running);
    }
    private interface Work{void run()throws Exception;}
    private static void onMain(UiSmokeInstrumentation test,Work work)throws Exception{
        Throwable[] error={null};test.runOnMainSync(()->{try{work.run();}catch(Throwable failure){error[0]=failure;}});
        if(error[0]!=null)throw new AssertionError(error[0]);
    }
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
