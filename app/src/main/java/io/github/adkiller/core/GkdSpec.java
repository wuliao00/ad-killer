package io.github.adkiller.core;

import org.json.*;
import java.util.*;

/** Immutable imported conditions. Contexts intersect; execution parameters use an explicit schema version. */
public final class GkdSpec {
    private final JSONObject data,wire;
    public final GkdActivityScope activityScope;
    public final GkdPrerequisites prerequisites;
    public final GkdOrder order;
    public final GkdQueryScope queryScope;
    public final GkdVersionName versionName;
    public final GkdVersionCode versionCode;
    private final NodeSelector selector;
    private final JSONArray contexts;
    public final long windowMs;
    public final boolean reference,compound;
    public final GkdTiming timing;
    public final GkdSharing sharing;
    /** Imported action; "click" is the only action that runs without the explicit full-semantics opt-in. */
    public final String action;
    /** Upstream GKD actions except swipe (coordinate swipe is not implemented). */
    public static final Set<String> ACTIONS=Collections.unmodifiableSet(new LinkedHashSet<>(Arrays.asList(
            "click","clickNode","clickCenter","longClick","longClickNode","longClickCenter","back","none")));
    public final List<String> positiveMatches,anyMatches,excludeMatches,excludeAllMatches;
    private final String expression;
    public GkdSpec(JSONObject input) throws JSONException {
        wire=new JSONObject(input.toString());
        JSONObject payload=wire;
        if("gkd-reference-v13".equals(payload.opt("engine"))){
            if(!keys(payload,"engine","base","prerequisites"))throw new IllegalArgumentException("未知前置依赖包装条件");
            prerequisites=new GkdPrerequisites(payload.getJSONObject("prerequisites"));
            payload=payload.getJSONObject("base");
            if(!knownBase(payload,true) && !Arrays.asList("gkd-reference-v7","gkd-reference-v9","gkd-reference-v10","gkd-reference-v11","gkd-reference-v12").contains(payload.opt("engine")))
                throw new IllegalArgumentException("前置依赖包装必须为已知引用引擎且不可嵌套");
        }else prerequisites=null;
        if("gkd-reference-v12".equals(payload.opt("engine"))){
            if(!keys(payload,"engine","base","activity"))throw new IllegalArgumentException("未知 Activity 包装条件");
            activityScope=new GkdActivityScope(payload.getJSONArray("activity"));
            payload=payload.getJSONObject("base");
            if(!knownBase(payload,true) && !Arrays.asList("gkd-reference-v7","gkd-reference-v9","gkd-reference-v10","gkd-reference-v11").contains(payload.opt("engine")))
                throw new IllegalArgumentException("Activity 包装必须为已知引用引擎且不可嵌套");
        }else activityScope=null;
        if("gkd-reference-v10".equals(payload.opt("engine"))){
            if(!keys(payload,"engine","base","versionCode"))throw new IllegalArgumentException("未知版本代码包装条件");
            versionCode=new GkdVersionCode(payload.getJSONArray("versionCode"));
            payload=payload.getJSONObject("base");
            if(!knownBase(payload,true) && !"gkd-reference-v7".equals(payload.opt("engine")) && !"gkd-reference-v9".equals(payload.opt("engine")) && !"gkd-reference-v11".equals(payload.opt("engine")))
                throw new IllegalArgumentException("版本代码包装必须为已知引用引擎且不可嵌套");
        }else versionCode=null;
        boolean patternName="gkd-reference-v11".equals(payload.opt("engine"));
        if("gkd-reference-v9".equals(payload.opt("engine")) || patternName){
            if(!keys(payload,"engine","base","versionName"))throw new IllegalArgumentException("未知版本名称包装条件");
            versionName=new GkdVersionName(payload.getJSONArray("versionName"),patternName);
            payload=payload.getJSONObject("base");
            if(!knownBase(payload,true) && !"gkd-reference-v7".equals(payload.opt("engine")))
                throw new IllegalArgumentException("版本名称包装必须为已知引用引擎且不可嵌套");
        }else versionName=null;
        if("gkd-reference-v7".equals(payload.opt("engine"))){
            if(!keys(payload,"engine","base","queryScope"))throw new IllegalArgumentException("未知查询起点包装条件");
            queryScope=new GkdQueryScope(payload.getJSONArray("queryScope"));
            payload=payload.getJSONObject("base");
            if(!knownBase(payload,true))throw new IllegalArgumentException("查询起点包装必须为已知引用引擎且不可嵌套");
        }else queryScope=null;
        if("gkd-reference-v6".equals(payload.opt("engine"))){
            if(!keys(payload,"engine","base","order"))throw new IllegalArgumentException("未知排序包装条件");
            data=payload.getJSONObject("base");order=new GkdOrder(payload.getJSONArray("order"));
            if(!knownBase(data,false))throw new IllegalArgumentException("排序包装必须为已知引用引擎且不可嵌套");
        }else{data=payload;order=null;}
        String engine=data.has("engine")?data.getString("engine"):"";
        reference=data.has("engine");
        boolean sourceOrderedSharing="gkd-reference-v8".equals(engine);
        boolean shared="gkd-reference-v5".equals(engine) || sourceOrderedSharing;
        sharing=shared?new GkdSharing(data.getJSONObject("sharing"),sourceOrderedSharing):null;
        action=data.has("action")?checkedAction(data.get("action")):"click";
        boolean inherited=shared || "gkd-reference-v4".equals(engine);
        boolean timed=inherited || "gkd-reference-v3".equals(engine);
        compound=timed || "gkd-reference-v2".equals(engine);
        timing=shared?sharing.timing:timed?new GkdTiming(data.getJSONArray("timing"),inherited):null;
        if(reference && !compound && !"gkd-reference-v1".equals(engine))throw new IllegalArgumentException("未知选择器引擎");
        if(compound){
            if(!keys(data,"engine","contexts","windowMs","matches","anyMatches","excludeMatches","excludeAllMatches","action",shared?"sharing":timed?"timing":"engine"))throw new IllegalArgumentException("未知复合规则条件");
            positiveMatches=readSelectors(data,"matches");anyMatches=readSelectors(data,"anyMatches");
            excludeMatches=readSelectors(data,"excludeMatches");excludeAllMatches=readSelectors(data,"excludeAllMatches");
            int count=0,chars=0;
            for(List<String> list:Arrays.asList(positiveMatches,anyMatches,excludeMatches,excludeAllMatches)){
                count+=list.size();for(String value:list)chars+=value.length();
            }
            if(positiveMatches.isEmpty() && anyMatches.isEmpty() || count>16 || chars>16384)throw new IllegalArgumentException("复合选择器预算或正向条件无效");
            expression="matches: "+positiveMatches+"\nanyMatches: "+anyMatches+"\nexcludeMatches: "+excludeMatches+"\nexcludeAllMatches: "+excludeAllMatches+(timed?"\ntiming ("+(inherited?"rule > group; reset="+timing.reset:"intersected")+"): "+timing.json()+(shared?"\nshared key="+sharing.key+" count="+sharing.members.get(sharing.key).countKey+" cd="+sharing.members.get(sharing.key).cdKey:""):"");
        }else{
            if(!keys(data,"selector","contexts","windowMs","engine"))throw new IllegalArgumentException("未知规则条件");
            if(!"click".equals(action))throw new IllegalArgumentException("非引用规则不支持该动作");
            Object expr=data.get("selector");if(!(expr instanceof String))throw new IllegalArgumentException("选择器类型错误");
            expression=(String)expr;
            if(expression.isEmpty() || expression.length()>4096)throw new IllegalArgumentException("选择器长度超限");
            positiveMatches=Collections.singletonList(expression);anyMatches=excludeMatches=excludeAllMatches=Collections.emptyList();
        }
        // An explicit reference schema is never evaluated by the legacy single-node matcher.
        selector=reference?null:new NodeSelector(expression);contexts=data.getJSONArray("contexts");
        if(contexts.length()>3)throw new IllegalArgumentException("上下文过多");
        Object time=data.get("windowMs");if(!(time instanceof Number))throw new IllegalArgumentException("时间类型错误");
        windowMs=((Number)time).longValue();if(windowMs<1||windowMs>10000||((Number)time).doubleValue()!=windowMs)throw new IllegalArgumentException("开屏时间无效");
        for(int i=0;i<contexts.length();i++) {
            JSONObject layer=contexts.getJSONObject(i);
            if(activityScope!=null && (layer.has("activityIds") || layer.has("excludeActivityIds")))
                throw new IllegalArgumentException("前缀 Activity 包装不能混合历史精确条件");
            if(versionCode!=null && (layer.has("versionCodes") || layer.has("excludeVersionCodes")))
                throw new IllegalArgumentException("现代版本代码不能混合历史版本代码条件");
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
    private static String checkedAction(Object raw){
        if(!(raw instanceof String) || !ACTIONS.contains(raw))throw new IllegalArgumentException("未知动作");
        return (String)raw;
    }
    private static boolean knownBase(JSONObject data,boolean allowOrder){
        Object base=data.opt("engine");
        return base instanceof String && (Arrays.asList("gkd-reference-v1","gkd-reference-v2","gkd-reference-v3","gkd-reference-v4","gkd-reference-v5","gkd-reference-v8").contains(base)
                || allowOrder && "gkd-reference-v6".equals(base));
    }
    private static List<String> readSelectors(JSONObject data,String key)throws JSONException {
        JSONArray values=data.getJSONArray(key);if(values.length()>16)throw new IllegalArgumentException("选择器数量超限");
        List<String> result=new ArrayList<>();
        for(int i=0;i<values.length();i++){
            Object value=values.get(i);
            if(!(value instanceof String) || ((String)value).isEmpty() || ((String)value).length()>4096)throw new IllegalArgumentException("选择器类型或长度无效");
            result.add((String)value);
        }
        return Collections.unmodifiableList(result);
    }
    public JSONObject json() throws JSONException {return new JSONObject(wire.toString());}
    public String expression(){return expression;}
    public String description(){return expression+(prerequisites==null?"":"\npreKeys (same group; last accepted trigger): "+prerequisites.expression())+(activityScope==null?"":"\nactivity (group, rule; independent prefix override): "+activityScope.expression())+(versionName==null?"":"\nversionName (group, rule; "+(versionName.patternSchema?"RE2/J full match":"exact")+"): "+versionName.expression())+(versionCode==null?"":"\nversionCode (group, rule; integer): "+versionCode.expression());}
    public boolean matches(NodeSelector.Node node,String pkg,String activity,long version,long elapsed){
        return !reference && contextMatches(pkg,activity,version,elapsed) && selector.matches(node);
    }
    public boolean contextMatches(String pkg,String activity,long version,long elapsed){
        return contextMatches(pkg,activity,version,null,elapsed);
    }
    public boolean contextMatches(String pkg,String activity,long version,String installedName,long elapsed){
        if(elapsed<0||elapsed>windowMs || activityScope!=null && !activityScope.matches(pkg,activity) || versionName!=null && !versionName.matches(installedName) || versionCode!=null && !versionCode.matches(version))return false;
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
