package io.github.adkiller.privileged;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.*;
import io.github.adkiller.core.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import rikka.shizuku.Shizuku;

/** Activity-owned connection. Reads/writes only on an explicit worker request, never on reconnect. */
public final class PrivateDnsConnection implements PrivateDnsRecovery.Remote,AutoCloseable {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Shizuku.UserServiceArgs args;
    private final BooleanSupplier foreground;
    private final CountDownLatch connected=new CountDownLatch(1);
    private volatile IPrivateDns remote;
    private volatile boolean closed,binding;
    private final ServiceConnection connection=new ServiceConnection(){
        @Override public void onServiceConnected(ComponentName name,IBinder binder){
            if(!closed)remote=IPrivateDns.Stub.asInterface(binder);connected.countDown();
        }
        @Override public void onServiceDisconnected(ComponentName name){remote=null;connected.countDown();}
    };
    public PrivateDnsConnection(Context context,BooleanSupplier foreground){
        this.foreground=foreground;
        args=new Shizuku.UserServiceArgs(new ComponentName(context,PrivateDnsService.class))
                .daemon(false).processNameSuffix("private-dns").version(1);
    }
    public static boolean authorized(){
        try{
            IBinder binder=Shizuku.getBinder();
            return binder!=null && !Shizuku.isPreV11() && moe.shizuku.server.IShizukuService.Stub.asInterface(binder).checkSelfPermission();
        }catch(RemoteException|RuntimeException unavailable){return false;}
    }
    private void requireAuthorized(){
        if(closed || !foreground.getAsBoolean() || !authorized() || android.os.Process.myUid()/100000!=0 || Build.VERSION.SDK_INT<28)
            throw new SecurityException("Private DNS operation not authorized in the foreground");
    }
    private IPrivateDns service()throws Exception{
        if(Looper.myLooper()==Looper.getMainLooper())throw new IllegalStateException("DNS Binder call on UI thread");
        requireAuthorized();
        if(remote==null){
            main.post(()->{
                if(closed || binding || !foreground.getAsBoolean()){connected.countDown();return;}
                binding=true;
                try{Shizuku.bindUserService(args,connection);}catch(RuntimeException unavailable){connected.countDown();}
            });
            if(!connected.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Private DNS connection timed out");
        }
        requireAuthorized();IPrivateDns current=remote;
        if(current==null)throw new IllegalStateException("Private DNS service unavailable; no automatic reconnect");
        return current;
    }
    @Override public PrivateDnsState read()throws Exception{return PrivateDnsState.parse(service().read());}
    @Override public PrivateDnsTransaction.Result change(PrivateDnsState expected,PrivateDnsState target)throws Exception{
        IPrivateDns current=service();requireAuthorized();
        return PrivateDnsTransaction.Result.parse(current.change(expected.json().toString(),target.json().toString()));
    }
    @Override public void close(){
        closed=true;remote=null;connected.countDown();
        main.post(()->{if(binding)try{Shizuku.unbindUserService(args,connection,true);}catch(RuntimeException unavailable){/* No retry or settings write on disconnect. */}});
    }
}
