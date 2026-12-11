package io.github.adkiller.core;

import java.util.*;

/** Separately authorized, bounded subscription chain. Never grants node/action permission.
 * One root then at most two DISTINCT same-graph dependent actions; confirmation before continuation.
 * Cannot reopen or transfer a trigger to another window, Activity, revision or installed version. */
public final class AdvancedSession {
    public static final int MAX_ATTEMPTS=3;
    public static final long WINDOW_MS=10000,INTERVAL_MS=1500;
    private final String pkg,activity;
    private final int window;
    private final long revision,started;
    private final AppVersion version;
    private final Set<Integer> attempted=new HashSet<>();
    private boolean active,waiting;
    private long lastSeen,lastAttempt=-INTERVAL_MS;
    private Rule last,pending;
    public AdvancedSession(String pkg,String activity,int window,long revision,AppVersion version,long now){
        this.pkg=pkg;this.activity=activity;this.window=window;this.revision=revision;this.version=version;started=lastSeen=now;
        active=Rule.validPackage(pkg) && activity!=null && activity.length()<=250 && activity.startsWith(pkg+".")
                && activity.matches("[A-Za-z_$][A-Za-z0-9_$]*(?:\\.[A-Za-z_$][A-Za-z0-9_$]*)+")
                && window>=0 && version!=null && version.code>=0 && version.name!=null && !version.name.isEmpty() && now>=0;
    }
    public void stop(){active=false;waiting=false;last=pending=null;}
    private boolean time(long now){
        if(now<lastSeen || now<started || now-started>=WINDOW_MS)stop();
        lastSeen=now;return active;
    }
    public boolean context(String pkg,String activity,int window,long revision,AppVersion version,long now){
        if(!time(now))return false;
        if(!this.pkg.equals(pkg) || !this.activity.equals(activity) || this.window!=window || this.revision!=revision || !this.version.same(version))stop();
        return active;
    }
    public boolean canScan(long now){return time(now) && !waiting && attempted.size()<MAX_ATTEMPTS;}
    public boolean canAttempt(Rule rule,long now){
        if(!canScan(now) || now-lastAttempt<INTERVAL_MS || rule==null || !rule.enabled || !pkg.equals(rule.packageName)
                || rule.gkd==null || rule.gkd.prerequisites==null)return false;
        GkdPrerequisites p=rule.gkd.prerequisites;
        if(attempted.contains(p.key))return false;
        if(last==null)return attempted.isEmpty() && p.members.get(p.key).isEmpty();
        GkdPrerequisites previous=last.gkd.prerequisites;
        return previous.scope.equals(p.scope) && previous.signature.equals(p.signature) && p.members.get(p.key).contains(previous.key);
    }
    public boolean attempted(Rule rule,long now){
        if(!canAttempt(rule,now))return false;
        attempted.add(rule.gkd.prerequisites.key);lastAttempt=now;pending=rule;waiting=true;return true;
    }
    public void completed(boolean confirmed,long now){
        if(!time(now) || !waiting || !confirmed){stop();return;}
        last=pending;pending=null;waiting=false;
        if(attempted.size()>=MAX_ATTEMPTS)stop();
    }
    /** One follow-up after confirmation, never polling while a target is still present. */
    public long continuationDelay(long now){return canScan(now) && last!=null?Math.max(1,lastAttempt+INTERVAL_MS-now):-1;}
    public boolean hasAttempted(){return !attempted.isEmpty();}
}
