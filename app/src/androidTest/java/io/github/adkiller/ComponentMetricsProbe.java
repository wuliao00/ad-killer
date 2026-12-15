package io.github.adkiller;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.widget.TextView;
import io.github.adkiller.core.*;
import io.github.adkiller.data.PrivateDnsJournal;
import io.github.adkiller.learning.LearningPerformance;
import io.github.adkiller.ui.*;
import java.text.NumberFormat;
import java.util.Map;
import java.util.Objects;

/** Localized diagnostic presentation with synthetic anonymous samples, not performance evidence. */
final class ComponentMetricsProbe {
    static void run(UiSmokeInstrumentation test,Activity activity)throws Exception{
        SharedPreferences prefs=test.getTargetContext().getSharedPreferences("local",0);Map<String,?> before=prefs.getAll();
        String dns=new PrivateDnsJournal(test.getTargetContext()).read();
        String ordinary=io.github.adkiller.service.AdAccessibilityService.performanceReport();
        String privileged=io.github.adkiller.service.EngineHostService.performanceReport();
        LearningPerformance.clear();
        try{
            RoiTemplate.Pixels pixels=new RoiTemplate.Pixels(){
                public int width(){return 1;}public int height(){return 1;}public int argb(int x,int y){return 0xff808080;}
            };
            RoiComponents.Result complete=RoiComponents.analyze(pixels,new RoiTemplate.Roi(0,0,1,1),new RoiTemplate.Budget(1000000,150000000L,()->0L));
            long[] clock={0};RoiComponents.Result timeout=RoiComponents.analyze(pixels,new RoiTemplate.Roi(0,0,1,1),new RoiTemplate.Budget(1000000,1,()->clock[0]++));
            check(complete.complete() && timeout.failure==RoiComponents.Failure.TIME,"Invalid metrics presentation fixture");
            LearningPerformance.componentCompleted(WorkTiming.between(0,1250000,0,500000),complete,true);
            LearningPerformance.componentCompleted(WorkTiming.between(0,200500000,0,5000000),timeout,true);
            LearningPerformance.componentCompleted(null,null,false);
            ComponentPerformanceWindow.Snapshot snapshot=LearningPerformance.components();
            check(snapshot.all.samples==3 && snapshot.incomplete.samples==2,"Manual metrics fixture did not retain failures");
            String raw=snapshot.json().toString();
            AlertDialog dialog=open(test,activity);
            try{
                onMain(test,()->{
                    TextView message=dialog.findViewById(android.R.id.message);check(message!=null,"Manual metrics body missing");
                    String text=message.getText().toString();
                    check(text.equals(ComponentPerformanceUi.text(activity,snapshot)),"Manual metrics text did not use Activity locale");
                    check(text.contains(activity.getString(R.string.component_metrics_notice)),"Manual-only privacy/scope notice not localized");
                    check(text.contains(activity.getString(R.string.component_metrics_counts,3,2,1)),"Manual callback counts not localized");
                    NumberFormat number=NumberFormat.getNumberInstance(activity.getResources().getConfiguration().getLocales().get(0));
                    number.setGroupingUsed(false);number.setMinimumFractionDigits(0);number.setMaximumFractionDigits(2);
                    check(text.contains(activity.getString(R.string.component_metrics_summary,activity.getString(R.string.component_metrics_all),3,2,2,
                            number.format(1.25),number.format(200.5),number.format(.5),number.format(5))),"Manual percentiles dropped timeout/unknown samples or format is wrong");
                    for(RoiComponents.Failure failure:RoiComponents.Failure.values()){
                        check(text.contains(activity.getString(ComponentPerformanceUi.resource(failure))),"Unlocalized manual outcome: "+failure);
                    }
                    check(dialog.getButton(AlertDialog.BUTTON_NEUTRAL).getText().toString().equals(activity.getString(R.string.common_clear)),"Manual clear control not localized");
                    dialog.cancel();
                });test.waitForIdleSync();
                check(raw.equals(LearningPerformance.components().json().toString()),"Viewing/cancelling manual metrics mutated samples");
            }finally{onMain(test,dialog::dismiss);}
            AlertDialog clearing=open(test,activity);
            try{onMain(test,()->clearing.getButton(AlertDialog.BUTTON_NEUTRAL).performClick());test.waitForIdleSync();}
            finally{onMain(test,clearing::dismiss);}
            check(LearningPerformance.components().all.samples==0,"Explicit manual metrics clear did not clear ring");
            AlertDialog empty=open(test,activity);
            try{onMain(test,()->{
                TextView message=empty.findViewById(android.R.id.message);
                check(message.getText().toString().equals(ComponentPerformanceUi.text(activity,LearningPerformance.components())),"Empty manual metrics were not localized");
                check(message.getText().toString().contains(activity.getString(R.string.component_metrics_unknown)),"Empty metrics were presented as zero timing");
                empty.cancel();
            });test.waitForIdleSync();}finally{onMain(test,empty::dismiss);}
            check(before.equals(prefs.getAll()),"Manual metrics reading/clear changed private preferences");
            check(Objects.equals(dns,new PrivateDnsJournal(test.getTargetContext()).read()),"Manual metrics changed DNS journal");
            check(ordinary.equals(io.github.adkiller.service.AdAccessibilityService.performanceReport())
                    && privileged.equals(io.github.adkiller.service.EngineHostService.performanceReport()),"Manual clear changed engine timing windows");
        }finally{LearningPerformance.clear();}
    }
    private static AlertDialog open(UiSmokeInstrumentation test,Activity activity)throws Exception{
        AlertDialog[] dialog={null};java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod("componentPerformanceDialog");method.setAccessible(true);
        onMain(test,()->dialog[0]=(AlertDialog)method.invoke(activity));test.waitForIdleSync();return dialog[0];
    }
    private interface Work{void run()throws Exception;}
    private static void onMain(UiSmokeInstrumentation test,Work work)throws Exception{
        Throwable[] error={null};test.runOnMainSync(()->{try{work.run();}catch(Throwable failure){error[0]=failure;}});
        if(error[0]!=null)throw new AssertionError(error[0]);
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
