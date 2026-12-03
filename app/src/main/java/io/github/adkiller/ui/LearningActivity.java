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
import io.github.adkiller.core.LearningFrame;
import io.github.adkiller.core.Rule;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;
import io.github.adkiller.learning.LearningBuffer;
import java.util.Locale;
import java.util.UUID;

/** Private, secure, single-use preview. Leaving it discards bitmap and trace; no image export. */
@android.annotation.TargetApi(34)
public final class LearningActivity extends Activity {
    private final Handler main=new Handler(Looper.getMainLooper());
    private LearningBuffer.Result result;
    private LearningPreviewView preview;
    private LearningFrame.Target selected;
    private TextView details;
    private Button save;
    private int candidate=-1;
    private boolean hadFocus, observing;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener configurationChanged=(prefs,key)->{
        if("config".equals(key) && result!=null && !valid()){discard();finish();}
    };
    private final Runnable expiry=()->{discard();Toast.makeText(this,"截图学习已过期，已清除",Toast.LENGTH_SHORT).show();finish();};
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(android.os.Build.VERSION.SDK_INT<34){finish();return;}
        result=state==null?LearningBuffer.take():null;
        if(!valid()){discard();Toast.makeText(this,"没有有效定格；请重新单次采集",Toast.LENGTH_SHORT).show();finish();return;}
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
        TextView title=new TextView(this);title.setText("定格学习 · 不执行点击");title.setTextSize(22);title.setTextColor(ink);body.addView(title);
        TextView hint=new TextView(this);hint.setText("单次内存预览，60 秒内有效；切到后台或失去焦点即清除。点选/拖动查看坐标，保存项默认禁用。");hint.setTextSize(13);hint.setTextColor(ink);body.addView(hint);
        preview=new LearningPreviewView(this,result.bitmap,result.frame,(point,target)->{
            selected=target;save.setEnabled(target!=null);
            String position=point==null?"请点选图片或选择候选":String.format(Locale.ROOT,"屏幕坐标 (%d, %d) · 窗口归一化 (%.4f, %.4f)",
                    point.x,point.y,(double)(point.x-result.frame.left)/result.frame.width,(double)(point.y-result.frame.top)/result.frame.height);
            details.setText(position+"\n"+(target==null?"此处没有安全的跳过候选，不生成坐标点击规则":target.label+" · "+(target.viewId.isEmpty()?"无控件 ID":target.viewId)));
        });
        body.addView(preview,new LinearLayout.LayoutParams(-1,0,1));
        ScrollView scroller=new ScrollView(this);LinearLayout controls=new LinearLayout(this);controls.setOrientation(LinearLayout.VERTICAL);
        details=new TextView(this);details.setTextSize(13);details.setTextColor(ink);
        details.setText(result.frame.packageName+"\n候选 "+result.frame.targets.size()+" 个；原图、坐标和轨迹不会写入文件。");controls.addView(details);
        Button next=new Button(this);next.setText("下个候选 · 无需触摸图片");next.setAllCaps(false);next.setMinHeight(dp(48));
        next.setEnabled(!result.frame.targets.isEmpty());next.setOnClickListener(v->{candidate=(candidate+1)%result.frame.targets.size();preview.select(result.frame.targets.get(candidate));});controls.addView(next);
        save=new Button(this);save.setText("保存禁用草稿并清除图片");save.setAllCaps(false);save.setMinHeight(dp(48));save.setEnabled(false);save.setFilterTouchesWhenObscured(true);
        save.setOnTouchListener((v,event)->(event.getFlags()&(MotionEvent.FLAG_WINDOW_IS_OBSCURED|MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED))!=0);
        save.setOnClickListener(v->saveDraft());controls.addView(save);
        Button close=new Button(this);close.setText("清除并关闭");close.setAllCaps(false);close.setMinHeight(dp(48));close.setOnClickListener(v->{discard();finish();});controls.addView(close);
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
        if(c.rules.size()>=500){Toast.makeText(this,"已达 500 条规则，未保存",Toast.LENGTH_SHORT).show();return;}
        Rule draft=result.frame.draft(selected,"learn-"+UUID.randomUUID());
        for(Rule r:c.rules)if(r.gkd==null && r.packageName.equals(draft.packageName) && r.label.equals(draft.label)
                && r.viewId.equals(draft.viewId) && r.textOnly==draft.textOnly){Toast.makeText(this,"已有相同规则，未重复添加",Toast.LENGTH_SHORT).show();return;}
        c.rules.add(draft);c.master=false;
        try{store.save(c);Toast.makeText(this,"已保存禁用草稿；请在规则页检查后手动启用",Toast.LENGTH_LONG).show();discard();finish();}
        catch(IllegalArgumentException tooLarge){Toast.makeText(this,"超出配置容量，未保存",Toast.LENGTH_SHORT).show();}
    }
    private void discard() {
        main.removeCallbacksAndMessages(null);selected=null;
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
