package io.github.adkiller.learning;

import android.os.Debug;
import io.github.adkiller.core.WorkerRuntimeCounters;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Debug APK only. Bounded self-thread numeric read; no PID/TID/path/task names escape.
 * No permission changes, shell, tracing session, priority/warmup/retry or background sampler.
 * Proc availability/ART counter semantics vary by kernel/ROM. Missing is unknown, not zero wait.
 */
public final class ComponentRuntimeProbe {
    private ComponentRuntimeProbe(){}
    private static long number(String value){
        if(value==null || value.length()<1 || value.length()>19)return -1;
        for(int i=0;i<value.length();i++)if(value.charAt(i)<'0' || value.charAt(i)>'9')return -1;
        try{return Long.parseLong(value);}catch(NumberFormatException invalid){return -1;}
    }
    private static long art(String key){
        try{return number(Debug.getRuntimeStat(key));}catch(RuntimeException unavailable){return -1;}
    }
    public static WorkerRuntimeCounters capture(){
        try{
            long run=-1,wait=-1,slices=-1;
            // Self thread only, capped at 256 bytes; never inspect another app/process or retain raw text.
            try(FileInputStream input=new FileInputStream("/proc/thread-self/schedstat")){
                byte[] bytes=new byte[256];int length=input.read(bytes);
                if(length>0 && length<bytes.length){
                    String[] fields=new String(bytes,0,length,StandardCharsets.US_ASCII).trim().split("\\s+");
                    if(fields.length==3){run=number(fields[0]);wait=number(fields[1]);slices=number(fields[2]);}
                }
            }catch(IOException|SecurityException unavailable){ /* Explicit unknown values. */ }
            return new WorkerRuntimeCounters(run,wait,slices,art("art.gc.gc-count"),art("art.gc.gc-time"),
                    art("art.gc.blocking-gc-count"),art("art.gc.blocking-gc-time"));
        }catch(RuntimeException|OutOfMemoryError unavailable){return WorkerRuntimeCounters.UNKNOWN;}
    }
}
