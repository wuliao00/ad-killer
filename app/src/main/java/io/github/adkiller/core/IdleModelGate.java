package io.github.adkiller.core;

/** Caller-locked lease/idle-expiry policy only; no thread, timer, model or image references. */
public final class IdleModelGate {
    public static final long IDLE_MS=60000;
    private long generation,idleAt=-1;
    private boolean active,closing;
    public long begin(){
        if(active || closing)return 0;
        active=true;idleAt=-1;
        generation=generation==Long.MAX_VALUE?1:generation+1;
        return generation;
    }
    public long finish(long now){
        if(!active || now<0)throw new IllegalStateException("Invalid model lease finish");
        active=false;idleAt=now;return generation;
    }
    public boolean expire(long token,long now){
        if(active || closing || token!=generation || idleAt<0)return false;
        // A bad/regressed clock is not permission to keep a supposedly idle model forever.
        if(now>=idleAt && now-idleAt<IDLE_MS)return false;
        closing=true;return true;
    }
    public void closed(){closing=false;idleAt=-1;}
}
