package io.github.adkiller.core;

import org.json.*;
import java.util.*;

/** Immutable imported conditions. Layer constraints are intersected, never widened by dropping one. */
public final class GkdSpec {
    private final JSONObject data;
    private final NodeSelector selector;
    private final JSONArray contexts;
    public final long windowMs;
    public final boolean reference;
    private final String expression;
    public GkdSpec(JSONObject input) throws JSONException {
        if(!keys(input,"selector","contexts","windowMs","engine"))throw new IllegalArgumentException("未知规则条件");
        data=new JSONObject(input.toString());
        Object expr=data.get("selector");if(!(expr instanceof String))throw new IllegalArgumentException("选择器类型错误");
        expression=(String)expr;
        reference=data.has("engine");
        if(reference && !"gkd-reference-v1".equals(data.get("engine")))throw new IllegalArgumentException("未知选择器引擎");
        if(expression.isEmpty() || expression.length()>4096)throw new IllegalArgumentException("选择器长度超限");
        // The explicit reference schema is compiled/type-checked by the bounded runtime, never
        // interpreted by this legacy single-node evaluator. Import validation is injected by UI.
        selector=reference?null:new NodeSelector(expression); contexts=data.getJSONArray("contexts");
        if(contexts.length()>3)throw new IllegalArgumentException("上下文过多");
        Object time=data.get("windowMs");if(!(time instanceof Number))throw new IllegalArgumentException("时间类型错误");
        windowMs=((Number)time).longValue();if(windowMs<1||windowMs>10000||((Number)time).doubleValue()!=windowMs)throw new IllegalArgumentException("开屏时间无效");
        for(int i=0;i<contexts.length();i++) {
            JSONObject layer=contexts.getJSONObject(i);
            if(!keys(layer,"activityIds","excludeActivityIds","versionCodes","excludeVersionCodes"))throw new IllegalArgumentException("未知上下文");
            Iterator<String> it=layer.keys();while(it.hasNext()){
                String key=it.next();JSONArray list=layer.getJSONArray(key);if(list.length()>100)throw new IllegalArgumentException("上下文列表过大");
                for(int j=0;j<list.length();j++){
                    Object v=list.get(j);
                    if(key.endsWith("VersionCodes")||key.equals("versionCodes")){
                        if(!(v instanceof Number)||((Number)v).longValue()<0||((Number)v).doubleValue()!=((Number)v).longValue())throw new IllegalArgumentException("版本代码无效");
                    }else if(!(v instanceof String)||((String)v).length()>250||!((String)v).matches("\\.?[A-Za-z_$][A-Za-z0-9_.$]*"))throw new IllegalArgumentException("活动名无效");
                }
            }
        }
    }
    public JSONObject json() throws JSONException {return new JSONObject(data.toString());}
    public String expression(){return expression;}
    public boolean matches(NodeSelector.Node node,String pkg,String activity,long version,long elapsed){
        return !reference && contextMatches(pkg,activity,version,elapsed) && selector.matches(node);
    }
    public boolean contextMatches(String pkg,String activity,long version,long elapsed){
        if(elapsed<0||elapsed>windowMs)return false;
        for(int i=0;i<contexts.length();i++){
            JSONObject c=contexts.optJSONObject(i);
            for(String key:new String[]{"activityIds","excludeActivityIds","versionCodes","excludeVersionCodes"}){
                JSONArray a=c.optJSONArray(key);if(a==null||a.length()==0)continue;
                boolean found=false,versions=key.equals("versionCodes")||key.equals("excludeVersionCodes");
                // Unknown activity/version cannot satisfy either inclusion or exclusion safely.
                if(versions?version<0:activity==null)return false;
                for(int j=0;j<a.length();j++){
                    if(versions){if(version==a.optLong(j,-2))found=true;}
                    else {String name=a.optString(j,"");if((name.startsWith(".")?pkg+name:name).equals(activity))found=true;}
                }
                if(key.startsWith("exclude")?found:!found)return false;
            }
        }
        return true;
    }
    static boolean keys(JSONObject object,String...allowed){
        Set<String> names=new HashSet<>(Arrays.asList(allowed));Iterator<String> it=object.keys();while(it.hasNext())if(!names.contains(it.next()))return false;return true;
    }
}
