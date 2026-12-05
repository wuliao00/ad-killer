package io.github.adkiller.core;

import org.json.*;
import java.util.*;

/** Versioned bounded timing parameters; deliberately not a complete GKD scheduler.
 * All clocks are elapsed monotonic milliseconds. No delayed action stores an Android node. */
public final class GkdTiming {
    private final JSONArray data;
    public final long matchDelay, actionDelay, cooldown;
    public final long matchDeadline;
    public final int maximum;
    public enum Reset { APP, ACTIVITY }
    public final Reset reset;
    public final boolean inherited;

    /** Stored v3 keeps its original three-layer intersection and foreground clock. */
    public GkdTiming(JSONArray input) throws JSONException {this(input,false);}
    /** v4 resolves valid rule values over group values, with an explicit empty app layer. */
    public GkdTiming(JSONArray input,boolean inherited) throws JSONException {
        if(input.length()<1 || input.length()>3)throw new IllegalArgumentException("时序层数无效");
        data=new JSONArray(input.toString());this.inherited=inherited;
        if(inherited){
            if(data.length()!=3 || data.getJSONObject(0).length()!=0)throw new IllegalArgumentException("v4 时序仅支持组与规则；应用层必须为空");
            for(int i=1;i<3;i++){
                JSONObject layer=data.getJSONObject(i);
                if(!GkdSpec.keys(layer,"matchDelay","actionDelay","actionCd","actionMaximum","matchTime","resetMatch"))throw new IllegalArgumentException("未知继承时序条件");
                // Validate shadowed values too: unsupported/invalid input never disappears through override.
                number(layer,"matchDelay",0,10000);number(layer,"actionDelay",0,10000);
                number(layer,"actionCd",1000,86400000);number(layer,"actionMaximum",1000,1000);number(layer,"matchTime",10000,10000);
                if(layer.has("resetMatch")){
                    Object value=layer.get("resetMatch");
                    if(!"app".equals(value) && !"activity".equals(value))throw new IllegalArgumentException("尚不支持此重置模式");
                }
            }
            JSONObject group=data.getJSONObject(1),rule=data.getJSONObject(2);
            matchDelay=resolved(rule,group,"matchDelay",0,10000);
            actionDelay=resolved(rule,group,"actionDelay",0,10000);
            cooldown=resolved(rule,group,"actionCd",1000,86400000);
            maximum=(int)resolved(rule,group,"actionMaximum",1000,1000);
            matchDeadline=Math.min(10000,matchDelay+resolved(rule,group,"matchTime",10000,10000));
            Object mode=rule.has("resetMatch")?rule.get("resetMatch"):group.opt("resetMatch");
            reset="app".equals(mode)?Reset.APP:Reset.ACTIVITY;
            return;
        }
        reset=Reset.APP;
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
    private static long resolved(JSONObject rule,JSONObject group,String key,long fallback,long bound)throws JSONException {
        return number(rule.has(key)?rule:group,key,fallback,bound);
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

    /** Independent cells: sharing a count must never implicitly share its cooldown (or vice versa). */
    public static final class Count {
        private int attempts;
        void clear(){attempts=0;}
    }
    public static final class Cooldown {
        private long lastAttempt=-1;
        void clear(){lastAttempt=-1;}
    }
    /** Owned by one serialized engine and one foreground/configuration epoch. */
    public static final class State {
        private long firstPositive=-1,lastSeen=-1,lastElapsed=-1;
        private final Count count;
        private final Cooldown cooldown;
        private final boolean shared;
        private long clockOrigin=-1;
        public State(){count=new Count();cooldown=new Cooldown();shared=false;}
        State(Count count,Cooldown cooldown){this.count=count;this.cooldown=cooldown;shared=true;}
        public boolean eligible(GkdTiming timing,long elapsed,long now){
            if(now<0 || elapsed<0 || now<elapsed || now<lastSeen)return false;
            if(timing.inherited){
                long origin=now-elapsed;
                if(origin<clockOrigin)return false; // A stale context cannot roll the timer back.
                if(origin!=clockOrigin){
                    clockOrigin=origin;firstPositive=-1;lastElapsed=-1;
                    if(!shared){count.clear();cooldown.clear();}
                }
            }
            if(elapsed<lastElapsed)return false;
            lastSeen=now;lastElapsed=elapsed;
            return elapsed>=timing.matchDelay && elapsed<=timing.matchDeadline && elapsed<10000
                    && count.attempts<timing.maximum && (cooldown.lastAttempt<0 || now-cooldown.lastAttempt>=timing.cooldown);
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
            count.attempts++;cooldown.lastAttempt=now;firstPositive=-1;
        }
    }
}
