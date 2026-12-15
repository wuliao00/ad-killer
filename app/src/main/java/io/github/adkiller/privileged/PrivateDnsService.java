package io.github.adkiller.privileged;

import android.content.Context;
import android.os.Binder;
import android.os.Build;
import android.os.Process;
import io.github.adkiller.core.PrivateDnsState;
import io.github.adkiller.core.PrivateDnsTransaction;

/** Short-lived Shizuku UserService. No UIAutomation, background loop, reconnect, or DNS probing. */
public final class PrivateDnsService extends IPrivateDns.Stub {
    private final int owner;
    private final AndroidPrivateDnsStore store;
    public PrivateDnsService(Context context){owner=context.getApplicationInfo().uid;store=new AndroidPrivateDnsStore(context.getContentResolver());}
    private void requireOwner(){
        if(Binder.getCallingUid()!=owner || owner/100000!=0 || (Process.myUid()!=0 && Process.myUid()!=2000) || Build.VERSION.SDK_INT<28)
            throw new SecurityException("Private DNS requires the owning primary-user app and shell/root on API28+");
    }
    private void requirePrimaryUser(){
        try{
            if(!Integer.valueOf(0).equals(android.app.ActivityManager.class.getMethod("getCurrentUser").invoke(null)))
                throw new SecurityException("Primary Android user must be active");
        }catch(ReflectiveOperationException unavailable){throw new SecurityException("Cannot verify current user");}
    }
    @Override public synchronized String read(){
        requireOwner();long identity=Binder.clearCallingIdentity();
        try{requirePrimaryUser();return store.read().json().toString();}catch(org.json.JSONException invalid){throw new IllegalStateException("Invalid DNS state");}
        finally{Binder.restoreCallingIdentity(identity);}
    }
    @Override public synchronized String change(String expected,String target){
        requireOwner();long identity=Binder.clearCallingIdentity();
        try{
            requirePrimaryUser();
            PrivateDnsState from=PrivateDnsState.parse(expected),to=PrivateDnsState.parse(target);
            return PrivateDnsTransaction.change(store,from,to).encode();
        }catch(org.json.JSONException invalid){throw new IllegalArgumentException("Invalid DNS snapshot");}
        finally{Binder.restoreCallingIdentity(identity);}
    }
    @Override public void destroy(){
        int caller=Binder.getCallingUid();
        if(caller!=owner && caller!=0 && caller!=2000)throw new SecurityException("Not a DNS service owner");
        Process.killProcess(Process.myPid());
    }
}
