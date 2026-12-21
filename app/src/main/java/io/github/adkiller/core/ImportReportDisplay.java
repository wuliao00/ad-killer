package io.github.adkiller.core;

import java.util.*;
import org.json.*;

/** Read-only bounded view of existing report metadata. Never imports, validates or enables a rule. */
public final class ImportReportDisplay {
    public static final int MAX_CHARS=65536;
    public enum State { ABSENT, READABLE, UNREADABLE }
    public enum Format { NATIVE, LTT, GKD_LEGACY, GKD_REFERENCE, UNKNOWN }
    public enum Filter { ALL_STATIC, LAUNCHABLE, UNKNOWN }
    public enum Reason {
        GLOBAL("全局组不转换为全应用点击"),
        PACKAGE("无效或非普通应用包名"),
        NOT_LAUNCHABLE("不在本机可启动应用列表，未转换"),
        FIELDS("含未实现的条件/关联/版本名称/位置或动作链，整条跳过"),
        SCHEDULING("含未实现的优先/强制调度或无效排序，整条跳过"),
        ACTION("非控件 click 动作不执行","非 click 动作需要引用引擎，整条跳过","未知动作，整条跳过"),
        COMPOUND("多节点 matches / anyMatches / 缺失选择器不降级"),
        CAPACITY("达到 2000 条容量，未静默截断"),
        SELECTOR("选择器或上下文超出已实现安全子集"),
        SHARING("共享组含悬空/重复/多跳/重置差异/未实现条件或超预算，整组跳过",
                "共享组含悬空/重复/非法 key/重置差异/未实现条件或超预算，整组跳过"),
        LTT_HASH("李跳跳包名哈希未解析或碰撞：不猜测包名"),
        LTT_SETTINGS("李跳跳存在未支持的应用行为设置"),
        LTT_POPUP("李跳跳弹窗/条件动作尚不支持"),
        LTT_LITERAL("李跳跳仅接收 =精确跳过文字，不扩大包含/ID/组合匹配"),
        UNKNOWN();
        private final String[] diagnostics;
        Reason(String...diagnostics){this.diagnostics=diagnostics.clone();}
    }
    public static final class Result {
        public final State state;
        public final Format format;
        public final Filter filter;
        public final String sourceName;
        public final long sourceVersion;
        public final int apps,groups,considered,converted,skipped;
        public final Map<Reason,Integer> reasons;
        public final Map<String,Integer> packages;
        private Result(State state,Format format,Filter filter,String sourceName,long sourceVersion,int apps,int groups,
                int considered,int converted,int skipped,Map<Reason,Integer> reasons,Map<String,Integer> packages){
            this.state=state;this.format=format;this.filter=filter;this.sourceName=sourceName;this.sourceVersion=sourceVersion;
            this.apps=apps;this.groups=groups;this.considered=considered;this.converted=converted;this.skipped=skipped;
            EnumMap<Reason,Integer> copy=new EnumMap<>(Reason.class);copy.putAll(reasons);
            this.reasons=Collections.unmodifiableMap(copy);this.packages=Collections.unmodifiableMap(new TreeMap<>(packages));
        }
    }
    private ImportReportDisplay(){}
    public static Reason reason(String diagnostic){
        if(diagnostic!=null)for(Reason reason:Reason.values())for(String known:reason.diagnostics)if(diagnostic.equals(known))return reason;
        return Reason.UNKNOWN;
    }
    private static Result empty(State state){
        return new Result(state,Format.UNKNOWN,Filter.UNKNOWN,"",0,0,0,0,0,0,Collections.emptyMap(),Collections.emptyMap());
    }
    public static Result read(String source){
        if(source==null)return empty(State.ABSENT);
        if(source.length()>MAX_CHARS)return empty(State.UNREADABLE);
        try{
            Object decoded=Json5.parseBounded(source,MAX_CHARS,6,4096);
            if(!(decoded instanceof JSONObject))throw new IllegalArgumentException("Report must be an object");
            JSONObject data=(JSONObject)decoded;
            String rawFormat=string(data,"format",120),rawFilter=string(data,"packageFilter",120);
            String name=string(data,"sourceName",120),hash=string(data,"decodedUtf8Sha256",64);
            if(!hash.isEmpty() && !hash.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Report hash");
            Object version=data.get("sourceVersion");
            if(!(version instanceof Long || version instanceof Integer))throw new IllegalArgumentException("Report version");
            int apps=count(data,"apps",Integer.MAX_VALUE),groups=count(data,"groups",Integer.MAX_VALUE),
                    considered=count(data,"considered",Integer.MAX_VALUE),converted=count(data,"converted",io.github.adkiller.data.Config.MAX_RULES),
                    skipped=count(data,"skipped",Integer.MAX_VALUE);
            JSONObject rawReasons=data.getJSONObject("reasons"),rawPackages=data.getJSONObject("packages");
            if(rawReasons.length()>64 || rawPackages.length()>io.github.adkiller.data.Config.MAX_RULES)throw new IllegalArgumentException("Report capacity");
            Map<Reason,Integer> reasons=new EnumMap<>(Reason.class);Map<String,Integer> packages=new TreeMap<>();
            long total=0;
            for(Iterator<String> it=rawReasons.keys();it.hasNext();){
                String key=it.next();if(key.length()>200)throw new IllegalArgumentException("Report reason length");
                int count=count(rawReasons,key,Integer.MAX_VALUE);Reason category=reason(key);
                long merged=(long)reasons.getOrDefault(category,0)+count;
                if(merged>Integer.MAX_VALUE)throw new IllegalArgumentException("Report count overflow");
                reasons.put(category,(int)merged);total+=count;
            }
            if(total!=skipped)throw new IllegalArgumentException("Report reason total");
            long packageTotal=0;
            for(Iterator<String> it=rawPackages.keys();it.hasNext();){
                String pkg=it.next();if(!Rule.validPackage(pkg))throw new IllegalArgumentException("Report package");
                int count=count(rawPackages,pkg,io.github.adkiller.data.Config.MAX_RULES);packages.put(pkg,count);packageTotal+=count;
            }
            // Historical Li Tiao Tiao reports omit the package inventory; do not fabricate it.
            if(packageTotal>converted)throw new IllegalArgumentException("Report package total");
            Format format="净启备份".equals(rawFormat)?Format.NATIVE:"李跳跳 JSON（保守子集）".equals(rawFormat)?Format.LTT
                    :"GKD JSON/JSON5（有界单节点条件子集）".equals(rawFormat)?Format.GKD_LEGACY
                    :"GKD JSON/JSON5（有界节点/关系选择器；订阅条件子集）".equals(rawFormat)?Format.GKD_REFERENCE:Format.UNKNOWN;
            Filter filter="不筛选应用（静态兼容性评估）".equals(rawFilter)?Filter.ALL_STATIC
                    :"仅本机可启动应用，仍需手动选择启用".equals(rawFilter)?Filter.LAUNCHABLE:Filter.UNKNOWN;
            return new Result(State.READABLE,format,filter,displayName(name),((Number)version).longValue(),apps,groups,considered,
                    converted,skipped,reasons,packages);
        }catch(Exception invalid){return empty(State.UNREADABLE);}
    }
    private static int count(JSONObject data,String key,int maximum)throws JSONException{
        Object value=data.get(key);
        if(!(value instanceof Long || value instanceof Integer))throw new IllegalArgumentException("Report integer required");
        long n=((Number)value).longValue();if(n<0 || n>maximum)throw new IllegalArgumentException("Report count range");return (int)n;
    }
    private static String string(JSONObject data,String key,int maximum)throws JSONException{
        Object value=data.get(key);
        if(!(value instanceof String) || ((String)value).length()>maximum)throw new IllegalArgumentException("Report text");return (String)value;
    }
    /** Preserve source data in storage; neutralize controls/bidi only in the short display name. */
    private static String displayName(String source){
        StringBuilder result=new StringBuilder();
        for(int at=0;at<source.length();){
            int code=source.codePointAt(at);at+=Character.charCount(code);int type=Character.getType(code);
            result.appendCodePoint(Character.isISOControl(code) || type==Character.FORMAT || type==Character.LINE_SEPARATOR
                    || type==Character.PARAGRAPH_SEPARATOR || type==Character.SURROGATE?0xfffd:code);
        }
        return result.toString();
    }
}
