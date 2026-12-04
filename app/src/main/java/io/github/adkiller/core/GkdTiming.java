package io.github.adkiller.core;

import org.json.*;
import java.util.*;

/** Bounded, intersected timing constraints; deliberately not a complete GKD scheduler.
 * All clocks are elapsed monotonic milliseconds. No delayed action stores an Android node. */
public final class GkdTiming {
    private final JSONArray data;
    public final long matchDelay, actionDelay, cooldown;
    public final long matchDeadline;
    public final int maximum;

    public GkdTiming(JSONArray input) throws JSONException {
        if(input.length()<1 || input.length()>3)throw new IllegalArgumentException("时序层数无效");
        data=new JSONArray(input.toString());
        long delay=0,action=0,cd=0,deadline=10000;int max=1000;
        for(int i=0;i<data.length();i++){
            JSONObject layer=data.getJSONObject(i);
            if(!GkdSpec.keys(layer,"matchDelay","actionDelay","actionCd","actionMaximum","matchTime"))throw new IllegalArgumentException("未知时序条件");
            long layerDelay=number(layer,"matchDelay",0,10000);
            delay=Math.max(delay,layerDelay);
            action=Math.max(action,number(layer,"actionDelay",0,10000));
            cd=Math.max(cd,number(layer,"actionCd",0,86400000));
            // The existing one-attempt foreground-session policy is a stricter independent cap.
            max=(int)Math.min(max,number(layer,"actionMaximum",1000,1000));
            if(layer.has("matchTime"))deadline=Math.min(deadline,layerDelay+number(layer,"matchTime",10000,10000));
        }
        matchDelay=delay;actionDelay=action;cooldown=cd;maximum=max;matchDeadline=deadline;
    }
    private static long number(JSONObject layer,String key,long fallback,long bound)throws JSONException {
        if(!layer.has(key))return fallback;
        Object value=layer.get(key);
        if(!(value instanceof Number))throw new IllegalArgumentException("时序必须为整数");
        long n=((Number)value).longValue();
        if(n<0 || n>bound || ((Number)value).doubleValue()!=n)throw new IllegalArgumentException("时序超出有界预算");
        return n;
    }
    public JSONArray json()throws JSONException{return new JSONArray(data.toString());}

    /** Owned by one serialized engine and one foreground/configuration epoch. */
    public static final class State {
        private long firstPositive=-1,lastAttempt=-1,lastSeen=-1,lastElapsed=-1;
        private int attempts;
        public boolean eligible(GkdTiming timing,long elapsed,long now){
            if(now<0 || elapsed<0 || now<elapsed || now<lastSeen || elapsed<lastElapsed)return false;
            lastSeen=now;lastElapsed=elapsed;
            return elapsed>=timing.matchDelay && elapsed<=timing.matchDeadline && elapsed<10000
                    && attempts<timing.maximum && (lastAttempt<0 || now-lastAttempt>=timing.cooldown);
        }
        public boolean positive(GkdTiming timing,long elapsed,long now){
            if(!eligible(timing,elapsed,now))return false;
            if(firstPositive<0)firstPositive=now;
            return now-firstPositive>=timing.actionDelay;
        }
        public void missing(){firstPositive=-1;}
        public boolean ready(GkdTiming timing,long elapsed,long now){
            return eligible(timing,elapsed,now) && firstPositive>=0 && now-firstPositive>=timing.actionDelay;
        }
        public void attempted(long now){
            // Called before dispatch, including rejected/throwing platform actions.
            attempts++;lastAttempt=now;firstPositive=-1;
        }
    }
}
