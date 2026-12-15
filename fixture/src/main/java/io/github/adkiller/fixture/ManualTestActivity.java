package io.github.adkiller.fixture;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Optional human-operated fixture menu, not part of the production APK. No automation client,
 * Shizuku connection, app configuration access, permissions, network or stored observations.
 * Never accepts/forwards external extras. Existing CI fixture Activity semantics remain unchanged.
 */
public final class ManualTestActivity extends Activity {
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        int padding=dp(20);body.setPadding(padding,padding,padding,padding);scroll.addView(body);
        scroll.setOnApplyWindowInsetsListener((view,insets)->{
            if(android.os.Build.VERSION.SDK_INT>=30){
                android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());
                view.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            }else view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        TextView title=text(R.string.manual_title,22);title.setId(R.id.manual_title);body.addView(title);
        body.addView(text(R.string.manual_notice,16));
        add(body,R.id.manual_single,R.string.manual_single,()->launch("memoHideOnClick"));
        add(body,R.id.manual_persistent,R.string.manual_persistent,()->launch(null));
        add(body,R.id.manual_chain,R.string.manual_chain,()->launch("advancedChain"));
        add(body,R.id.manual_chain_keep,R.string.manual_chain_keep,()->{
            Intent intent=new Intent(this,FixtureActivity.class);
            intent.putExtra("advancedChain",true);intent.putExtra("advancedKeepTarget",true);startActivity(intent);
        });
        add(body,R.id.manual_editable,R.string.manual_editable,()->launch("editable"));
        add(body,R.id.manual_secure,R.string.manual_secure,()->launch("secure"));
        body.addView(text(R.string.manual_footer,15));
        setContentView(scroll);
    }
    private void launch(String flag){
        Intent intent=new Intent(this,FixtureActivity.class);
        if(flag!=null)intent.putExtra(flag,true);
        startActivity(intent);
    }
    private TextView text(int resource,int size){
        TextView view=new TextView(this);view.setText(resource);view.setTextSize(size);view.setTextColor(0xFF17221E);
        view.setPadding(0,dp(8),0,dp(12));return view;
    }
    private void add(LinearLayout body,int id,int resource,Runnable open){
        Button button=new Button(this);button.setId(id);button.setText(resource);button.setAllCaps(false);
        button.setMinHeight(dp(48));button.setOnClickListener(view->open.run());
        body.addView(button,new LinearLayout.LayoutParams(-1,-2));
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
}
