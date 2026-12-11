package io.github.adkiller;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import io.github.adkiller.core.*;
import io.github.adkiller.data.*;
import io.github.adkiller.learning.*;
import io.github.adkiller.ui.LearningActivity;
import java.util.*;

/** Synthetic private frames, explicit consent and a second actual preview Activity; no source actions. */
final class VisualReferenceProbe {
    static void run(UiSmokeInstrumentation test)throws Exception{
        if(android.os.Build.VERSION.SDK_INT<34)return;
        Store store=new Store(test.getTargetContext());String original=store.load().toJson().toString();
        Activity first=null,second=null;String[] extraction={null},comparison={null};
        LearningFrame.Target old=target(800,100);LearningFrame frame=frame(store,old);
        RoiTemplate fixture=RoiTemplate.capture(pixels(old),roi(old),new RoiTemplate.Budget(1000000,150000000L,()->0L));
        try{
            main(test,LearningReference::clear);publish(test,frame,old);
            first=test.startActivitySync(new Intent(test.getTargetContext(),LearningActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity initial=first;test.waitForIdleSync();
            main(test,()->{
                check(!LearningReference.present(initial),"Reference appeared without confirmation");
                Button prepare=initial.findViewById(R.id.learning_ref_prepare),confirm=initial.findViewById(R.id.learning_ref_confirm);
                check(prepare.getText().equals(initial.getString(R.string.learn_ref_prepare)),"Unlocalized reference control");
                check(!prepare.isEnabled() && confirm.getVisibility()==View.GONE,"Reference consent initially enabled");
                confirm.performClick();check(!LearningReference.present(initial),"Hidden confirmation published reference");
                button(initial,R.id.learning_next).performClick();prepare.performClick();
                check(confirm.getVisibility()==View.VISIBLE && !LearningReference.present(initial),"First step retained reference");
                button(initial,R.id.learning_ref_cancel).performClick();check(!LearningReference.present(initial),"Canceled consent retained reference");
                prepare.performClick();confirm.performClick();
            });
            await(test,initial,R.string.learn_ref_kept,0,0);
            main(test,()->{
                TextView status=initial.findViewById(R.id.learning_visual_status);extraction[0]=String.valueOf(status.getTag());
                if(status.getText().equals(initial.getString(R.string.learn_ref_kept))){
                    check("NONE".equals(extraction[0]) && LearningReference.present(initial),"False successful reference report");
                }else{
                    check("TIME".equals(extraction[0]) && !LearningReference.present(initial),"Unexpected extraction failure or partial reference: "+extraction[0]);
                    // A legitimate real-clock refusal must not prevent independent testing of the
                    // lifecycle/UI with a deterministic synthetic fixture. No production clock seam.
                    check(LearningReference.publish(initial,fixture,frame,old,SystemClock.elapsedRealtime(),LearningReference.generation()),"Synthetic reference fixture rejected");
                }
                check(store.load().toJson().toString().equals(original) && !store.load().master,"Keeping a reference changed automation");
                initial.finish();
            });test.waitForIdleSync();
            check(LearningReference.present(test.getTargetContext()),"Confirmed reference did not survive closing its source preview");
            // Arming the next explicit capture pauses again, changing revision but not policy.
            main(test,()->store.save(store.load()));test.waitForIdleSync();
            check(LearningReference.present(test.getTargetContext()),"Identical paused policy unexpectedly lost reference");
            LearningFrame.Target moved=target(820,140);LearningFrame next=frame(store,moved);publish(test,next,moved);
            second=test.startActivitySync(new Intent(test.getTargetContext(),LearningActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Activity current=second;test.waitForIdleSync();
            main(test,()->{check(button(current,R.id.learning_ref_compare).isEnabled(),"Compatible new frame could not compare reference");button(current,R.id.learning_ref_compare).performClick();});
            await(test,current,R.string.learn_ref_report,1,1);
            main(test,()->{
                TextView status=current.findViewById(R.id.learning_visual_status);comparison[0]=String.valueOf(status.getTag());
                if(status.getText().equals(current.getString(R.string.learn_ref_report,1,1)))check("NONE".equals(comparison[0]),"Successful cross-frame report carried failure");
                else check("TIME".equals(comparison[0]),"Unexpected cross-frame failure: "+comparison[0]);
                check(store.load().toJson().toString().equals(original),"Comparison changed configuration");
                button(current,R.id.learning_ref_clear).performClick();
                check(!LearningReference.present(current) && !button(current,R.id.learning_ref_compare).isEnabled(),"Clear left an executable reference");
                check(LearningReference.publish(current,fixture,next,moved,SystemClock.elapsedRealtime(),LearningReference.generation()),"Policy-revocation fixture rejected");
                Config changed=store.load();changed.whitelist.add(next.packageName);store.save(changed);
            });test.waitForIdleSync();
            check(!LearningReference.present(test.getTargetContext()),"Whitelist change retained reference");
            main(test,()->store.save(Config.fromJson(original)));test.waitForIdleSync();
            check(!LearningReference.present(test.getTargetContext()),"Restoring configuration resurrected reference");
            Bundle log=new Bundle();log.putString("stream","INFO: private reference extraction="+extraction[0]+"; cross-frame comparison="+comparison[0]+"; TIME is refusal, not recognition success\n");test.sendStatus(0,log);
        }finally{
            Activity a=first,b=second;
            main(test,()->{if(a!=null)a.finish();if(b!=null)b.finish();LearningReference.clear();LearningBuffer.clear();store.save(Config.fromJson(original));});
        }
    }
    private static Button button(Activity activity,int id){return activity.findViewById(id);}
    private static LearningFrame.Target target(int x,int y){return new LearningFrame.Target(x,y,x+150,y+60,"跳过广告","com.example.video:id/skip",true);}
    private static LearningFrame frame(Store store,LearningFrame.Target target){return new LearningFrame("com.example.video",0,0,1000,2000,store.load().localRevision,Collections.singletonList(target));}
    private static RoiTemplate.Roi roi(LearningFrame.Target target){return new RoiTemplate.Roi(target.left,target.top,target.right,target.bottom);}
    private static RoiTemplate.Pixels pixels(LearningFrame.Target target){return new RoiTemplate.Pixels(){
        public int width(){return 1000;}public int height(){return 2000;}
        public int argb(int x,int y){int a=x-target.left,b=y-target.top,v=(a*47+b*89+a*b*13)&255;return 0xff000000|v*0x010101;}
    };}
    private static void publish(UiSmokeInstrumentation test,LearningFrame frame,LearningFrame.Target target)throws Exception{
        main(test,()->{
            Bitmap bitmap=Bitmap.createBitmap(1000,2000,Bitmap.Config.ARGB_8888);bitmap.eraseColor(0xff808080);RoiTemplate.Pixels source=pixels(target);
            for(int y=target.top;y<target.bottom;y++)for(int x=target.left;x<target.right;x++)bitmap.setPixel(x,y,source.argb(x,y));
            LearningBuffer.publish(bitmap,frame);
        });
    }
    private static void await(UiSmokeInstrumentation test,Activity activity,int success,int count,int similar)throws Exception{
        long deadline=SystemClock.elapsedRealtime()+5000;boolean[] done={false};
        while(!done[0] && SystemClock.elapsedRealtime()<deadline){
            main(test,()->{CharSequence status=((TextView)activity.findViewById(R.id.learning_visual_status)).getText();
                String expected=success==R.string.learn_ref_report?activity.getString(success,count,similar):activity.getString(success);
                done[0]=status.equals(expected) || status.equals(activity.getString(R.string.learn_visual_incomplete));});
            if(!done[0])SystemClock.sleep(50);
        }
        check(done[0],"Reference task did not finish");
    }
    private interface Work{void run()throws Exception;}
    private static void main(UiSmokeInstrumentation test,Work work)throws Exception{
        Throwable[] error={null};test.runOnMainSync(()->{try{work.run();}catch(Throwable failure){error[0]=failure;}});
        if(error[0]!=null)throw new AssertionError(error[0]);
    }
    private static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
}
