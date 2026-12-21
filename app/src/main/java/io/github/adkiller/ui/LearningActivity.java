package io.github.adkiller.ui;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import io.github.adkiller.R;
import io.github.adkiller.core.LearningFrame;
import io.github.adkiller.core.Rule;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;
import io.github.adkiller.learning.LearningBuffer;
import java.util.Locale;
import java.util.UUID;

/** Private, secure, single-use preview. Leaving it discards bitmap and trace; no image export. */
@android.annotation.TargetApi(34)
public final class LearningActivity extends LocalizedActivity {
    private final Handler main=new Handler(Looper.getMainLooper());
    private LearningBuffer.Result result;
    private LearningPreviewView preview;
    private LearningFrame.Target selected;
    private TextView details;
    private Button save,analyze,components,ocr;
    private TextView visualStatus,referenceConsent;
    private Button rememberReference,confirmReference,cancelReference,compareReference,clearReference;
    private boolean visualBusy;
    private final Runnable referenceExpiry=()->{
        cancelVisual();refreshReferenceControls();
        if(visualStatus!=null)visualStatus.setText(getString(R.string.learn_ref_missing));
    };
    private volatile long visualGeneration;
    private java.util.concurrent.Future<?> visualTask;
    private int candidate=-1;
    private boolean hadFocus, observing;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener configurationChanged=(prefs,key)->{
        if("config".equals(key) && result!=null && !valid()){discard();finish();}
    };
    private final Runnable expiry=()->{discard();Toast.makeText(this,getString(R.string.learn_expired),Toast.LENGTH_SHORT).show();finish();};
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(android.os.Build.VERSION.SDK_INT<34){finish();return;}
        result=state==null?LearningBuffer.take():null;
        if(!valid()){discard();Toast.makeText(this,getString(R.string.learn_missing),Toast.LENGTH_SHORT).show();finish();return;}
        boolean dark=(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                ==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int bg=dark?0xFF111A17:0xFFF6F7F9,ink=dark?0xFFF2F6F4:0xFF17221E;
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setBackgroundColor(bg);
        body.setPadding(dp(16),dp(12),dp(16),dp(12));
        body.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());
            v.setPadding(dp(16)+bars.left,dp(12)+bars.top,dp(16)+bars.right,dp(12)+bars.bottom);return insets;
        });
        TextView title=new TextView(this);title.setText(getString(R.string.learn_title));title.setTextSize(22);title.setTextColor(ink);body.addView(title);
        TextView hint=new TextView(this);hint.setText(getString(R.string.learn_hint));hint.setTextSize(13);hint.setTextColor(ink);
        preview=new LearningPreviewView(this,result.bitmap,result.frame,(point,target)->{
            cancelVisual();selected=target;save.setEnabled(target!=null);
            if(analyze!=null)analyze.setEnabled(target!=null);
            refreshReferenceControls();
            String position=point==null?getString(R.string.learn_select):getString(R.string.learn_coordinates,
                    point.x,point.y,(double)(point.x-result.frame.left)/result.frame.width,(double)(point.y-result.frame.top)/result.frame.height);
            details.setText(position+"\n"+(target==null?getString(R.string.learn_no_target):target.label+" · "+(target.viewId.isEmpty()?getString(R.string.learn_no_id):target.viewId)));
        });
        body.addView(preview,new LinearLayout.LayoutParams(-1,0,1));
        ScrollView scroller=new ScrollView(this);LinearLayout controls=new LinearLayout(this);controls.setOrientation(LinearLayout.VERTICAL);
        controls.addView(hint); // Long translations/large fonts scroll rather than collapsing the image to zero height.
        details=new TextView(this);details.setTextSize(13);details.setTextColor(ink);
        details.setText(getString(R.string.learn_candidates,result.frame.packageName,result.frame.targets.size()));controls.addView(details);
        Button next=new Button(this);next.setId(R.id.learning_next);next.setText(getString(R.string.learn_next));next.setAllCaps(false);next.setMinHeight(dp(48));
        next.setEnabled(!result.frame.targets.isEmpty());next.setOnClickListener(v->{candidate=(candidate+1)%result.frame.targets.size();preview.select(result.frame.targets.get(candidate));});controls.addView(next);
        save=new Button(this);save.setId(R.id.learning_save);save.setText(getString(R.string.learn_save));save.setAllCaps(false);save.setMinHeight(dp(48));save.setEnabled(false);save.setFilterTouchesWhenObscured(true);
        save.setOnTouchListener((v,event)->(event.getFlags()&(MotionEvent.FLAG_WINDOW_IS_OBSCURED|MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED))!=0);
        save.setOnClickListener(v->saveDraft());controls.addView(save);
        analyze=new Button(this);analyze.setId(R.id.learning_visual);analyze.setText(getString(R.string.learn_visual_analyze));
        analyze.setAllCaps(false);analyze.setMinHeight(dp(48));analyze.setEnabled(false);analyze.setFilterTouchesWhenObscured(true);
        analyze.setOnTouchListener((v,event)->(event.getFlags()&(MotionEvent.FLAG_WINDOW_IS_OBSCURED|MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED))!=0);
        analyze.setOnClickListener(v->analyzeVisual());controls.addView(analyze);
        visualStatus=new TextView(this);visualStatus.setId(R.id.learning_visual_status);visualStatus.setTextSize(13);visualStatus.setTextColor(ink);
        visualStatus.setText(getString(R.string.learn_visual_idle));controls.addView(visualStatus);
        components=referenceButton(R.id.learning_components,R.string.learn_components_analyze,controls);
        components.setEnabled(false);components.setOnClickListener(v->analyzeComponents());
        TextView ocrNotice=new TextView(this);ocrNotice.setText(getString(R.string.learn_ocr_notice));ocrNotice.setTextColor(ink);controls.addView(ocrNotice);
        ocr=referenceButton(R.id.learning_ocr,R.string.learn_ocr_analyze,controls);
        ocr.setEnabled(false);ocr.setOnClickListener(v->recognizeLine());
        rememberReference=referenceButton(R.id.learning_ref_prepare,R.string.learn_ref_prepare,controls);
        referenceConsent=new TextView(this);referenceConsent.setText(getString(R.string.learn_ref_notice));referenceConsent.setTextColor(ink);
        referenceConsent.setVisibility(View.GONE);controls.addView(referenceConsent);
        confirmReference=referenceButton(R.id.learning_ref_confirm,R.string.learn_ref_confirm,controls);confirmReference.setVisibility(View.GONE);
        cancelReference=referenceButton(R.id.learning_ref_cancel,R.string.learn_ref_cancel,controls);cancelReference.setVisibility(View.GONE);
        rememberReference.setOnClickListener(v->{
            if(!valid() || selected==null)return;
            cancelVisual();referenceConsent.setVisibility(View.VISIBLE);confirmReference.setVisibility(View.VISIBLE);cancelReference.setVisibility(View.VISIBLE);
        });
        confirmReference.setOnClickListener(v->rememberVisual());
        cancelReference.setOnClickListener(v->{cancelVisual();refreshReferenceControls();});
        compareReference=referenceButton(R.id.learning_ref_compare,R.string.learn_ref_compare,controls);compareReference.setOnClickListener(v->compareVisual());
        clearReference=referenceButton(R.id.learning_ref_clear,R.string.learn_ref_clear,controls);clearReference.setOnClickListener(v->{
            cancelVisual();io.github.adkiller.learning.LearningReference.clear();refreshReferenceControls();visualStatus.setText(getString(R.string.learn_ref_missing));
        });
        refreshReferenceControls();
        Button close=new Button(this);close.setText(getString(R.string.learn_close));close.setAllCaps(false);close.setMinHeight(dp(48));close.setOnClickListener(v->{discard();finish();});controls.addView(close);
        scroller.addView(controls);body.addView(scroller,new LinearLayout.LayoutParams(-1,Math.min(dp(230),getResources().getDisplayMetrics().heightPixels/2)));
        getSharedPreferences("local",MODE_PRIVATE).registerOnSharedPreferenceChangeListener(configurationChanged);observing=true;
        setContentView(body);body.requestApplyInsets();
        main.postDelayed(expiry,Math.max(1,LearningFrame.KEEP_MS-(SystemClock.elapsedRealtime()-result.capturedAt)));
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private boolean valid() {
        if(result==null || !LearningFrame.fresh(SystemClock.elapsedRealtime(),result.capturedAt))return false;
        Store s=new Store(this);Config c=s.load();
        boolean unlocked=!getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()
                && getSystemService(android.os.PowerManager.class).isInteractive();
        return io.github.adkiller.core.LearningGuard.allowed(result.frame.packageName,getPackageName(),c.enabledApps,c.whitelist,
                !c.master,!c.privileged,s.consented(),unlocked,c.localRevision==result.frame.revision);
    }
    private void saveDraft() {
        if(!valid() || selected==null){discard();finish();return;}
        Store store=new Store(this);Config c=store.load();
        if(c.rules.size()>=Config.MAX_RULES){Toast.makeText(this,getString(R.string.learn_capacity),Toast.LENGTH_SHORT).show();return;}
        Rule draft=result.frame.draft(selected,"learn-"+UUID.randomUUID());
        for(Rule r:c.rules)if(r.gkd==null && r.packageName.equals(draft.packageName) && r.label.equals(draft.label)
                && r.viewId.equals(draft.viewId) && r.textOnly==draft.textOnly){Toast.makeText(this,getString(R.string.learn_duplicate),Toast.LENGTH_SHORT).show();return;}
        c.rules.add(draft);c.master=false;
        try{store.save(c);Toast.makeText(this,getString(R.string.learn_saved),Toast.LENGTH_LONG).show();discard();finish();}
        catch(IllegalArgumentException tooLarge){Toast.makeText(this,getString(R.string.learn_too_large),Toast.LENGTH_SHORT).show();}
    }
    private void analyzeVisual(){
        if(!valid() || selected==null){discard();finish();return;}
        cancelVisual();final long token=visualGeneration;
        final LearningBuffer.Result frozen=result;
        final LearningFrame.Target reference=selected;
        visualBusy=true;refreshReferenceControls();visualStatus.setText(getString(R.string.learn_visual_running));
        visualTask=io.github.adkiller.learning.LearningVisual.analyze(frozen.bitmap,frozen.frame,reference,
                ()->token==visualGeneration && LearningFrame.fresh(SystemClock.elapsedRealtime(),frozen.capturedAt),
                report->main.post(()->{
                    if(token!=visualGeneration || !valid())return;
                    visualTask=null;visualBusy=false;refreshReferenceControls();
                    visualStatus.setTag(report==null?"UNAVAILABLE":report.failure.name());
                    visualStatus.setText(report!=null && report.status==io.github.adkiller.core.RoiTemplate.Status.COMPLETE
                            ?getString(R.string.learn_visual_report,report.scores.size(),report.similarCount)
                            :getString(R.string.learn_visual_incomplete));
                }));
        if(visualTask==null){visualBusy=false;refreshReferenceControls();visualStatus.setText(getString(R.string.learn_visual_incomplete));}
    }
    private void analyzeComponents(){
        if(!valid() || selected==null)return;
        cancelVisual();final long token=visualGeneration;
        final LearningBuffer.Result frozen=result;final LearningFrame.Target target=selected;
        visualBusy=true;refreshReferenceControls();visualStatus.setText(getString(R.string.learn_visual_running));
        visualTask=io.github.adkiller.learning.LearningVisual.components(frozen.bitmap,frozen.frame,target,
                ()->token==visualGeneration && LearningFrame.fresh(SystemClock.elapsedRealtime(),frozen.capturedAt),
                inspection->main.post(()->{
                    if(token!=visualGeneration || !valid())return;
                    visualTask=null;visualBusy=false;refreshReferenceControls();
                    io.github.adkiller.core.RoiComponents.Result report=inspection==null?null:inspection.result;
                    visualStatus.setTag(R.id.learning_components_timing,inspection==null?null:inspection.timing);
                    visualStatus.setTag(R.id.learning_components_checkpoint,report==null?null:report.checkpoint);
                    visualStatus.setTag(R.id.learning_components_reads,inspection==null?null:inspection.sourceReads);
                    visualStatus.setTag(R.id.learning_components_buffer,inspection==null?null:inspection.bufferedPixels);
                    visualStatus.setTag(R.id.learning_components_runtime,inspection==null?null:inspection.runtimeDelta);
                    visualStatus.setTag(report==null?"UNAVAILABLE":report.failure.name());
                    visualStatus.setTag(R.id.learning_components,report==null?"UNAVAILABLE":report.stage.name());
                    visualStatus.setText(report!=null && report.complete()
                            ?getString(R.string.learn_components_report,report.sampledWidth,report.sampledHeight,
                                    report.darkCount,report.lightCount,report.foregroundCells,report.largestCells)
                            :getString(R.string.learn_components_incomplete));
                }));
        if(visualTask==null){visualBusy=false;refreshReferenceControls();visualStatus.setText(getString(R.string.learn_components_incomplete));}
    }
    private void recognizeLine(){
        if(!valid() || selected==null)return;
        cancelVisual();final long token=visualGeneration;
        final LearningBuffer.Result frozen=result;final LearningFrame.Target target=selected;
        visualBusy=true;refreshReferenceControls();visualStatus.setText(getString(R.string.learn_ocr_running));
        visualTask=io.github.adkiller.learning.LearningVisual.recognize(getAssets(),frozen.bitmap,frozen.frame,target,
                ()->token==visualGeneration && LearningFrame.fresh(SystemClock.elapsedRealtime(),frozen.capturedAt),
                report->main.post(()->{
                    if(token!=visualGeneration || !valid())return;
                    visualTask=null;visualBusy=false;refreshReferenceControls();
                    visualStatus.setTag(report==null?"UNAVAILABLE":report.failure.name());
                    visualStatus.setText(report==null || !report.complete()?getString(R.string.learn_ocr_incomplete)
                            :report.text.value.isEmpty()?getString(R.string.learn_ocr_empty)
                            :getString(R.string.learn_ocr_report,android.text.BidiFormatter.getInstance().unicodeWrap(report.text.value),(double)report.text.confidence));
                }));
        if(visualTask==null){visualBusy=false;refreshReferenceControls();visualStatus.setText(getString(R.string.learn_ocr_incomplete));}
    }
    private Button referenceButton(int id,int label,LinearLayout controls){
        Button button=new Button(this);button.setId(id);button.setText(getString(label));button.setAllCaps(false);button.setMinHeight(dp(48));
        button.setFilterTouchesWhenObscured(true);
        button.setOnTouchListener((v,event)->(event.getFlags()&(MotionEvent.FLAG_WINDOW_IS_OBSCURED|MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED))!=0);
        controls.addView(button);return button;
    }
    private void refreshReferenceControls(){
        if(rememberReference==null || result==null)return;
        rememberReference.setEnabled(selected!=null && !visualBusy);
        if(analyze!=null)analyze.setEnabled(selected!=null && !visualBusy);
        if(components!=null)components.setEnabled(selected!=null && !visualBusy);
        if(ocr!=null)ocr.setEnabled(selected!=null && !visualBusy);
        if(compareReference==null)return;
        io.github.adkiller.core.VisualReference.Snapshot reference=io.github.adkiller.learning.LearningReference.get(this,result.frame);
        compareReference.setEnabled(reference!=null && !visualBusy);
        clearReference.setEnabled(io.github.adkiller.learning.LearningReference.present(this));
        main.removeCallbacks(referenceExpiry);
        if(reference!=null)main.postDelayed(referenceExpiry,Math.max(1,LearningFrame.KEEP_MS-(SystemClock.elapsedRealtime()-reference.capturedAt)));
    }
    private void rememberVisual(){
        if(referenceConsent==null || referenceConsent.getVisibility()!=View.VISIBLE || confirmReference.getVisibility()!=View.VISIBLE)return;
        if(!valid() || selected==null){discard();finish();return;}
        cancelVisual();final long token=visualGeneration;
        final long referenceGeneration=io.github.adkiller.learning.LearningReference.generation();
        final LearningBuffer.Result frozen=result;final LearningFrame.Target target=selected;
        visualBusy=true;refreshReferenceControls();visualStatus.setText(getString(R.string.learn_visual_running));
        visualTask=io.github.adkiller.learning.LearningVisual.remember(frozen.bitmap,frozen.frame,target,
                ()->token==visualGeneration && LearningFrame.fresh(SystemClock.elapsedRealtime(),frozen.capturedAt),
                extraction->main.post(()->{
                    if(token!=visualGeneration || !valid())return;
                    boolean kept=extraction!=null && extraction.template!=null
                            && io.github.adkiller.learning.LearningReference.publish(this,extraction.template,frozen.frame,target,frozen.capturedAt,referenceGeneration);
                    visualStatus.setTag(kept?"NONE":extraction==null?"UNAVAILABLE":extraction.template!=null?"SCOPE":extraction.failure.name());
                    visualTask=null;visualBusy=false;refreshReferenceControls();
                    visualStatus.setText(getString(kept?R.string.learn_ref_kept:R.string.learn_visual_incomplete));
                }));
        if(visualTask==null){visualBusy=false;refreshReferenceControls();visualStatus.setText(getString(R.string.learn_visual_incomplete));}
    }
    private void compareVisual(){
        if(!valid()){discard();finish();return;}
        cancelVisual();final long token=visualGeneration;
        final LearningBuffer.Result frozen=result;
        final io.github.adkiller.core.VisualReference.Snapshot reference=io.github.adkiller.learning.LearningReference.get(this,frozen.frame);
        if(reference==null){refreshReferenceControls();visualStatus.setText(getString(R.string.learn_ref_missing));return;}
        final long referenceGeneration=io.github.adkiller.learning.LearningReference.generation();
        visualBusy=true;refreshReferenceControls();visualStatus.setText(getString(R.string.learn_visual_running));
        visualTask=io.github.adkiller.learning.LearningVisual.compare(reference,frozen.bitmap,frozen.frame,
                ()->token==visualGeneration && referenceGeneration==io.github.adkiller.learning.LearningReference.generation()
                        && LearningFrame.fresh(SystemClock.elapsedRealtime(),frozen.capturedAt) && LearningFrame.fresh(SystemClock.elapsedRealtime(),reference.capturedAt),
                report->main.post(()->{
                    if(token!=visualGeneration || !valid())return;
                    if(reference!=io.github.adkiller.learning.LearningReference.get(this,frozen.frame)){cancelVisual();refreshReferenceControls();return;}
                    visualTask=null;visualBusy=false;refreshReferenceControls();
                    visualStatus.setTag(report==null?"UNAVAILABLE":report.failure.name());
                    visualStatus.setText(report!=null && report.status==io.github.adkiller.core.RoiTemplate.Status.COMPLETE
                            ?getString(R.string.learn_ref_report,report.scores.size(),report.similarCount):getString(R.string.learn_visual_incomplete));
                }));
        if(visualTask==null){visualBusy=false;refreshReferenceControls();visualStatus.setText(getString(R.string.learn_visual_incomplete));}
    }
    private void cancelVisual(){
        visualGeneration++;visualBusy=false;
        if(referenceConsent!=null){referenceConsent.setVisibility(View.GONE);confirmReference.setVisibility(View.GONE);cancelReference.setVisibility(View.GONE);}
        if(visualTask!=null){visualTask.cancel(true);visualTask=null;}
        if(visualStatus!=null){
            visualStatus.setTag(null);visualStatus.setTag(R.id.learning_components,null);
            visualStatus.setTag(R.id.learning_components_timing,null);
            visualStatus.setTag(R.id.learning_components_checkpoint,null);
            visualStatus.setTag(R.id.learning_components_reads,null);
            visualStatus.setTag(R.id.learning_components_buffer,null);
            visualStatus.setTag(R.id.learning_components_runtime,null);
            visualStatus.setText(getString(R.string.learn_visual_idle));
        }
    }
    private void discard() {
        cancelVisual();main.removeCallbacksAndMessages(null);selected=null;
        if(analyze!=null)analyze.setEnabled(false);
        if(observing){getSharedPreferences("local",MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(configurationChanged);observing=false;}
        if(preview!=null)preview.clear();
        // Do not recycle a bitmap potentially referenced by RenderThread. Drop all app-owned references.
        result=null;
    }
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if(focus)hadFocus=true;else if(hadFocus && result!=null){discard();finish();}
    }
    @Override protected void onPause(){super.onPause();discard();finish();}
    @Override protected void onDestroy(){discard();super.onDestroy();}
}
