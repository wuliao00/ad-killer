package io.github.adkiller;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.TextView;
import io.github.adkiller.core.LearningFrame;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;
import io.github.adkiller.learning.LearningBuffer;
import io.github.adkiller.ui.LearningActivity;
import java.util.Collections;

/** Real private preview + worker, strict success on a controlled two-component bitmap. */
final class RoiComponentsProbe {
    static void run(UiSmokeInstrumentation test)throws Exception{
        if(android.os.Build.VERSION.SDK_INT<34)return;
        Store store=new Store(test.getTargetContext());String original=store.load().toJson().toString();
        LearningFrame.Target target=new LearningFrame.Target(800,100,950,160,"跳过广告","com.example.video:id/skip",true);
        LearningFrame frame=new LearningFrame("com.example.video",0,0,1000,2000,store.load().localRevision,Collections.singletonList(target));
        Activity activity=null;
        int metricsBefore=io.github.adkiller.learning.LearningPerformance.components().all.samples;
        try{
            test.runOnMainSync(()->{
                Bitmap bitmap=Bitmap.createBitmap(1000,2000,Bitmap.Config.ARGB_8888);bitmap.eraseColor(0xff808080);
                for(int y=100;y<160;y++)for(int x=800;x<950;x++)bitmap.setPixel(x,y,x<875?0xff000000:0xffffffff);
                LearningBuffer.publish(bitmap,frame);
            });
            activity=test.startActivitySync(new Intent(test.getTargetContext(),LearningActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity preview=activity;test.waitForIdleSync();
            main(test,()->{
                Button button=preview.findViewById(R.id.learning_components);
                check(button.getText().equals(preview.getString(R.string.learn_components_analyze)),"Unlocalized components control");
                check(!button.isEnabled(),"Components control enabled without candidate");
                ((Button)preview.findViewById(R.id.learning_next)).performClick();
                check(button.isEnabled(),"Selected ROI did not enable components");button.performClick();
                check(!button.isEnabled(),"Duplicate component work was not blocked");
                check(!((Button)preview.findViewById(R.id.learning_visual)).isEnabled(),"Concurrent image analysis was not blocked");
            });
            long deadline=SystemClock.elapsedRealtime()+5000;boolean[] done={false};
            while(!done[0] && SystemClock.elapsedRealtime()<deadline){
                main(test,()->{CharSequence status=((TextView)preview.findViewById(R.id.learning_visual_status)).getText();
                    done[0]=status.equals(preview.getString(R.string.learn_components_report,64,60,1,1,3840,1920))
                            || status.equals(preview.getString(R.string.learn_components_incomplete));});
                if(!done[0])SystemClock.sleep(50);
            }
            main(test,()->{
                TextView report=preview.findViewById(R.id.learning_visual_status);
                Object measured=report.getTag(R.id.learning_components_timing);
                String diagnostic=measured instanceof io.github.adkiller.core.WorkTiming?((io.github.adkiller.core.WorkTiming)measured).diagnostic():"timing=UNAVAILABLE";
                Object observed=report.getTag(R.id.learning_components_checkpoint);
                String checkpoint=observed instanceof io.github.adkiller.core.RoiTemplate.Checkpoint
                        ?((io.github.adkiller.core.RoiTemplate.Checkpoint)observed).diagnostic():"checkpoint=UNAVAILABLE";
                String reads="sourceReads="+report.getTag(R.id.learning_components_reads)+" bufferedPixels="+report.getTag(R.id.learning_components_buffer);
                Object runtime=report.getTag(R.id.learning_components_runtime);
                String runtimeDiagnostic=runtime instanceof io.github.adkiller.core.WorkerRuntimeCounters
                        ?((io.github.adkiller.core.WorkerRuntimeCounters)runtime).diagnostic():"runtime=UNAVAILABLE";
                android.os.Bundle metrics=new android.os.Bundle();
                metrics.putString("stream","INFO: component worker "+diagnostic+" phase="+report.getTag(R.id.learning_components)+" outcome="+report.getTag()+" "+checkpoint+" "+reads+" "+runtimeDiagnostic+"\n");
                test.sendStatus(0,metrics);
                check(done[0] && "NONE".equals(report.getTag()),"Strict component fixture failed: "+report.getTag()+" phase="+report.getTag(R.id.learning_components)+" "+diagnostic+" "+checkpoint+" "+reads+" "+runtimeDiagnostic+" / "+report.getText());
                check(measured instanceof io.github.adkiller.core.WorkTiming,"Missing anonymous component worker timings");
                check(runtime instanceof io.github.adkiller.core.WorkerRuntimeCounters,"Missing anonymous debug runtime bracket (unknown fields are allowed)");
                check(Integer.valueOf(1).equals(report.getTag(R.id.learning_components_reads)),"Small component ROI did not use exactly one native read: "+reads);
                check(Integer.valueOf(9000).equals(report.getTag(R.id.learning_components_buffer)),"Small ROI copy was not limited to the selected 150x60 pixels: "+reads);
                io.github.adkiller.core.WorkTiming timing=(io.github.adkiller.core.WorkTiming)measured;
                check(timing.wallNanos>=0 && timing.cpuNanos>=0,"Invalid Android worker clocks: "+diagnostic);
                check(observed instanceof io.github.adkiller.core.RoiTemplate.Checkpoint,"Missing anonymous budget checkpoint");
                io.github.adkiller.core.RoiTemplate.Checkpoint sample=(io.github.adkiller.core.RoiTemplate.Checkpoint)observed;
                check(sample.basis==io.github.adkiller.core.RoiTemplate.Checkpoint.Basis.LAST_ACCEPTED
                        && sample.observedElapsedNanos>=0 && sample.gapSinceAcceptedNanos==-1
                        && sample.chargedOperations>0 && sample.chargedOperations<=1000000 && sample.requestedOperations==0,
                        "Invalid completed budget checkpoint: "+checkpoint);
                check(io.github.adkiller.learning.LearningPerformance.components().all.samples==Math.min(128,metricsBefore+1),"Actual preview worker did not record one anonymous sample");
                check(report.getText().equals(preview.getString(R.string.learn_components_report,64,60,1,1,3840,1920)),"Incorrect sampled component areas");
                check(store.load().toJson().toString().equals(original),"Components changed automation config");
                Button button=preview.findViewById(R.id.learning_components);check(button.isEnabled(),"Components control remained busy");
                button.performClick();((Button)preview.findViewById(R.id.learning_next)).performClick();
                check(report.getText().equals(preview.getString(R.string.learn_visual_idle)),"Changing candidate kept old component results");
                check(report.getTag(R.id.learning_components_timing)==null,"Changing candidate retained component timings");
                check(report.getTag(R.id.learning_components_checkpoint)==null,"Changing candidate retained budget checkpoint");
                check(report.getTag(R.id.learning_components_reads)==null && report.getTag(R.id.learning_components_buffer)==null,"Changing candidate retained pixel-read diagnostics");
                check(report.getTag(R.id.learning_components_runtime)==null,"Changing candidate retained runtime bracket");
            });
            SystemClock.sleep(200);main(test,()->{
                TextView report=preview.findViewById(R.id.learning_visual_status);
                check(report.getText().equals(preview.getString(R.string.learn_visual_idle)),"Late component completion overwrote new selection");
                check(report.getTag(R.id.learning_components_timing)==null,"Late callback restored component timings");
                check(report.getTag(R.id.learning_components_checkpoint)==null,"Late callback restored budget checkpoint");
                check(report.getTag(R.id.learning_components_reads)==null && report.getTag(R.id.learning_components_buffer)==null,"Late callback restored pixel-read diagnostics");
                check(report.getTag(R.id.learning_components_runtime)==null,"Late callback restored runtime bracket");
                check(store.load().toJson().toString().equals(original),"Canceled component work mutated config");preview.finish();
            });test.waitForIdleSync();
        }finally{
            Activity preview=activity;
            main(test,()->{if(preview!=null)preview.finish();LearningBuffer.clear();store.save(Config.fromJson(original));});
        }
    }
    private interface Work{void run()throws Exception;}
    private static void main(UiSmokeInstrumentation test,Work work)throws Exception{
        Throwable[] error={null};test.runOnMainSync(()->{try{work.run();}catch(Throwable failure){error[0]=failure;}});
        if(error[0]!=null)throw new AssertionError(error[0]);
    }
    private static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
}
