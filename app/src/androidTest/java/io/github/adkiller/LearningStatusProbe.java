package io.github.adkiller;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.widget.TextView;
import io.github.adkiller.core.LearningStatus;
import io.github.adkiller.data.PrivateDnsJournal;
import io.github.adkiller.service.AdAccessibilityService;
import io.github.adkiller.ui.*;
import java.util.*;

/** Display-only locale assertions. Never arms capture, posts a Toast or requests Back. */
final class LearningStatusProbe {
    static void run(UiSmokeInstrumentation test,Activity activity)throws Exception{
        SharedPreferences prefs=test.getTargetContext().getSharedPreferences("local",0);Map<String,?> before=prefs.getAll();
        String dns=new PrivateDnsJournal(test.getTargetContext()).read();
        String rawStatus=AdAccessibilityService.learningStatus();
        onMain(test,()->{
            Set<Integer> resources=new HashSet<>();
            for(LearningStatus state:LearningStatus.values()){
                String raw=state.diagnostic!=null?state.diagnostic:state==LearningStatus.DIMENSION_MISMATCH
                        ?"截图 2560×1440 与节点窗口 1000×2000 尺寸不一致或超出像素预算，未保留":"synthetic_unknown";
                int resource=LearningStatusUi.resource(state);check(resources.add(resource),"Learning state missing a distinct resource: "+state);
                check(LearningStatusUi.text(activity,raw).equals(activity.getString(resource)),"Learning status not localized: "+state);
                if(state.diagnostic!=null)check(state.diagnostic.equals(raw),"Display mutated raw learning diagnostic");
            }
            check(LearningStatusUi.text(activity,"synthetic_private_marker").equals(activity.getString(R.string.learning_status_unknown)),"Unknown status was echoed or claimed capture success");
            check(LearningStatusUi.resource(null)==R.string.learning_status_unknown,"Null status not cautious");
            check(ServiceMessageUi.captureReady(activity).equals(activity.getString(R.string.service_capture_ready)),"Capture-ready text not localized");
            check(ServiceMessageUi.backResult(activity,true).equals(activity.getString(R.string.service_back_requested)),"Back request text not localized");
            check(ServiceMessageUi.backResult(activity,false).equals(activity.getString(R.string.service_back_unconfirmed)),"Back refusal text not localized");
        });
        AlertDialog[] dialog={null};java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("learningDialog");method.setAccessible(true);
        try{
            onMain(test,()->dialog[0]=(AlertDialog)method.invoke(activity));test.waitForIdleSync();
            onMain(test,()->{
                TextView message=dialog[0].findViewById(android.R.id.message);
                check(message!=null && message.getText().toString().equals(activity.getString(R.string.learning_capture_notice)+LearningStatusUi.text(activity,rawStatus)),
                        "Actual learning dialog bypassed localized status display");
                dialog[0].cancel();
            });test.waitForIdleSync();
        }finally{if(dialog[0]!=null)onMain(test,dialog[0]::dismiss);}
        check(rawStatus.equals(AdAccessibilityService.learningStatus()),"Reading localized learning status changed service status");
        check(before.equals(prefs.getAll()),"Status/message text builders changed private preferences");
        check(Objects.equals(dns,new PrivateDnsJournal(test.getTargetContext()).read()),"Status display changed DNS journal");
    }
    private interface Work{void run()throws Exception;}
    private static void onMain(UiSmokeInstrumentation test,Work work)throws Exception{
        Throwable[] error={null};test.runOnMainSync(()->{try{work.run();}catch(Throwable failure){error[0]=failure;}});
        if(error[0]!=null)throw new AssertionError(error[0]);
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
