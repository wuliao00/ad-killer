package io.github.adkiller.core;

import java.util.*;
import org.json.*;

/** v10 modern integer matcher. Rule replaces the whole group matcher; exclusion wins.
 * Local safety subset: nonnegative signed-Int codes only, at most 100 values per list.
 * No coercion, app-level matcher, or mixing with historical intersected code arrays. */
public final class GkdVersionCode {
    private final JSONArray data;
    private final Integer minimum,maximum;
    private final Set<Integer> include,exclude;
    public final String signature;
    public GkdVersionCode(JSONArray input)throws JSONException{
        if(input.length()!=2)throw new IllegalArgumentException("版本代码需要组与规则两层");
        data=new JSONArray(input.toString());boolean present=false;
        Integer min=null,max=null;Set<Integer> inc=null,exc=null;
        for(int i=0;i<2;i++){
            if(!(data.get(i) instanceof JSONObject))throw new IllegalArgumentException("版本代码层必须为对象");
            JSONObject layer=data.getJSONObject(i);
            if(!GkdSpec.keys(layer,"versionCode"))throw new IllegalArgumentException("未知版本代码层条件");
            if(!layer.has("versionCode"))continue;
            if(!(layer.get("versionCode") instanceof JSONObject))throw new IllegalArgumentException("版本代码条件必须为对象");
            present=true;JSONObject matcher=layer.getJSONObject("versionCode");
            if(!GkdSpec.keys(matcher,"minimum","maximum","include","exclude"))throw new IllegalArgumentException("未知版本代码条件");
            // Validate even shadowed matchers, then replace ALL effective fields.
            min=matcher.has("minimum")?integer(matcher.get("minimum")):null;
            max=matcher.has("maximum")?integer(matcher.get("maximum")):null;
            inc=list(matcher,"include");exc=list(matcher,"exclude");
        }
        if(!present)throw new IllegalArgumentException("版本代码包装缺少条件");
        minimum=min;maximum=max;include=inc;exclude=exc;
        signature=new JSONObject().put("minimum",min==null?JSONObject.NULL:min).put("maximum",max==null?JSONObject.NULL:max)
                .put("include",canonical(inc)).put("exclude",canonical(exc)).toString();
    }
    private static int integer(Object value){
        int code=GkdOrder.integer(value);
        if(code<0)throw new IllegalArgumentException("版本代码不能为负数");return code;
    }
    private static Set<Integer> list(JSONObject source,String key)throws JSONException{
        if(!source.has(key))return null;
        Object value=source.get(key);
        JSONArray values=value instanceof JSONArray?(JSONArray)value:new JSONArray().put(value);
        if(values.length()>100)throw new IllegalArgumentException("版本代码列表超预算");
        Set<Integer> result=new HashSet<>();for(int i=0;i<values.length();i++)result.add(integer(values.get(i)));
        return Collections.unmodifiableSet(result);
    }
    private static Object canonical(Set<Integer> values){
        if(values==null)return JSONObject.NULL;
        JSONArray sorted=new JSONArray();for(int value:new TreeSet<>(values))sorted.put(value);return sorted;
    }
    public boolean matches(long code){
        return code>=0 && code<=Integer.MAX_VALUE && (exclude==null || !exclude.contains((int)code))
                && (include==null || include.contains((int)code)) && (minimum==null || code>=minimum) && (maximum==null || code<=maximum);
    }
    public String expression(){return data.toString();}
    public JSONArray json()throws JSONException{return new JSONArray(data.toString());}
}
