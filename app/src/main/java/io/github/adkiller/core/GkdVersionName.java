package io.github.adkiller.core;

import java.util.*;
import org.json.*;

/** v9 exact version-name conditions: rule replaces group, exclude wins, empty include denies all.
 * Regex patterns/app-level version names are NOT supported. Invalid shadowed layers also reject.
 * A display/schema parser is never permission to click; runtime requires known bounded metadata. */
public final class GkdVersionName {
    private final JSONArray data;
    public final String signature;
    private final Set<String> include,exclude;
    public GkdVersionName(JSONArray input)throws JSONException{
        if(input.length()!=2)throw new IllegalArgumentException("版本名称需要组与规则两层");
        data=new JSONArray(input.toString());Set<String> inc=null,exc=null;boolean present=false;
        for(int i=0;i<2;i++){
            if(!(data.get(i) instanceof JSONObject))throw new IllegalArgumentException("版本名称层必须为对象");
            JSONObject layer=data.getJSONObject(i);
            if(!GkdSpec.keys(layer,"versionName","versionNames","excludeVersionNames"))throw new IllegalArgumentException("未知版本名称条件");
            boolean modern=layer.has("versionName"),legacy=layer.has("versionNames") || layer.has("excludeVersionNames");
            if(modern && legacy)throw new IllegalArgumentException("版本名称新旧格式不能混合");
            if(!modern && !legacy)continue;
            present=true;
            if(modern && !(layer.get("versionName") instanceof JSONObject))throw new IllegalArgumentException("版本名称条件必须为对象");
            JSONObject matcher=modern?layer.getJSONObject("versionName"):null;
            if(modern && !GkdSpec.keys(matcher,"include","exclude"))throw new IllegalArgumentException("版本名称模式尚未支持");
            // Each layer replaces the WHOLE preceding matcher, not individual include/exclude fields.
            inc=modern?list(matcher,"include"):list(layer,"versionNames");
            exc=modern?list(matcher,"exclude"):list(layer,"excludeVersionNames");
        }
        if(!present)throw new IllegalArgumentException("版本名称包装缺少条件");
        include=inc;exclude=exc;
        signature=new JSONObject().put("include",canonical(inc)).put("exclude",canonical(exc)).toString();
    }
    private static Object canonical(Set<String> values){
        if(values==null)return JSONObject.NULL;
        JSONArray sorted=new JSONArray();for(String value:new TreeSet<>(values))sorted.put(value);return sorted;
    }
    private static Set<String> list(JSONObject source,String key)throws JSONException{
        if(!source.has(key))return null;
        Object value=source.get(key);JSONArray values;
        if(value instanceof String)values=new JSONArray().put(value);
        else if(value instanceof JSONArray)values=(JSONArray)value;
        else throw new IllegalArgumentException("版本名称必须为文字或文字数组");
        if(values.length()>100)throw new IllegalArgumentException("版本名称列表超预算");
        Set<String> result=new HashSet<>();
        for(int i=0;i<values.length();i++){
            Object item=values.get(i);if(!(item instanceof String) || ((String)item).length()>256)throw new IllegalArgumentException("版本名称文字无效");
            result.add((String)item);
        }
        return Collections.unmodifiableSet(result);
    }
    public boolean matches(String name){
        return name!=null && name.length()<=256 && (exclude==null || !exclude.contains(name)) && (include==null || include.contains(name));
    }
    public String expression(){return data.toString();}
    public JSONArray json()throws JSONException{return new JSONArray(data.toString());}
}
