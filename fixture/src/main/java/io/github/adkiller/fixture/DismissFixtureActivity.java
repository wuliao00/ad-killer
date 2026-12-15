package io.github.adkiller.fixture;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Synthetic semantic/negative targets, not replicas of supplied private screenshots or real ad SDKs. */
public final class DismissFixtureActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        int scenario=getIntent().getIntExtra("dismissCase",0);
        FrameLayout root=new FrameLayout(this);root.setBackgroundColor(0xfff6f7f9);
        TextView count=new TextView(this);count.setText("fixture-click-count:0");count.setId(R.id.click_count);
        root.addView(count,new FrameLayout.LayoutParams(-1,dp(40),Gravity.CENTER));
        Button target=new Button(this);target.setAllCaps(false);target.setPadding(0,0,0,0);
        target.setMinWidth(0);target.setMinHeight(0);target.setTextSize(12);target.setId(R.id.skip);
        boolean skip=scenario==0 || scenario==15;
        if(scenario==1)target.setContentDescription("关闭广告");
        else target.setText(scenario==0?"５s\u00a0跳过":scenario==15?"Skip ad (5s)":scenario==3?"×":
                scenario==4?"全部收下":scenario==14?"关闭":"关闭广告");
        if(scenario==5)target.setContentDescription("领取优惠");
        target.setOnClickListener(v->{count.setText("fixture-click-count:1");target.setVisibility(View.GONE);});
        if(scenario==13)target.setClickable(false);
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(dp(skip?110:64),dp(48),
                skip?Gravity.TOP|Gravity.RIGHT:Gravity.BOTTOM|(scenario==10?Gravity.LEFT:Gravity.CENTER_HORIZONTAL));
        if(skip){p.topMargin=dp(24);p.rightMargin=dp(16);}else p.bottomMargin=dp(110);
        root.addView(target,p);setContentView(root);
        if(!skip)root.post(()->{p.bottomMargin=Math.round(root.getHeight()*.18f);target.setLayoutParams(p);});
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
}
