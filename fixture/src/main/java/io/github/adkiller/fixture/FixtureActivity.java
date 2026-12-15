package io.github.adkiller.fixture;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Standalone synthetic CI/manual window, no ad SDK, permissions or private data; click counter is observable by tests. Not bundled in user APK. */
public class FixtureActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if(getIntent().getBooleanExtra("secure",false))getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        FrameLayout root=new FrameLayout(this);root.setBackgroundColor(0xFFF6F7F9);
        TextView note=new TextView(this);note.setText("fixture-click-count:0");note.setId(R.id.click_count);note.setTextColor(0xFF17221E);note.setGravity(Gravity.CENTER);
        root.addView(note,new FrameLayout.LayoutParams(-1,-1));
        if(getIntent().getBooleanExtra("advancedChain",false)){advanced(root,note);setContentView(root);return;}
        Button skip=new Button(this);String caption=getIntent().getBooleanExtra("memoAlternateLabel",false)?"Skip ad":"跳过广告";
        // Exact Latin test literals must not depend on the theme's textAllCaps transformation.
        if(getIntent().getBooleanExtra("memoAlternateLabel",false))skip.setAllCaps(false);
        if(getIntent().getBooleanExtra("memoDescription",false))skip.setContentDescription(caption);else skip.setText(caption);
        skip.setId(R.id.skip);final int[] clicks={0};skip.setOnClickListener(v->{
            note.setText("fixture-click-count:"+(++clicks[0]));
            if(getIntent().getBooleanExtra("memoHideOnClick",false))skip.setVisibility(android.view.View.GONE);
        });
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(dp(110),dp(48),Gravity.TOP|Gravity.RIGHT);
        p.topMargin=dp(24);p.rightMargin=dp(16);root.addView(skip,p);
        if(getIntent().getBooleanExtra("ordered",false)){
            TextView secondCount=new TextView(this);secondCount.setText("fixture-second-count:0");secondCount.setId(R.id.click_second_count);
            FrameLayout.LayoutParams counter=new FrameLayout.LayoutParams(-1,dp(40),Gravity.BOTTOM);root.addView(secondCount,counter);
            Button second=new Button(this);second.setText("Skip ad");second.setId(R.id.skip_second);final int[] secondClicks={0};
            second.setOnClickListener(v->secondCount.setText("fixture-second-count:"+(++secondClicks[0])));
            FrameLayout.LayoutParams position=new FrameLayout.LayoutParams(dp(110),dp(48),Gravity.TOP|Gravity.RIGHT);
            position.topMargin=dp(84);position.rightMargin=dp(16);root.addView(second,position);
        }
        if(getIntent().getBooleanExtra("editable",false)){
            EditText input=new EditText(this);input.setHint("测试输入，不应被截图学习");
            FrameLayout.LayoutParams e=new FrameLayout.LayoutParams(-1,dp(56),Gravity.CENTER);root.addView(input,e);
        }
        setContentView(root);
    }
    private void advanced(FrameLayout root,TextView firstCount){
        int[] ids={R.id.skip,R.id.skip_second,R.id.skip_third},counterIds={R.id.click_count,R.id.click_second_count,R.id.click_third_count};
        String[] names={"fixture-click-count:","fixture-second-count:","fixture-third-count:"};
        Button[] buttons=new Button[3];TextView[] counters=new TextView[3];int[] clicks=new int[3];
        for(int i=0;i<3;i++){
            final int index=i;counters[i]=i==0?firstCount:new TextView(this);counters[i].setId(counterIds[i]);counters[i].setText(names[i]+"0");
            if(i>0){FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(-1,dp(32),Gravity.BOTTOM);pos.bottomMargin=dp(i*34);root.addView(counters[i],pos);}
            buttons[i]=new Button(this);buttons[i].setText("跳过广告");buttons[i].setAllCaps(false);buttons[i].setId(ids[i]);
            buttons[i].setVisibility(i==0?android.view.View.VISIBLE:android.view.View.GONE);
            FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(dp(110),dp(48),Gravity.TOP|Gravity.RIGHT);pos.topMargin=dp(24+i*60);pos.rightMargin=dp(16);root.addView(buttons[i],pos);
            buttons[i].setOnClickListener(v->{counters[index].setText(names[index]+(++clicks[index]));
                if(!getIntent().getBooleanExtra("advancedKeepTarget",false)){
                    buttons[index].setVisibility(android.view.View.GONE);if(index<2)buttons[index+1].setVisibility(android.view.View.VISIBLE);
                }
            });
        }
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
}
