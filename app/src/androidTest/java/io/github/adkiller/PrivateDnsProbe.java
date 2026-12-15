package io.github.adkiller;

import android.app.*;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.*;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import io.github.adkiller.core.*;
import io.github.adkiller.data.*;
import io.github.adkiller.privileged.*;
import io.github.adkiller.ui.PrivateDnsActivity;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Real Settings provider writes under instrumentation's temporary shell permission, emulator only.
 * This does not pretend that Shizuku daemon/OEM/physical-device acceptance has been performed. */
final class PrivateDnsProbe {
    static void run(Instrumentation test)throws Exception{
        UiAutomation automation=test.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
        try(InputStream stream=new ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("getprop ro.kernel.qemu"))){
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[64];int n;
            while((n=stream.read(buffer))!=-1){if(bytes.size()>128)throw new AssertionError("Unexpected emulator check output");bytes.write(buffer,0,n);}
            check("1".equals(new String(bytes.toByteArray(),StandardCharsets.UTF_8).trim()),"Refuse DNS settings test on a non-emulator device");
        }
        ActivityInfo info=test.getTargetContext().getPackageManager().getActivityInfo(new android.content.ComponentName(test.getTargetContext(),PrivateDnsActivity.class),0);
        check(!info.exported,"DNS control Activity is public");
        PrivateDnsJournal journal=new PrivateDnsJournal(test.getTargetContext());
        check(!journal.exists(),"Refuse to overwrite an existing DNS recovery record");
        try{new PrivateDnsService(test.getTargetContext()).read();throw new AssertionError("Ordinary UID accessed privileged DNS service");}
        catch(SecurityException expected){/* Never bypass UID guard for production UserService. */}
        for(String language:new String[]{"zh","en","ja"}){
            android.content.res.Configuration cfg=new android.content.res.Configuration(test.getTargetContext().getResources().getConfiguration());cfg.setLocale(Locale.forLanguageTag(language));
            android.content.Context localized=test.getTargetContext().createConfigurationContext(cfg);
            String title=localized.getString(R.string.dns_title);
            check(!title.isEmpty(),"Missing localized DNS title");
            check(localized.getString(R.string.dns_apply_notice,"before","dns.example.org").contains("dns.example.org"),"Broken localized DNS format");
        }
        if(Build.VERSION.SDK_INT>=29)exerciseProvider(test,automation,journal);
        // Display a prepared (not applied) record without granting settings access or connecting Shizuku.
        PrivateDnsRecovery saved=new PrivateDnsRecovery(new PrivateDnsState(null,null),PrivateDnsState.enabled("dns.example.org"));
        check(journal.write(saved.encode()),"Cannot persist UI recovery fixture");
        Activity activity=null;
        try{
            new Store(test.getTargetContext()).reset();check(journal.exists(),"Ordinary reset destroyed DNS recovery record");
            check(!new Config().toJson().toString().contains("dns.example.org"),"DNS recovery leaked into rule exports");
            activity=test.startActivitySync(new Intent(test.getTargetContext(),PrivateDnsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            test.waitForIdleSync();Activity shown=activity;
            check((shown.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE)!=0,"DNS settings surface is not private");
            Button apply=(Button)field(shown,"apply"),restore=(Button)field(shown,"restore");
            check(!apply.isEnabled(),"Apply allowed with outstanding backup");
            check(restore.isEnabled()==(Build.VERSION.SDK_INT>=28),"Restore availability mismatch");
            check(apply.getHeight()>=48*shown.getResources().getDisplayMetrics().density,"Small DNS touch target");
            test.runOnMainSync(()->restore.performClick());test.waitForIdleSync();
            check(saved.encode().equals(journal.read()),"Unread restore changed recovery record");
            PrivateDnsConnection connection=(PrivateDnsConnection)field(shown,"connection");
            check(field(connection,"remote")==null && !(Boolean)field(connection,"binding"),"Opening DNS UI auto-bound Shizuku");
        }finally{if(activity!=null){Activity shown=activity;test.runOnMainSync(shown::finish);test.waitForIdleSync();}check(journal.clear(),"UI fixture cleanup failed");}
    }
    @android.annotation.TargetApi(29)
    private static void exerciseProvider(Instrumentation test,UiAutomation automation,PrivateDnsJournal journal)throws Exception{
        AndroidPrivateDnsStore backend=new AndroidPrivateDnsStore(test.getTargetContext().getContentResolver());
        PrivateDnsState before=backend.read(),target=PrivateDnsState.enabled("dns-test.invalid");
        check(!before.equals(target),"Unexpected DNS fixture already active");
        PrivateDnsRecovery.Remote remote=new PrivateDnsRecovery.Remote(){
            public PrivateDnsState read(){return backend.read();}
            public PrivateDnsTransaction.Result change(PrivateDnsState expected,PrivateDnsState next){return PrivateDnsTransaction.change(backend,expected,next);}
        };
        automation.adoptShellPermissionIdentity("android.permission.WRITE_SECURE_SETTINGS");
        try{
            check(PrivateDnsRecovery.apply(journal,remote,before,target.host).status==PrivateDnsTransaction.Status.APPLIED,"Settings provider did not confirm requested pair");
            check(target.equals(backend.read()) && journal.exists(),"Applied settings lack durable backup");
            check(PrivateDnsRecovery.parse(journal.read()).before.equals(before),"Original null/empty values not preserved");
            check(PrivateDnsRecovery.restore(journal,remote,target).status==PrivateDnsTransaction.Status.APPLIED,"Settings provider restore failed");
            check(before.equals(backend.read()) && !journal.exists(),"Original settings not exactly restored");
        }finally{
            try{
                PrivateDnsState actual=backend.read();
                if(!before.equals(actual)){
                    PrivateDnsRecovery recovery=new PrivateDnsRecovery(before,target);
                    check(recovery.owns(actual),"External DNS change detected; refusing to overwrite in cleanup");
                    PrivateDnsTransaction.change(backend,actual,before);
                }
                check(before.equals(backend.read()),"DNS cleanup failed; backup must be retained");
                check(journal.clear(),"Restored DNS but record cleanup failed");
            }finally{automation.dropShellPermissionIdentity();}
        }
    }
    private static Object field(Object object,String name)throws Exception{java.lang.reflect.Field field=object.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(object);}
    private static void check(boolean condition,String reason){if(!condition)throw new AssertionError(reason);}
}
