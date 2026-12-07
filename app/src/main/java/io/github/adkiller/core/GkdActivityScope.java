package io.github.adkiller.core;

import java.util.*;
import org.json.*;
import java.util.regex.Pattern;

/** Explicit v12 app-rule Activity prefix conditions. Old exact/intersection contexts are unchanged.
 * Include and exclude override INDEPENDENTLY; [] clears a group field. Unknown Activity refuses.
 * Bounded event metadata, not a current-task lookup or action authority. */
public final class GkdActivityScope {
    private static final Pattern PREFIX=Pattern.compile("\\.?[A-Za-z_$][A-Za-z0-9_$]*(?:\\.[A-Za-z_$][A-Za-z0-9_$]*)*\\.?");
    private static final Pattern ACTIVITY=Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*(?:\\.[A-Za-z_$][A-Za-z0-9_$]*)+");
    private final JSONArray data;
    private final Set<String> include,exclude;
    public final String signature;
    public GkdActivityScope(JSONArray input)throws JSONException {
        if(input.length()!=2)throw new IllegalArgumentException("Activity 条件需要组与规则两层");
        data=new JSONArray(input.toString());Set<String> inc=Collections.emptySet(),exc=Collections.emptySet();boolean present=false;
        for(int i=0;i<2;i++){
            JSONObject layer=data.getJSONObject(i);
            if(!GkdSpec.keys(layer,"activityIds","excludeActivityIds"))throw new IllegalArgumentException("未知 Activity 条件");
            if(layer.has("activityIds")){inc=list(layer.get("activityIds"));present=true;}
            if(layer.has("excludeActivityIds")){exc=list(layer.get("excludeActivityIds"));present=true;}
        }
        if(!present)throw new IllegalArgumentException("Activity 包装缺少条件");
        include=inc;exclude=exc;
        signature="prefix-v1:"+new JSONObject().put("include",new JSONArray(new TreeSet<>(inc))).put("exclude",new JSONArray(new TreeSet<>(exc))).toString();
    }
    private static Set<String> list(Object value)throws JSONException {
        JSONArray values;
        if(value instanceof String)values=new JSONArray().put(value);
        else if(value instanceof JSONArray)values=(JSONArray)value;
        else throw new IllegalArgumentException("Activity 条件必须为文字或数组");
        if(values.length()>100)throw new IllegalArgumentException("Activity 列表超预算");
        Set<String> result=new HashSet<>();
        for(int i=0;i<values.length();i++){
            Object item=values.get(i);
            if(!(item instanceof String) || ((String)item).length()>250
                    || !PREFIX.matcher((String)item).matches())
                throw new IllegalArgumentException("Activity 前缀无效");
            result.add((String)item);
        }
        return Collections.unmodifiableSet(result);
    }
    /** Stricter than upstream's unknown-Activity allowance: do not reuse a prior window's name. */
    public boolean matches(String pkg,String activity){
        if(!known(pkg,activity))return false;
        for(String prefix:exclude)if(activity.startsWith(fix(pkg,prefix)))return false;
        if(include.isEmpty())return true;
        for(String prefix:include)if(activity.startsWith(fix(pkg,prefix)))return true;
        return false;
    }
    private static String fix(String pkg,String prefix){return prefix.startsWith(".")?pkg+prefix:prefix;}
    private static boolean known(String pkg,String activity){
        return Rule.validPackage(pkg) && activity!=null && activity.length()<=250 && activity.startsWith(pkg+".")
                && ACTIVITY.matcher(activity).matches();
    }
    public JSONArray json()throws JSONException{return new JSONArray(data.toString());}
    public String expression(){return data.toString();}

    /** Serialized-engine observation. A same-window WINDOWS event may retain a known name;
     * an unknown STATE or another window revokes it, even if admission deduplicates the event. */
    public static final class Observation {
        private String pkg,activity;
        private int window=-1;
        public void clear(){pkg=activity=null;window=-1;}
        public void observe(String pkg,String activity,int window,boolean state){
            if(window<0 || !Rule.validPackage(pkg)){clear();return;}
            if(state || this.window!=window || !pkg.equals(this.pkg))this.activity=state && known(pkg,activity)?activity:null;
            this.pkg=pkg;this.window=window;
        }
        public String get(String pkg,int window){return window==this.window && Objects.equals(pkg,this.pkg)?activity:null;}
    }
}
