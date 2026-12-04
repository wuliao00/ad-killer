package io.github.adkiller.core;

import org.json.*;
import java.util.*;

/** Versioned single-group, one-hop sharing. No selectors, Android nodes or mutable state stored here. */
public final class GkdSharing {
    private static final String[] FIELDS={"matchDelay","actionDelay","actionCd","actionMaximum","matchTime","resetMatch"};
    private final JSONObject data;
    public final String scope, signature;
    public final int key;
    public final GkdTiming timing;
    public final Map<Integer,Member> members;
    public static final class Member {
        public final int key,countKey,cdKey;
        public final GkdTiming timing;
        private Member(int key,int countKey,int cdKey,GkdTiming timing){this.key=key;this.countKey=countKey;this.cdKey=cdKey;this.timing=timing;}
    }
    public GkdSharing(JSONObject input)throws JSONException{
        data=new JSONObject(input.toString());
        if(!GkdSpec.keys(data,"scope","key","members"))throw new IllegalArgumentException("未知共享条件");
        Object scopeValue=data.get("scope");
        if(!(scopeValue instanceof String) || !((String)scopeValue).matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}"))throw new IllegalArgumentException("共享作用域无效");
        scope=(String)scopeValue;key=integer(data,"key");
        JSONArray list=data.getJSONArray("members");
        if(list.length()<1 || list.length()>32)throw new IllegalArgumentException("共享组预算无效");
        Map<Integer,JSONObject> raw=new TreeMap<>();Map<Integer,Integer> counts=new HashMap<>(),cds=new HashMap<>();
        GkdTiming.Reset reset=null;
        for(int i=0;i<list.length();i++){
            JSONObject member=list.getJSONObject(i);
            if(!GkdSpec.keys(member,"key","countKey","cdKey","timing"))throw new IllegalArgumentException("未知共享成员条件");
            int k=integer(member,"key");if(raw.put(k,member)!=null)throw new IllegalArgumentException("共享 key 重复");
            counts.put(k,member.has("countKey")?integer(member,"countKey"):k);
            cds.put(k,member.has("cdKey")?integer(member,"cdKey"):k);
            GkdTiming t=new GkdTiming(member.getJSONArray("timing"),true);
            if(reset!=null && reset!=t.reset)throw new IllegalArgumentException("共享组必须使用相同重置模式");reset=t.reset;
        }
        if(!raw.containsKey(key))throw new IllegalArgumentException("共享成员不存在");
        validateLinks(counts);validateLinks(cds);
        Map<Integer,Member> resolved=new TreeMap<>();StringBuilder canonical=new StringBuilder();
        for(Map.Entry<Integer,JSONObject> entry:raw.entrySet()){
            int k=entry.getKey(),count=counts.get(k),cd=cds.get(k);
            JSONArray original=entry.getValue().getJSONArray("timing");
            JSONArray effective=new JSONArray(original.toString());JSONObject rule=effective.getJSONObject(2);
            // Upstream precedence: own explicit value > referenced rule's explicit value > group > default.
            inherit(rule,raw.get(count).getJSONArray("timing").getJSONObject(2),"actionMaximum");
            inherit(rule,raw.get(cd).getJSONArray("timing").getJSONObject(2),"actionCd");
            GkdTiming t=new GkdTiming(effective,true);resolved.put(k,new Member(k,count,cd,t));
            canonical.append(k).append(':').append(count).append(':').append(cd).append(':');
            for(int i=0;i<3;i++)for(String field:FIELDS){
                JSONObject layer=original.getJSONObject(i);
                canonical.append(layer.has(field)?String.valueOf(layer.get(field)):"_").append(';');
            }
        }
        signature=canonical.toString();members=Collections.unmodifiableMap(resolved);timing=members.get(key).timing;
    }
    private static void inherit(JSONObject rule,JSONObject target,String field)throws JSONException{
        if(!rule.has(field) && target.has(field))rule.put(field,target.get(field));
    }
    private static void validateLinks(Map<Integer,Integer> links){
        for(Map.Entry<Integer,Integer> entry:links.entrySet()){
            Integer target=links.get(entry.getValue());
            if(target==null || !target.equals(entry.getValue()))throw new IllegalArgumentException("共享引用悬空或超过一跳");
        }
    }
    static int integer(JSONObject object,String field)throws JSONException{
        Object value=object.get(field);
        if(!(value instanceof Number))throw new IllegalArgumentException("共享 key 必须为整数");
        long n=((Number)value).longValue();
        if(n<0 || n>Integer.MAX_VALUE || ((Number)value).doubleValue()!=n)throw new IllegalArgumentException("共享 key 超出范围");
        return (int)n;
    }
    public JSONObject json()throws JSONException{return new JSONObject(data.toString());}

    /** Engine-private graph, rebuilt on foreground/config changes; incomplete or conflicting graphs fail closed. */
    public static final class Runtime {
        private final Map<Rule,Group> rules=new IdentityHashMap<>();
        public Runtime(Collection<Rule> source){
            Map<String,List<Rule>> scopes=new HashMap<>();
            for(Rule rule:source)if(rule.gkd!=null && rule.gkd.sharing!=null)
                scopes.computeIfAbsent(rule.packageName+":"+rule.gkd.sharing.scope,ignored->new ArrayList<>()).add(rule);
            for(List<Rule> group:scopes.values()){
                GkdSharing first=group.get(0).gkd.sharing;Set<Integer> found=new HashSet<>();boolean valid=true;
                for(Rule rule:group){GkdSharing s=rule.gkd.sharing;if(!s.signature.equals(first.signature) || !found.add(s.key))valid=false;}
                if(!valid || !found.equals(first.members.keySet()))continue;
                Group state=new Group(first);for(Rule rule:group)rules.put(rule,state);
            }
        }
        public GkdTiming.State state(Rule rule,long elapsed,long now){
            Group group=rules.get(rule);
            if(group==null || !group.advance(elapsed,now))return null;
            return group.states.get(rule.gkd.sharing.key);
        }
        public void missing(){for(Group group:new HashSet<>(rules.values()))for(GkdTiming.State state:group.states.values())state.missing();}
    }
    private static final class Group {
        final Map<Integer,GkdTiming.State> states=new HashMap<>();
        final Map<Integer,GkdTiming.Count> counts=new HashMap<>();
        final Map<Integer,GkdTiming.Cooldown> cooldowns=new HashMap<>();
        long origin=-1,lastSeen=-1;
        Group(GkdSharing definition){
            for(Member member:definition.members.values()){
                counts.computeIfAbsent(member.countKey,ignored->new GkdTiming.Count());
                cooldowns.computeIfAbsent(member.cdKey,ignored->new GkdTiming.Cooldown());
            }
            for(Member member:definition.members.values())states.put(member.key,new GkdTiming.State(counts.get(member.countKey),cooldowns.get(member.cdKey)));
        }
        boolean advance(long elapsed,long now){
            if(elapsed<0 || now<elapsed || now<lastSeen || now-elapsed<origin)return false;
            if(origin!=now-elapsed){
                origin=now-elapsed;
                // Eager reset before any member is evaluated. Lazy per-member reset would erase a
                // sibling's just-recorded attempt when that member is first visited in the same epoch.
                for(GkdTiming.Count count:counts.values())count.clear();
                for(GkdTiming.Cooldown cd:cooldowns.values())cd.clear();
                for(GkdTiming.State state:states.values())state.missing();
            }
            lastSeen=now;return true;
        }
    }
}
