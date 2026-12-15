package io.github.adkiller.learning;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import io.github.adkiller.core.*;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/** Single explicit 60-second reference, memory only. No bitmap, serialization, automatic capture or action. */
public final class LearningReference {
    private static final VisualReference SLOT=new VisualReference();
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final Runnable EXPIRE=LearningReference::clear;
    private static Context owner;
    private static SharedPreferences preferences;
    private static String watchedPolicy;
    private static final SharedPreferences.OnSharedPreferenceChangeListener CHANGED=(prefs,key)->{
        synchronized(LearningReference.class){
            if(owner!=null && (key==null || "config".equals(key) || "consent_v3".equals(key))
                    && !java.util.Objects.equals(watchedPolicy,policy(owner)))clear();
        }
    };
    private LearningReference(){}
    public static synchronized long generation(){return SLOT.generation();}
    /** Fingerprint is private metadata only and never returned to the UI or written anywhere. */
    private static String policy(Context context){
        Store store=new Store(context);Config config=store.load();
        if(config.master || config.privileged || !store.consented()
                || context.getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()
                || !context.getSystemService(android.os.PowerManager.class).isInteractive())return null;
        try{
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(config.toJson().toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder result=new StringBuilder();for(byte b:digest)result.append(String.format(Locale.ROOT,"%02x",b&255));return result.toString();
        }catch(Exception invalid){return null;}
    }
    private static String scope(Context context,LearningFrame frame){
        Store store=new Store(context);Config config=store.load();
        if(frame==null || config.localRevision!=frame.revision
                || !Policy.allowedPackage(frame.packageName,context.getPackageName(),config.enabledApps,config.whitelist))return null;
        return policy(context);
    }
    public static synchronized boolean publish(Context context,RoiTemplate template,LearningFrame frame,LearningFrame.Target target,
                                                long capturedAt,long expectedGeneration){
        String fingerprint=scope(context,frame);long now=SystemClock.elapsedRealtime();
        if(fingerprint==null || !SLOT.publish(template,frame,target,fingerprint,capturedAt,now,expectedGeneration))return false;
        stopWatching();owner=context.getApplicationContext();watchedPolicy=fingerprint;
        preferences=owner.getSharedPreferences("local",Context.MODE_PRIVATE);preferences.registerOnSharedPreferenceChangeListener(CHANGED);
        MAIN.removeCallbacks(EXPIRE);MAIN.postDelayed(EXPIRE,Math.max(1,LearningFrame.KEEP_MS-(now-capturedAt)));
        // Close the register/read race if configuration changed while the observer was installed.
        if(!fingerprint.equals(policy(owner))){clear();return false;}
        return true;
    }
    public static synchronized VisualReference.Snapshot get(Context context,LearningFrame frame){
        String fingerprint=scope(context,frame);
        if(fingerprint==null){if(owner!=null && !java.util.Objects.equals(watchedPolicy,policy(owner)))clear();return null;}
        VisualReference.Snapshot result=SLOT.get(frame,fingerprint,SystemClock.elapsedRealtime());
        if(!SLOT.present(fingerprint,SystemClock.elapsedRealtime())){stopWatching();return null;}return result;
    }
    public static synchronized boolean present(Context context){
        boolean result=SLOT.present(policy(context),SystemClock.elapsedRealtime());if(!result)stopWatching();return result;
    }
    public static synchronized void clear(){SLOT.clear();MAIN.removeCallbacks(EXPIRE);stopWatching();}
    private static void stopWatching(){
        MAIN.removeCallbacks(EXPIRE);
        if(preferences!=null)preferences.unregisterOnSharedPreferenceChangeListener(CHANGED);
        preferences=null;owner=null;watchedPolicy=null;
    }
}
