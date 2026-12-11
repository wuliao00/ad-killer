package io.github.adkiller.core;

import java.util.*;
import com.google.re2j.Pattern;
import org.json.*;

/** v9 exact and explicit v11 bounded RE2/J version-name conditions: rule replaces group, exclude wins, empty include denies all.
 * v9 never accepts patterns; app-level version names remain unsupported. Invalid shadowed layers reject.
 * A display/schema parser is never permission to click; runtime requires known bounded metadata. */
public final class GkdVersionName {
    private final JSONArray data;
    public final String signature;
    private final Set<String> include,exclude;
    public final boolean patternSchema;
    private final Pattern pattern;
    public GkdVersionName(JSONArray input)throws JSONException{this(input,false);}
    public GkdVersionName(JSONArray input,boolean patternSchema)throws JSONException{
        this.patternSchema=patternSchema;
        if(input.length()!=2)throw new IllegalArgumentException("版本名称需要组与规则两层");
        data=new JSONArray(input.toString());Set<String> inc=null,exc=null;boolean present=false,patternPresent=false;String expression=null;Pattern compiled=null;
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
            if(modern && !(patternSchema?GkdSpec.keys(matcher,"include","exclude","pattern"):GkdSpec.keys(matcher,"include","exclude")))throw new IllegalArgumentException("版本名称模式尚未支持");
            // Each layer replaces the WHOLE preceding matcher, not individual include/exclude fields.
            inc=modern?list(matcher,"include"):list(layer,"versionNames");
            exc=modern?list(matcher,"exclude"):list(layer,"excludeVersionNames");
            expression=null;compiled=null;
            if(modern && matcher.has("pattern")){
                patternPresent=true;Object value=matcher.get("pattern");
                if(!(value instanceof String))throw new IllegalArgumentException("版本名称模式必须为文字");
                expression=(String)value;compiled=compile(expression);
            }
        }
        if(!present)throw new IllegalArgumentException("版本名称包装缺少条件");
        if(patternSchema && !patternPresent)throw new IllegalArgumentException("模式包装缺少显式模式条件");
        include=inc;exclude=exc;pattern=compiled;
        JSONObject identity=new JSONObject().put("include",canonical(inc)).put("exclude",canonical(exc));
        if(patternSchema)identity.put("pattern",expression==null?JSONObject.NULL:expression);
        signature=identity.toString();
    }
    /** No brace syntax at all: prevent counted repeats expanding tiny patterns into huge programs.
     * This intentionally also rejects quoted/literal/property braces, avoiding a second regex lexer.
     * All patterns (including shadowed layers) compile once; matching never uses Java backtracking. */
    private static Pattern compile(String expression){
        if(expression.length()>256)throw new IllegalArgumentException("版本名称模式超预算");
        if(expression.indexOf('{')>=0 || expression.indexOf('}')>=0)
            throw new IllegalArgumentException("版本名称模式不支持花括号语法");
        try{return Pattern.compile(expression);}
        catch(RuntimeException invalid){throw new IllegalArgumentException("版本名称模式无效或不受支持");}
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
        return name!=null && name.length()<=256 && (exclude==null || !exclude.contains(name)) && (include==null || include.contains(name))
                && (pattern==null || pattern.matcher(name).matches());
    }
    public String expression(){return data.toString();}
    public JSONArray json()throws JSONException{return new JSONArray(data.toString());}
}
