package io.github.adkiller.core;

import java.util.*;
import org.json.*;

/** Explicit v13 bounded same-group last-trigger prerequisites. Not a multi-action scheduler. */
public final class GkdPrerequisites {
    private final JSONObject data;
    public final String scope,signature;
    public final int key;
    public final Map<Integer,Set<Integer>> members;
    public GkdPrerequisites(JSONObject input)throws JSONException {
        data=new JSONObject(input.toString());
        if(!GkdSpec.keys(data,"scope","key","members"))throw new IllegalArgumentException("未知前置依赖字段");
        Object rawScope=data.get("scope");
        if(!(rawScope instanceof String) || !((String)rawScope).matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}"))
            throw new IllegalArgumentException("前置依赖作用域无效");
        scope=(String)rawScope;key=GkdOrder.integer(data.get("key"));
        JSONArray values=data.getJSONArray("members");
        if(values.length()<1 || values.length()>32)throw new IllegalArgumentException("前置依赖组超预算");
        Map<Integer,Set<Integer>> parsed=new TreeMap<>();
        for(int i=0;i<values.length();i++){
            JSONObject member=values.getJSONObject(i);
            if(!GkdSpec.keys(member,"key","preKeys"))throw new IllegalArgumentException("未知前置依赖成员字段");
            int k=GkdOrder.integer(member.get("key"));
            if(parsed.put(k,keys(member.get("preKeys")))!=null)throw new IllegalArgumentException("前置依赖 key 重复");
        }
        if(!parsed.containsKey(key))throw new IllegalArgumentException("前置依赖成员缺失");
        StringBuilder canonical=new StringBuilder();
        for(Map.Entry<Integer,Set<Integer>> entry:parsed.entrySet()){
            if(!parsed.keySet().containsAll(entry.getValue()))throw new IllegalArgumentException("前置依赖悬空");
            canonical.append(entry.getKey()).append(':').append(entry.getValue()).append(';');
        }
        signature=canonical.toString();members=Collections.unmodifiableMap(parsed);
    }
    /** Scalar/list compatibility, but explicit null, coercion and overflow always refuse. */
    public static Set<Integer> keys(Object raw)throws JSONException {
        JSONArray values=raw instanceof JSONArray?(JSONArray)raw:new JSONArray().put(raw);
        if(values.length()>32)throw new IllegalArgumentException("前置 key 列表超预算");
        Set<Integer> result=new TreeSet<>();
        for(int i=0;i<values.length();i++)result.add(GkdOrder.integer(values.get(i)));
        return Collections.unmodifiableSet(result);
    }
    public JSONObject json()throws JSONException{return new JSONObject(data.toString());}
    public String expression(){return data.toString();}

    /** Serialized-engine-only state. No action authority, persistence, node or clock access. */
    public static final class Runtime {
        private final Map<Rule,Binding> bindings=new IdentityHashMap<>();
        private Rule last;
        public Runtime(Collection<Rule> source){
            Map<String,List<Rule>> groups=new HashMap<>();
            for(Rule rule:source)if(rule.gkd!=null && rule.gkd.prerequisites!=null)
                groups.computeIfAbsent(rule.packageName+":"+rule.gkd.prerequisites.scope,unused->new ArrayList<>()).add(rule);
            for(List<Rule> group:groups.values()){
                GkdPrerequisites first=group.get(0).gkd.prerequisites;Set<Integer> found=new HashSet<>();boolean valid=true;
                for(Rule rule:group){GkdPrerequisites p=rule.gkd.prerequisites;
                    if(!rule.enabled || !first.signature.equals(p.signature) || !found.add(p.key))valid=false;
                }
                if(!valid || !found.equals(first.members.keySet()))continue;
                Object identity=new Object();
                for(Rule rule:group)bindings.put(rule,new Binding(identity,rule.gkd.prerequisites));
            }
        }
        public boolean eligible(Rule rule){
            if(rule.gkd==null || rule.gkd.prerequisites==null)return true;
            Binding current=bindings.get(rule);if(current==null)return false;
            if(current.definition.members.get(current.definition.key).isEmpty())return true;
            Binding previous=bindings.get(last);
            return previous!=null && previous.group==current.group
                    && current.definition.members.get(current.definition.key).contains(previous.definition.key);
        }
        /** Only after platform acceptance, never on a selector hit, attempt, refusal or confirmation. */
        public void accepted(Rule rule){last=rule!=null && eligible(rule)?rule:null;}
        public void clear(){last=null;}
        private static final class Binding {
            final Object group;final GkdPrerequisites definition;
            Binding(Object group,GkdPrerequisites definition){this.group=group;this.definition=definition;}
        }
    }
}
