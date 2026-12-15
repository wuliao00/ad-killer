package io.github.adkiller.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import io.github.adkiller.R;
import io.github.adkiller.core.*;
import io.github.adkiller.data.PrivateDnsJournal;
import io.github.adkiller.privileged.PrivateDnsConnection;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import rikka.shizuku.Shizuku;

/** Private, foreground-only DNS control surface. No intents/extras trigger writes or choose a provider. */
public final class PrivateDnsActivity extends LocalizedActivity {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private PrivateDnsConnection connection;
    private PrivateDnsJournal journal;
    private TextView status,recovery;
    private EditText host;
    private Button apply,restore,forget,read,authorize;
    private volatile boolean foreground;
    private boolean busy,permissionListener;
    private PrivateDnsState displayed;
    private String displayedRecord;
    private AlertDialog confirmation;
    private final Shizuku.OnRequestPermissionResultListener permission=(request,result)->{
        if(request==61)main.post(()->{
            if(!isDestroyed())status.setText(result==PackageManager.PERMISSION_GRANTED?R.string.dns_permission_ok:R.string.dns_need_service);
        });
    };
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        journal=new PrivateDnsJournal(this);connection=new PrivateDnsConnection(this,()->foreground);
        boolean dark=(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                ==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int bg=dark?0xff121a17:0xfff6f7f9,ink=dark?0xffe7eee9:0xff17221e;
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        if(!dark)getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(bg);
        FrameLayout frame=new FrameLayout(this);scroll.addView(frame);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(24),dp(20),dp(24),dp(32));
        FrameLayout.LayoutParams width=new FrameLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels,dp(720)),ViewGroup.LayoutParams.WRAP_CONTENT,Gravity.CENTER_HORIZONTAL);
        frame.addView(body,width);
        frame.setOnApplyWindowInsetsListener((v,insets)->{
            width.width=Math.min(getResources().getDisplayMetrics().widthPixels-insets.getSystemWindowInsetLeft()-insets.getSystemWindowInsetRight(),dp(720));
            body.setLayoutParams(width);v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;});
        label(body,getString(R.string.dns_title),26,ink,true);
        label(body,getString(R.string.dns_intro),15,ink,false);
        label(body,getString(R.string.dns_recovery_warning),14,ink,false);
        status=label(body,getString(R.string.dns_not_read),15,ink,true);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        recovery=label(body,"",14,ink,false);recovery.setTextIsSelectable(true);
        authorize=button(body,R.string.dns_authorize,()->{
            try{if(!Shizuku.pingBinder() || Shizuku.isPreV11()){status.setText(R.string.dns_need_service);return;}
                Shizuku.requestPermission(61);
            }catch(RuntimeException unavailable){status.setText(R.string.dns_need_service);}
        });
        read=button(body,R.string.dns_read,()->run(()->{displayed=connection.read();return null;}));
        host=new EditText(this);host.setSingleLine(true);host.setTextColor(ink);host.setHintTextColor(dark?0xffa3b5ac:0xff52645d);
        host.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        host.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        host.setHint(R.string.dns_host_hint);host.setMinHeight(dp(56));host.setFilterTouchesWhenObscured(true);
        host.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        host.setSaveEnabled(false);body.addView(host,new LinearLayout.LayoutParams(-1,-2));
        apply=button(body,R.string.dns_apply,this::confirmApply);
        restore=button(body,R.string.dns_restore,this::confirmRestore);
        forget=button(body,R.string.dns_forget,this::confirmForget);
        Button system=button(body,R.string.dns_system,()->{});
        system.setOnClickListener(v->{try{startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));}catch(RuntimeException unavailable){status.setText(R.string.dns_error);}});
        button(body,R.string.dns_done,()->{}).setOnClickListener(v->finish());
        setContentView(scroll);frame.requestApplyInsets();
        try{Shizuku.addRequestPermissionResultListener(permission);permissionListener=true;}catch(RuntimeException unavailable){status.setText(R.string.dns_need_service);}
        showRecord();setBusy(false);
        if(Build.VERSION.SDK_INT<28 || android.os.Process.myUid()/100000!=0){
            authorize.setEnabled(false);read.setEnabled(false);apply.setEnabled(false);restore.setEnabled(false);status.setText(R.string.dns_unsupported);
        }
    }
    private TextView label(LinearLayout parent,String value,int size,int color,boolean bold){
        TextView view=new TextView(this);view.setText(value);view.setTextSize(size);view.setTextColor(color);
        view.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));view.setPadding(0,dp(8),0,dp(12));
        parent.addView(view,new LinearLayout.LayoutParams(-1,-2));return view;
    }
    private Button button(LinearLayout parent,int title,Runnable action){
        Button button=new Button(this);button.setText(title);button.setAllCaps(false);button.setMinHeight(dp(52));
        button.setFilterTouchesWhenObscured(true);button.setOnTouchListener((v,event)->
                (event.getFlags() & (android.view.MotionEvent.FLAG_WINDOW_IS_OBSCURED|android.view.MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED))!=0);
        button.setOnClickListener(v->{if(!busy && foreground)action.run();});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(8);parent.addView(button,lp);return button;
    }
    private String value(String text){return text==null?getString(R.string.dns_null):text.isEmpty()?getString(R.string.dns_empty):text;}
    private String describe(PrivateDnsState state){return getString(R.string.dns_state,value(state.mode),value(state.host));}
    private void showRecord(){
        displayedRecord=journal.read();
        if(displayedRecord==null){recovery.setText(R.string.dns_no_saved);return;}
        try{PrivateDnsRecovery saved=PrivateDnsRecovery.parse(displayedRecord);
            recovery.setText(getString(R.string.dns_saved,describe(saved.before),describe(saved.target)));
        }catch(Exception invalid){recovery.setText(R.string.dns_corrupt);}
    }
    private void setBusy(boolean value){
        busy=value;boolean supported=Build.VERSION.SDK_INT>=28 && android.os.Process.myUid()/100000==0;
        read.setEnabled(!value && supported);authorize.setEnabled(!value && supported);
        apply.setEnabled(!value && supported && !journal.exists());restore.setEnabled(!value && supported && journal.exists());
        host.setEnabled(!value && supported && !journal.exists());forget.setEnabled(!value && supported && journal.exists());
    }
    private void confirmApply(){
        if(displayed==null){status.setText(R.string.dns_need_read);return;}
        String provider=host.getText().toString();
        if(!PrivateDnsState.validHost(provider)){host.setError(getString(R.string.dns_bad_host));return;}
        PrivateDnsState expected=displayed;
        confirm(R.string.dns_confirm_apply,getString(R.string.dns_apply_notice,describe(expected),provider),
                ()->run(()->PrivateDnsRecovery.apply(journal,connection,expected,provider)));
    }
    private void confirmRestore(){
        if(displayed==null){status.setText(R.string.dns_need_read);return;}
        PrivateDnsState expected=displayed;String record=displayedRecord;
        try{PrivateDnsRecovery saved=PrivateDnsRecovery.parse(record);
            confirm(R.string.dns_confirm_restore,getString(R.string.dns_restore_notice,describe(saved.before)),()->run(()->{
                if(!java.util.Objects.equals(record,journal.read()))throw new IllegalStateException("DNS recovery record changed");
                return PrivateDnsRecovery.restore(journal,connection,expected);
            }));
        }catch(Exception invalid){status.setText(R.string.dns_corrupt);}
    }
    private void confirmForget(){
        if(displayed==null){status.setText(R.string.dns_need_read);return;}
        PrivateDnsState expected=displayed;String record=displayedRecord;
        confirm(R.string.dns_forget,getString(R.string.dns_forget_notice,describe(expected)),()->run(()->{
            if(!PrivateDnsRecovery.forget(journal,connection,record,expected))
                return new PrivateDnsTransaction.Result(PrivateDnsTransaction.Status.CONFLICT,null);
            return new PrivateDnsTransaction.Result(PrivateDnsTransaction.Status.UNCHANGED,expected);
        }));
    }
    private void confirm(int title,String message,Runnable action){
        confirmation=new AlertDialog.Builder(this).setTitle(title).setMessage(message).setNegativeButton(R.string.dns_cancel,null)
                .setPositiveButton(R.string.dns_confirm,(d,w)->{if(foreground)action.run();}).create();
        confirmation.setOnShowListener(d->{Button positive=confirmation.getButton(AlertDialog.BUTTON_POSITIVE);
            positive.setFilterTouchesWhenObscured(true);positive.setOnTouchListener((v,event)->(event.getFlags() &
                    (android.view.MotionEvent.FLAG_WINDOW_IS_OBSCURED|android.view.MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED))!=0);});
        confirmation.show();
    }
    private interface Operation{PrivateDnsTransaction.Result perform()throws Exception;}
    private void run(Operation operation){
        if(!foreground || busy)return;
        if(!PrivateDnsConnection.authorized()){status.setText(R.string.dns_need_service);return;}
        setBusy(true);status.setText(R.string.dns_busy);
        worker.execute(()->{
            PrivateDnsTransaction.Result result=null;boolean failed=false;
            try{if(!foreground)throw new IllegalStateException("No foreground confirmation");result=operation.perform();}
            catch(Exception unavailable){failed=true;displayed=null;}
            PrivateDnsTransaction.Result done=result;boolean error=failed;
            main.post(()->{if(isDestroyed())return;
                if(done!=null)displayed=done.actual;
                showRecord();setBusy(false);
                int message=error?R.string.dns_error:done==null?R.string.dns_read_complete:resultMessage(done.status);
                status.setText(getString(message)+(displayed==null?"":"\n\n"+describe(displayed)));
            });
        });
    }
    private int resultMessage(PrivateDnsTransaction.Status status){
        switch(status){case APPLIED:return R.string.dns_applied;case UNCHANGED:return R.string.dns_unchanged;
            case CONFLICT:return R.string.dns_conflict;case ROLLED_BACK:return R.string.dns_rolled_back;default:return R.string.dns_error;}
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    @Override protected void onResume(){super.onResume();foreground=true;
        if(journal!=null && !busy){displayed=null;showRecord();setBusy(false);status.setText(R.string.dns_not_read);}
    }
    @Override protected void onPause(){foreground=false;if(confirmation!=null)confirmation.dismiss();super.onPause();}
    @Override protected void onDestroy(){
        foreground=false;connection.close();worker.shutdown();main.removeCallbacksAndMessages(null);
        if(permissionListener)Shizuku.removeRequestPermissionResultListener(permission);super.onDestroy();
    }
}
