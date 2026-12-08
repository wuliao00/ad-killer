package io.github.adkiller;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.*;
import android.os.Bundle;
import android.os.SystemClock;
import android.widget.Button;
import android.widget.TextView;
import io.github.adkiller.core.*;
import io.github.adkiller.data.Store;
import io.github.adkiller.learning.*;
import io.github.adkiller.ui.LearningActivity;
import java.util.Collections;

/** Own rendered fixtures only. Real offline CPU runtime, NOT real-ad accuracy or phone power. */
final class OcrProbe {
    static void run(Instrumentation test)throws Exception{
        check(OcrRuntime.state()==OcrRuntime.State.ABSENT,"OCR was loaded before an explicit recognition request");
        Store store=new Store(test.getTargetContext());String config=store.load().toJson().toString();
        Bitmap invalid=Bitmap.createBitmap(321,48,Bitmap.Config.ARGB_8888);invalid.eraseColor(Color.WHITE);
        try{
            OcrRuntime.Report refused=OcrRuntime.recognize(test.getTargetContext().getAssets(),invalid,new RoiTemplate.Roi(0,0,321,48),()->true);
            check(!refused.complete() && refused.failure==OcrRuntime.Failure.INVALID,"Long line loaded or ran OCR");
            check(OcrRuntime.state()==OcrRuntime.State.ABSENT,"Invalid input loaded weights");
            OcrRuntime.Report revoked=OcrRuntime.recognize(test.getTargetContext().getAssets(),invalid,new RoiTemplate.Roi(0,0,100,48),()->false);
            check(!revoked.complete() && revoked.failure==OcrRuntime.Failure.CANCELLED,"Revoked request ran OCR");
            check(OcrRuntime.state()==OcrRuntime.State.ABSENT,"Revoked input loaded weights");
        }finally{invalid.recycle();}
        int cases=0;
        for(String expected:new String[]{"Skip ad","跳过广告","スキップ","Install","领取奖励"}){
            Bitmap line=render(expected);OcrRuntime.Report report;
            try{report=OcrRuntime.recognize(test.getTargetContext().getAssets(),line,new RoiTemplate.Roi(0,0,line.getWidth(),48),()->true);}
            finally{line.recycle();}
            check(report.complete() && expected.equals(report.text.value),"Pinned OCR synthetic case "+cases+" failed; outcome="+report.failure+" syntheticReadback="+(report.text==null?"NONE":report.text.value));
            check(report.text.confidence>=0 && report.text.confidence<=1 && report.inferenceNanos>=0,"Invalid native OCR diagnostics");
            check(report.reusedModel==(cases>0),"Model did not load lazily/reuse between explicit calls");
            Bundle metrics=new Bundle();metrics.putString("stream","INFO: offline OCR syntheticCase="+cases+" loadNs="+report.loadNanos
                    +" inferenceNs="+report.inferenceNanos+" recognitionWallNs="+report.wallNanos+" reused="+report.reusedModel+"\n");test.sendStatus(0,metrics);
            cases++;
        }
        if(android.os.Build.VERSION.SDK_INT>=34)preview(test,store,config);
        check(OcrRuntime.state()==OcrRuntime.State.IDLE,"Completed recognition did not leave an idle model");
        // Real monotonic wait: no shortened test timeout, injected clock, unload hook or warmup.
        long waitStart=SystemClock.elapsedRealtime();
        while(SystemClock.elapsedRealtime()-waitStart<75000){
            OcrRuntime.State state=OcrRuntime.state();
            if(state!=OcrRuntime.State.IDLE && state!=OcrRuntime.State.CLOSING)break;
            SystemClock.sleep(200);
        }
        check(OcrRuntime.state()==OcrRuntime.State.ABSENT,"Idle model/session/options did not close after 60s; state="+OcrRuntime.state());
        check(config.equals(store.load().toJson().toString()),"Recognition changed automation config");
        Bundle done=new Bundle();done.putString("stream","INFO: offline OCR ownFixtures="+cases+" idleReleaseObservedMs="
                +(SystemClock.elapsedRealtime()-waitStart)+" cache=ABSENT; no ad/action/power acceptance\n");test.sendStatus(0,done);
    }
    private static Bitmap render(String text){
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(Color.BLACK);paint.setTextSize(32);paint.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));
        int width=Math.max(1,(int)Math.ceil(paint.measureText(text))+16);
        Bitmap image=Bitmap.createBitmap(width,48,Bitmap.Config.ARGB_8888);image.eraseColor(Color.WHITE);
        new Canvas(image).drawText(text,8,36,paint);return image;
    }
    @android.annotation.TargetApi(34)
    private static void preview(Instrumentation test,Store store,String config)throws Exception{
        LearningFrame.Target target=new LearningFrame.Target(800,100,950,160,"跳过广告","io.github.adkiller.fixture:id/skip",true);
        LearningFrame frame=new LearningFrame("io.github.adkiller.fixture",0,0,1000,2000,store.load().localRevision,Collections.singletonList(target));
        Bitmap image=Bitmap.createBitmap(1000,2000,Bitmap.Config.ARGB_8888);image.eraseColor(Color.WHITE);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(Color.BLACK);paint.setTextSize(32);
        new Canvas(image).drawText("Skip ad",808,143,paint);
        test.runOnMainSync(()->LearningBuffer.publish(image,frame));
        Activity activity=null;
        try{
            activity=test.startActivitySync(new Intent(test.getTargetContext(),LearningActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity view=activity;test.waitForIdleSync();
            main(test,()->{
                Button ocr=view.findViewById(R.id.learning_ocr);
                check(ocr.getText().equals(view.getString(R.string.learn_ocr_analyze)) && !ocr.isEnabled(),"OCR control not localized/selection-gated");
                ((Button)view.findViewById(R.id.learning_next)).performClick();check(ocr.isEnabled(),"OCR selection did not enable control");ocr.performClick();
                check(!ocr.isEnabled() && !((Button)view.findViewById(R.id.learning_components)).isEnabled(),"Concurrent preview recognition was not blocked");
            });
            long until=SystemClock.elapsedRealtime()+20000;boolean[] done={false};
            while(!done[0] && SystemClock.elapsedRealtime()<until){
                main(test,()->{TextView status=view.findViewById(R.id.learning_visual_status);done[0]=status.getTag()!=null;});
                if(!done[0])SystemClock.sleep(50);
            }
            main(test,()->{
                TextView status=view.findViewById(R.id.learning_visual_status);
                check(done[0] && "NONE".equals(status.getTag()) && status.getText().toString().contains("Skip ad"),"Private preview recognition failed");
                check(config.equals(store.load().toJson().toString()),"OCR UI created a rule or changed config");
                ((Button)view.findViewById(R.id.learning_next)).performClick();
                check(status.getTag()==null && status.getText().equals(view.getString(R.string.learn_visual_idle)),"New selection retained OCR text");
                view.finish();
            });test.waitForIdleSync();
        }finally{
            Activity view=activity;test.runOnMainSync(()->{if(view!=null)view.finish();LearningBuffer.clear();});
        }
    }
    private interface Work {void run()throws Exception;}
    private static void main(Instrumentation test,Work work)throws Exception{
        Throwable[] failure={null};test.runOnMainSync(()->{try{work.run();}catch(Throwable problem){failure[0]=problem;}});
        if(failure[0]!=null)throw new AssertionError(failure[0]);
    }
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
