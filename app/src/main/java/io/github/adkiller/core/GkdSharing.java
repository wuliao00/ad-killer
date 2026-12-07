package io.github.adkiller.core;

import org.json.*;
import java.util.*;

/** Versioned bounded same-group sharing (v5 one-hop; v8 source-order cell binding). No selectors, Android nodes or mutable state stored here. */
public final class GkdSharing {
    private static final String[] FIELDS={"matchDelay","actionDelay","actionCd","actionMaximum","matchTime","resetMatch"};
    private final JSONObject data;
    public final String scope, signature;
    public final boolean sourceOrdered;
    public final List<Integer> bindingOrder;
    public final int key;
    public final GkdTiming timing;
    public final Map<Integer,Member> members;
    public static final class Member {
        public final int key,countKey,cdKey,countCell,cdCell;
        public final GkdTiming timing;
        private Member(int key,int countKey,int cdKey,int countCell,int cdCell,GkdTiming timing){
            this.key=key;this.countKey=countKey;this.cdKey=cdKey;this.countCell=countCell;this.cdCell=cdCell;this.timing=timing;
        }
    }
    public GkdSharing(JSONObject input)throws JSONException{this(input,false);}
    public GkdSharing(JSONObject input,boolean sourceOrdered)throws JSONException{
        this.sourceOrdered=sourceOrdered;
        data=new JSONObject(input.toString());
        if(!(sourceOrdered?GkdSpec.keys(data,"scope","key","members","binding"):GkdSpec.keys(data,"scope","key","members")))
            throw new IllegalArgumentException("未知共享条件");
        if(sourceOrdered && !"source-order-v1".equals(data.get("binding")))throw new IllegalArgumentException("未知共享绑定模式");
        Object scopeValue=data.get("scope");
        if(!(scopeValue instanceof String) || !((String)scopeValue).matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}"))throw new IllegalArgumentException("共享作用域无效");
        scope=(String)scopeValue;key=key(data,"key",sourceOrdered);
        JSONArray list=data.getJSONArray("members");
        if(list.length()<1 || list.length()>32)throw new IllegalArgumentException("共享组预算无效");
        Map<Integer,JSONObject> raw=new LinkedHashMap<>();Map<Integer,Integer> counts=new HashMap<>(),cds=new HashMap<>();
        GkdTiming.Reset reset=null;
        for(int i=0;i<list.length();i++){
            JSONObject member=list.getJSONObject(i);
            if(!GkdSpec.keys(member,"key","countKey","cdKey","timing"))throw new IllegalArgumentException("未知共享成员条件");
            int k=key(member,"key",sourceOrdered);if(raw.put(k,member)!=null)throw new IllegalArgumentException("共享 key 重复");
            counts.put(k,member.has("countKey")?key(member,"countKey",sourceOrdered):k);
            cds.put(k,member.has("cdKey")?key(member,"cdKey",sourceOrdered):k);
            GkdTiming t=new GkdTiming(member.getJSONArray("timing"),true);
            if(reset!=null && reset!=t.reset)throw new IllegalArgumentException("共享组必须使用相同重置模式");reset=t.reset;
        }
        if(!raw.containsKey(key))throw new IllegalArgumentException("共享成员不存在");
        validateLinks(counts,sourceOrdered);validateLinks(cds,sourceOrdered);
        bindingOrder=Collections.unmodifiableList(new ArrayList<>(raw.keySet()));
        Map<Integer,Integer> countCells=cells(counts,bindingOrder,sourceOrdered),cdCells=cells(cds,bindingOrder,sourceOrdered);
        Map<Integer,Member> resolved=new TreeMap<>();StringBuilder canonical=new StringBuilder();
        // v5 signatures remain byte-for-byte order-independent; v8 binding order is semantic identity.
        if(sourceOrdered)canonical.append("source-order:").append(bindingOrder).append(';');
        for(Map.Entry<Integer,JSONObject> entry:new TreeMap<>(raw).entrySet()){
            int k=entry.getKey(),count=counts.get(k),cd=cds.get(k);
            JSONArray original=entry.getValue().getJSONArray("timing");
            JSONArray effective=new JSONArray(original.toString());JSONObject rule=effective.getJSONObject(2);
            // Upstream precedence: own explicit value > referenced rule's explicit value > group > default.
            inherit(rule,raw.get(count).getJSONArray("timing").getJSONObject(2),"actionMaximum");
            inherit(rule,raw.get(cd).getJSONArray("timing").getJSONObject(2),"actionCd");
            GkdTiming t=new GkdTiming(effective,true);resolved.put(k,new Member(k,count,cd,countCells.get(k),cdCells.get(k),t));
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
    private static void validateLinks(Map<Integer,Integer> links,boolean sourceOrdered){
        for(Map.Entry<Integer,Integer> entry:links.entrySet()){
            Integer target=links.get(entry.getValue());
            if(target==null || !sourceOrdered && !target.equals(entry.getValue()))throw new IllegalArgumentException("共享引用悬空或超过一跳");
        }
    }
    /** Copy the target's CURRENT cell once in declaration order. Never recursively chase links or
     * union a connected component: a later rebind does not rewrite an earlier alias. */
    private static Map<Integer,Integer> cells(Map<Integer,Integer> links,List<Integer> order,boolean sourceOrdered){
        if(!sourceOrdered)return new HashMap<>(links);
        Map<Integer,Integer> cells=new HashMap<>();for(int key:order)cells.put(key,key);
        for(int key:order)cells.put(key,cells.get(links.get(key)));
        return cells;
    }
    private static int key(JSONObject object,String field,boolean signed)throws JSONException{
        return signed?GkdOrder.integer(object.get(field)):integer(object,field);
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
                String versionSignature=versionSignature(group.get(0));
                for(Rule rule:group){GkdSharing s=rule.gkd.sharing;if(!s.signature.equals(first.signature) || !found.add(s.key) || s.sourceOrdered && !rule.enabled
                        || !Objects.equals(versionSignature,versionSignature(rule))
                        || !Objects.equals(codeSignature(group.get(0)),codeSignature(rule))
                        || !Objects.equals(activitySignature(group.get(0)),activitySignature(rule)))valid=false;}
                if(!valid || !found.equals(first.members.keySet()))continue;
                Group state=new Group(first);for(Rule rule:group)rules.put(rule,state);
            }
        }
        private static String versionSignature(Rule rule){return rule.gkd.versionName==null?null:rule.gkd.versionName.signature;}
        private static String activitySignature(Rule rule){return rule.gkd.activityScope==null?null:rule.gkd.activityScope.signature;}
        private static String codeSignature(Rule rule){return rule.gkd.versionCode==null?null:rule.gkd.versionCode.signature;}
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
                counts.computeIfAbsent(member.countCell,ignored->new GkdTiming.Count());
                cooldowns.computeIfAbsent(member.cdCell,ignored->new GkdTiming.Cooldown());
            }
            for(Member member:definition.members.values())states.put(member.key,new GkdTiming.State(counts.get(member.countCell),cooldowns.get(member.cdCell)));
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
