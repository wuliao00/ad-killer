package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import org.json.*;
import java.util.*;

/** Deliberately small, fail-closed format adapter. Never evaluates a selector DSL or JavaScript. */
public final class RuleImport {
    public static final class Report {
        public final List<Rule> rules = new ArrayList<>();
        public final List<String> issues = new ArrayList<>();
        public int skipped, considered, apps, totalGroups;
        public final Map<String,Integer> reasons = new LinkedHashMap<>();
        public final Map<String,Integer> packageRules = new TreeMap<>();
        public String sourceName = "", decodedUtf8Sha256 = "", packageFilter = "不筛选应用（静态兼容性评估）";
        public long sourceVersion;
        public JSONObject summary() throws JSONException {
            return new JSONObject().put("format",format).put("sourceName",sourceName).put("sourceVersion",sourceVersion)
                .put("packageFilter",packageFilter).put("apps",apps).put("groups",totalGroups).put("considered",considered).put("converted",rules.size())
                .put("decodedUtf8Sha256",decodedUtf8Sha256).put("skipped",skipped).put("reasons",new JSONObject(reasons)).put("packages",new JSONObject(packageRules));
        }
        public String format;
        public Config nativeConfig;
        /** Explicit user opt-in; without it only click actions are imported. */
        public boolean fullSemantics;
        void skip(String reason) { skipped++; reasons.put(reason, reasons.containsKey(reason) ? reasons.get(reason)+1 : 1); if (issues.size() < 25) issues.add(reason); }
    }
    private static final Set<String> LABELS = new HashSet<>(Arrays.asList("跳过", "跳过广告", "Skip", "Skip ad", "Skip Ad"));
    private RuleImport() {}
    public static Report parse(String input, Collection<String> installed) throws JSONException {
        return parseForApps(input, installed, null);
    }
    public static Report parseForApps(String input, Collection<String> installed, Collection<String> packageFilter) throws JSONException {
        return parseForApps(input,installed,packageFilter,null);
    }
    /** Reference compilation is optional; SDK-free callers retain exact legacy compatibility. */
    public static Report parseForApps(String input,Collection<String> installed,Collection<String> packageFilter,java.util.function.Consumer<String> referenceValidator) throws JSONException {
        return parseForApps(input,installed,packageFilter,referenceValidator,false);
    }
    public static Report parseForApps(String input,Collection<String> installed,Collection<String> packageFilter,java.util.function.Consumer<String> referenceValidator,boolean fullSemantics) throws JSONException {
        Object parsed=Json5.parse(input);
        Report r = new Report();
        r.fullSemantics=fullSemantics;
        try {
            byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex=new StringBuilder();for(byte b:digest)hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));r.decodedUtf8Sha256=hex.toString();
        } catch(java.security.NoSuchAlgorithmException unavailable) {throw new IllegalStateException("SHA-256 unavailable",unavailable);}
        if (parsed instanceof JSONArray) {
            r.format = "李跳跳 JSON（保守子集）";
            ltt((JSONArray)parsed, installed, r);
        } else {
            if(!(parsed instanceof JSONObject))throw new IllegalArgumentException("需要规则对象或数组");
            JSONObject object = (JSONObject)parsed;
            if (object.has("enabledApps")) {
                r.format = "净启备份"; r.nativeConfig = Config.fromImport(object.toString()); return r;
            }
            if (!object.has("apps")) throw new IllegalArgumentException("未知规则格式");
            if(packageFilter!=null)r.packageFilter="仅本机可启动应用，仍需手动选择启用";
            gkd(object,r,packageFilter==null?null:new HashSet<>(packageFilter),referenceValidator);
        }
        return r;
    }
    private static JSONArray array(Object value) throws JSONException {
        if(value instanceof JSONArray)return (JSONArray)value;
        if(value==null||value==JSONObject.NULL)return new JSONArray();
        return new JSONArray().put(value);
    }
    private static boolean layerKeys(JSONObject o, boolean app,boolean extended) {
        Iterator<String> it=o.keys();
        Set<String> names=new HashSet<>(Arrays.asList("key","name","desc","enable","fastQuery","quickFind","snapshotUrls","exampleUrls","excludeSnapshotUrls","activityIds","excludeActivityIds","versionCodes","excludeVersionCodes","matchTime","actionMaximum","actionCd","resetMatch","forcedTime","priorityTime","order"));
        if(extended){Collections.addAll(names,"matchDelay","actionDelay");if(!app)Collections.addAll(names,"actionCdKey","actionMaximumKey","matchRoot","versionName","versionNames","excludeVersionNames","versionCode");}
        names.add(app?"groups":"rules");if(app)names.add("id");
        while(it.hasNext())if(!names.contains(it.next()))return false;return true;
    }
    private static JSONObject specData(boolean timed,boolean inherited,JSONObject...layers)throws JSONException {
        long window=10000;JSONArray contexts=new JSONArray();
        for(JSONObject layer:layers){
            JSONObject context=new JSONObject();
            for(String k:new String[]{"activityIds","excludeActivityIds","versionCodes","excludeVersionCodes"})if(layer.has(k))context.put(k,array(layer.get(k)));
            contexts.put(context);
            for(String k:new String[]{"matchTime","actionMaximum","actionCd","forcedTime","priorityTime"})if(layer.has(k)){
                Object raw=layer.get(k);if(!(raw instanceof Number)||((Number)raw).doubleValue()!=((Number)raw).longValue())throw new IllegalArgumentException("不支持的时序或次数条件");
                long n=((Number)raw).longValue();
                if(n<0 || !timed && (k.equals("actionMaximum")&&n<1 || k.equals("actionCd")&&n>1500))throw new IllegalArgumentException("不支持的时序或次数条件");
                if(!timed && k.equals("matchTime")&&n>0)window=Math.min(window,n);
            }
            if(layer.has("resetMatch") && !("app".equals(layer.opt("resetMatch")) || inherited && "activity".equals(layer.opt("resetMatch"))))throw new IllegalArgumentException("不支持的重置条件");
        }
        return new JSONObject().put("contexts",contexts).put("windowMs",window);
    }
    private static GkdSpec spec(String selector,java.util.function.Consumer<String> referenceValidator,JSONObject...layers)throws JSONException {
        JSONObject data=specData(false,false,layers).put("selector",selector);
        try{return new GkdSpec(data);}catch(IllegalArgumentException unsupported){
            if(referenceValidator==null)throw unsupported;
            referenceValidator.accept(selector);
            return new GkdSpec(data.put("engine","gkd-reference-v1"));
        }
    }
    private static GkdSpec compound(JSONObject rule,java.util.function.Consumer<String> validator,JSONObject...layers)throws JSONException {
        if(validator==null)throw new IllegalArgumentException("复合选择器需要引用引擎");
        boolean timed=hasTiming(layers);
        // Nonstandard app-layer execution constraints retain the explicit legacy v3 intersection.
        // A normal GKD app has only id/name/groups; v4 resolves its group/rule execution parameters.
        boolean inherited=timed && layers.length==3 && !hasTiming(layers[0]);
        JSONObject data=specData(timed,inherited,layers).put("engine",timed?(inherited?"gkd-reference-v4":"gkd-reference-v3"):"gkd-reference-v2");
        // Non-click actions only exist in compound/reference schemas; click keeps the historical wire format.
        Object rawAction=rule.opt("action");
        if(rawAction!=null && !"click".equals(rawAction))data.put("action",rawAction);
        if(timed){
            JSONArray constraints=new JSONArray();
            for(JSONObject layer:layers){
                JSONObject values=new JSONObject();
                for(String key:(inherited?new String[]{"matchDelay","actionDelay","actionCd","actionMaximum","matchTime","resetMatch"}
                        :new String[]{"matchDelay","actionDelay","actionCd","actionMaximum","matchTime"}))
                    if(layer.has(key))values.put(key,layer.get(key));
                constraints.put(values);
            }
            data.put("timing",constraints);
        }
        for(String key:new String[]{"matches","anyMatches","excludeMatches","excludeAllMatches"})data.put(key,array(rule.opt(key)));
        GkdSpec result=new GkdSpec(data); // Enforce all budgets before invoking any compiler.
        for(List<String> list:Arrays.asList(result.positiveMatches,result.anyMatches,result.excludeMatches,result.excludeAllMatches))
            for(String expression:list)validator.accept(expression);
        return result;
    }
    private static boolean hasTiming(JSONObject...layers){
        for(JSONObject layer:layers)for(String key:new String[]{"matchDelay","actionDelay","actionCd","actionMaximum","matchTime","resetMatch"})
            if(layer.has(key))return true;
        return false;
    }
    private static boolean supportedScheduling(JSONObject...layers){
        for(JSONObject layer:layers)for(String key:new String[]{"forcedTime","priorityTime"})if(layer.has(key)){
            Object value=layer.opt(key);
            if(!(value instanceof Number) || ((Number)value).doubleValue()!=0)return false;
        }
        // Upstream order belongs to group/rule, not an app-level execution layer.
        try{
            if(layers.length!=3)return false;
            if(layers[0].has("order") && GkdOrder.integer(layers[0].get("order"))!=0)return false;
            for(int i=1;i<3;i++)if(layers[i].has("order"))GkdOrder.integer(layers[i].get("order"));
        }catch(IllegalArgumentException|JSONException invalid){return false;}
        return true;
    }
    private static GkdSpec ordered(GkdSpec base,JSONObject group,JSONObject rule)throws JSONException{
        if(!group.has("order") && !rule.has("order"))return base;
        JSONArray layers=new JSONArray();
        for(JSONObject source:new JSONObject[]{group,rule}){
            JSONObject layer=new JSONObject();if(source.has("order"))layer.put("order",source.get("order"));layers.put(layer);
        }
        return new GkdSpec(new JSONObject().put("engine","gkd-reference-v6").put("base",base.json()).put("order",layers));
    }
    private static GkdSpec queryScoped(GkdSpec base,JSONObject group,JSONObject rule)throws JSONException{
        if(!group.has("matchRoot") && !rule.has("matchRoot"))return base;
        JSONArray layers=new JSONArray();
        for(JSONObject source:new JSONObject[]{group,rule}){
            JSONObject layer=new JSONObject();if(source.has("matchRoot"))layer.put("matchRoot",source.get("matchRoot"));layers.put(layer);
        }
        // Validate shadowed group values too; invalid scope must never disappear via an override.
        GkdQueryScope scope=new GkdQueryScope(layers);
        return new GkdSpec(new JSONObject().put("engine","gkd-reference-v7").put("base",base.json()).put("queryScope",scope.json()));
    }
    private static boolean hasVersionName(JSONObject...layers){
        for(JSONObject layer:layers)for(String field:new String[]{"versionName","versionNames","excludeVersionNames"})if(layer.has(field))return true;
        return false;
    }
    private static GkdSpec versionNamed(GkdSpec base,JSONObject group,JSONObject rule)throws JSONException{
        if(!hasVersionName(group,rule))return base;
        JSONArray layers=new JSONArray();
        for(JSONObject source:new JSONObject[]{group,rule}){
            JSONObject layer=new JSONObject();
            for(String field:new String[]{"versionName","versionNames","excludeVersionNames"})if(source.has(field))layer.put(field,source.get(field));
            layers.put(layer);
        }
        boolean pattern=false;
        for(JSONObject source:new JSONObject[]{group,rule}){
            JSONObject matcher=source.optJSONObject("versionName");if(matcher!=null && matcher.has("pattern"))pattern=true;
        }
        return new GkdSpec(new JSONObject().put("engine",pattern?"gkd-reference-v11":"gkd-reference-v9").put("base",base.json()).put("versionName",layers));
    }
    private static boolean hasVersionCode(JSONObject...layers){
        for(JSONObject layer:layers)if(layer.has("versionCode"))return true;return false;
    }
    private static GkdSpec versionCoded(GkdSpec base,JSONObject app,JSONObject group,JSONObject rule)throws JSONException{
        if(!hasVersionCode(group,rule))return base;
        for(JSONObject layer:new JSONObject[]{app,group,rule})
            if(layer.has("versionCodes") || layer.has("excludeVersionCodes"))
                throw new IllegalArgumentException("现代版本代码不能混合历史版本代码条件");
        JSONArray layers=new JSONArray();
        for(JSONObject source:new JSONObject[]{group,rule}){
            JSONObject layer=new JSONObject();if(source.has("versionCode"))layer.put("versionCode",source.get("versionCode"));layers.put(layer);
        }
        return new GkdSpec(new JSONObject().put("engine","gkd-reference-v10").put("base",base.json()).put("versionCode",layers));
    }
    private static boolean hasActivity(JSONObject...layers){
        for(JSONObject layer:layers)if(layer.has("activityIds") || layer.has("excludeActivityIds"))return true;return false;
    }
    private static GkdSpec activityScoped(GkdSpec base,JSONObject app,JSONObject group,JSONObject rule)throws JSONException{
        if(!hasActivity(app,group,rule))return base;
        if(hasActivity(app))throw new IllegalArgumentException("v12 不支持应用层 Activity 条件");
        JSONArray layers=new JSONArray();
        for(JSONObject source:new JSONObject[]{group,rule}){
            JSONObject layer=new JSONObject();
            for(String field:new String[]{"activityIds","excludeActivityIds"})if(source.has(field))layer.put(field,source.get(field));
            layers.put(layer);
        }
        GkdActivityScope scope=new GkdActivityScope(layers); // Validate BOTH raw layers before removing legacy copies.
        JSONObject wire=base.json(),payload=wire;int depth=0;
        while(payload.has("base")){
            if(++depth>4)throw new IllegalArgumentException("Activity 基础包装超预算");
            payload=payload.getJSONObject("base");
        }
        JSONArray contexts=payload.getJSONArray("contexts");
        for(int i=0;i<contexts.length();i++){
            contexts.getJSONObject(i).remove("activityIds");contexts.getJSONObject(i).remove("excludeActivityIds");
        }
        return new GkdSpec(new JSONObject().put("engine","gkd-reference-v12").put("base",wire).put("activity",scope.json()));
    }
    private static boolean ruleKeys(JSONObject rule,boolean extended){
        Set<String> allowed=new HashSet<>(Arrays.asList("key","name","desc","enable","matches","action","activityIds","excludeActivityIds","versionCodes","excludeVersionCodes","matchTime","actionMaximum","actionCd","resetMatch","forcedTime","priorityTime","order","fastQuery","quickFind","snapshotUrls","exampleUrls","excludeSnapshotUrls"));
        if(extended)Collections.addAll(allowed,"anyMatches","excludeMatches","excludeAllMatches","matchDelay","actionDelay","actionCdKey","actionMaximumKey","matchRoot","versionName","versionNames","excludeVersionNames","versionCode","preKeys");
        Iterator<String> names=rule.keys();while(names.hasNext())if(!allowed.contains(names.next()))return false;return true;
    }
    private static void gkd(JSONObject object,Report r,Set<String> packageFilter,java.util.function.Consumer<String> referenceValidator)throws JSONException {
        r.format=referenceValidator==null?"GKD JSON/JSON5（有界单节点条件子集）":"GKD JSON/JSON5（有界节点/关系选择器；订阅条件子集）";
        r.sourceName=object.optString("name","");if(r.sourceName.length()>120)r.sourceName=r.sourceName.substring(0,120);
        r.sourceVersion=object.optLong("version",0);
        JSONArray apps=object.getJSONArray("apps"),global=object.optJSONArray("globalGroups");r.apps=apps.length();
        if(global!=null)for(int i=0;i<global.length();i++)r.skip("全局组不转换为全应用点击");
        for(int i=0;i<apps.length();i++){
            JSONObject app=apps.getJSONObject(i);String pkg=app.getString("id");
            JSONArray groups=app.optJSONArray("groups");if(groups==null)continue; // Exclusion-only app entries are valid GKD data.
            r.totalGroups+=groups.length();
            if(!Rule.validPackage(pkg) || packageFilter!=null && !packageFilter.contains(pkg)){
                // Count rejected source rules as well: source inventory must not silently omit protected android entries.
                for(int j=0;j<groups.length();j++) for(int k=0;k<array(groups.getJSONObject(j).opt("rules")).length();k++){
                    r.considered++;r.skip(!Rule.validPackage(pkg)?"无效或非普通应用包名":"不在本机可启动应用列表，未转换");
                }
                continue;
            }
            for(int j=0;j<groups.length();j++){
                JSONObject group=groups.getJSONObject(j);JSONArray rules=array(group.opt("rules"));
                if(referenceValidator!=null && (hasSharing(group,rules) || hasPrerequisites(rules))){
                    sharedGroup(app,group,rules,pkg,r,referenceValidator);continue;
                }
                for(int k=0;k<rules.length();k++){
                    r.considered++;
                    Object raw=rules.get(k);JSONObject rule=raw instanceof JSONObject?(JSONObject)raw:new JSONObject().put("matches",raw);
                    if(!layerKeys(app,true,referenceValidator!=null)||!layerKeys(group,false,referenceValidator!=null)||!ruleKeys(rule,referenceValidator!=null)){
                        r.skip("含未实现的条件/关联/版本名称/位置或动作链，整条跳过");continue;
                    }
                    if(referenceValidator!=null && !supportedScheduling(app,group,rule)){
                        r.skip("含未实现的优先/强制调度或无效排序，整条跳过");continue;
                    }
                    Object rawAction=rule.opt("action");
                    String action=rawAction==null?"click":rawAction instanceof String?(String)rawAction:"";
                    if(!"click".equals(action) && !(r.fullSemantics && GkdSpec.ACTIONS.contains(action))){
                        r.skip(r.fullSemantics?"未知动作，整条跳过":"非控件 click 动作不执行");continue;
                    }
                    if(!"click".equals(action) && referenceValidator==null){r.skip("非 click 动作需要引用引擎，整条跳过");continue;}
                    JSONArray matches=array(rule.opt("matches"));
                    boolean combined=referenceValidator!=null && (hasTiming(app,group,rule) || group.has("order") || rule.has("order") || group.has("matchRoot") || rule.has("matchRoot") || hasVersionName(group,rule) || hasVersionCode(group,rule) || hasActivity(app,group,rule)) || matches.length()!=1 || rule.has("anyMatches") || rule.has("excludeMatches") || rule.has("excludeAllMatches");
                    if(referenceValidator==null && combined || !combined && !(matches.get(0) instanceof String)){
                        r.skip("多节点 matches / anyMatches / 缺失选择器不降级");continue;
                    }
                    try{
                        GkdSpec compiled=combined||!"click".equals(action)?compound(rule,referenceValidator,app,group,rule):spec(matches.getString(0),referenceValidator,app,group,rule);
                        if(referenceValidator!=null)compiled=activityScoped(versionCoded(versionNamed(queryScoped(ordered(compiled,group,rule),group,rule),group,rule),app,group,rule),app,group,rule);
                        if(r.rules.size()>=Config.MAX_RULES){r.skip("达到 2000 条容量，未静默截断");continue;}
                        r.rules.add(new Rule("import-"+r.rules.size(),pkg,"GKD 条件","",false,true,compiled));
                        r.packageRules.put(pkg,r.packageRules.containsKey(pkg)?r.packageRules.get(pkg)+1:1);
                    }catch(IllegalArgumentException bad){r.skip("选择器或上下文超出已实现安全子集");}
                }
            }
        }
    }
    private static boolean hasPrerequisites(JSONArray rules){
        for(int i=0;i<rules.length();i++){JSONObject rule=rules.optJSONObject(i);if(rule!=null && rule.has("preKeys"))return true;}
        return false;
    }
    private static boolean hasSharing(JSONObject group,JSONArray rules){
        if(group.has("actionCdKey") || group.has("actionMaximumKey"))return true;
        for(int i=0;i<rules.length();i++){
            JSONObject rule=rules.optJSONObject(i);
            if(rule!=null && (rule.has("actionCdKey") || rule.has("actionMaximumKey")))return true;
        }
        return false;
    }
    private static JSONObject withoutLinks(JSONObject source)throws JSONException{
        JSONObject copy=new JSONObject(source.toString());copy.remove("actionCdKey");copy.remove("actionMaximumKey");return copy;
    }
    private static JSONArray sharingTiming(JSONObject group,JSONObject rule)throws JSONException{
        JSONArray result=new JSONArray().put(new JSONObject());
        for(JSONObject layer:new JSONObject[]{group,rule}){
            JSONObject values=new JSONObject();
            for(String field:new String[]{"matchDelay","actionDelay","actionCd","actionMaximum","matchTime","resetMatch"})
                if(layer.has(field))values.put(field,layer.get(field));
            result.put(values);
        }
        return result;
    }
    private static void sharedGroup(JSONObject app,JSONObject group,JSONArray rules,String pkg,Report report,
            java.util.function.Consumer<String> validator)throws JSONException{
        report.considered+=rules.length();
        try{
            if(hasTiming(app) || !layerKeys(app,true,true) || !layerKeys(group,false,true)
                    || rules.length()<1 || rules.length()>32 || report.rules.size()+rules.length()>Config.MAX_RULES)
                throw new IllegalArgumentException("共享组不在预算内");
            boolean linked=hasSharing(group,rules),dependent=hasPrerequisites(rules);
            JSONArray members=new JSONArray(),prerequisiteMembers=new JSONArray();List<JSONObject> definitions=new ArrayList<>();
            for(int i=0;i<rules.length();i++){
                JSONObject rule=rules.getJSONObject(i);definitions.add(rule);
                if(!ruleKeys(rule,true) || !supportedScheduling(app,group,rule) || !"click".equals(rule.has("action")?rule.get("action"):"click"))
                    throw new IllegalArgumentException("共享组含未实现条件");
                JSONObject member=new JSONObject().put("key",GkdOrder.integer(rule.get("key"))).put("timing",sharingTiming(group,rule));
                if(dependent){
                    Object preKeys=rule.has("preKeys")?rule.get("preKeys"):new JSONArray();
                    GkdPrerequisites.keys(preKeys); // Validate scalar/list source BEFORE canonicalization.
                    prerequisiteMembers.put(new JSONObject().put("key",rule.get("key")).put("preKeys",preKeys));
                }
                for(String field:new String[]{"actionCdKey","actionMaximumKey"}){
                    // Validate shadowed group keys too. No coercion or silently dropped conditions.
                    if(group.has(field))GkdOrder.integer(group.get(field));
                    if(rule.has(field))GkdOrder.integer(rule.get(field));
                    JSONObject owner=rule.has(field)?rule:group;
                    if(owner.has(field))member.put(field.equals("actionCdKey")?"cdKey":"countKey",owner.get(field));
                }
                members.put(member);
            }
            String scope=UUID.randomUUID().toString();List<Rule> converted=new ArrayList<>();
            for(JSONObject rule:definitions){
                GkdSpec compiled;
                if(linked){
                    JSONObject graph=new JSONObject().put("scope",scope).put("key",rule.get("key")).put("members",members);
                    // Keep historical v5/v8 sharing semantics independently of v13 prerequisites.
                    GkdSharing sharing;
                    try{sharing=new GkdSharing(graph);}catch(IllegalArgumentException legacyShape){graph.put("binding","source-order-v1");sharing=new GkdSharing(graph,true);}
                    JSONObject spec=compound(withoutLinks(rule),validator,app,withoutLinks(group),withoutLinks(rule)).json();
                    spec.remove("timing");spec.put("engine",sharing.sourceOrdered?"gkd-reference-v8":"gkd-reference-v5").put("sharing",sharing.json());
                    compiled=new GkdSpec(spec);
                }else compiled=compound(rule,validator,app,group,rule);
                compiled=activityScoped(versionCoded(versionNamed(queryScoped(ordered(compiled,group,rule),group,rule),group,rule),app,group,rule),app,group,rule);
                if(dependent){
                    JSONObject graph=new JSONObject().put("scope",scope).put("key",rule.get("key")).put("members",prerequisiteMembers);
                    compiled=new GkdSpec(new JSONObject().put("engine","gkd-reference-v13").put("base",compiled.json()).put("prerequisites",graph));
                }
                converted.add(new Rule("import-"+(report.rules.size()+converted.size()),pkg,"GKD 条件","",false,true,compiled));
            }
            if(linked){
                String versionSignature=converted.get(0).gkd.versionName==null?null:converted.get(0).gkd.versionName.signature;
                for(Rule member:converted)if(!Objects.equals(versionSignature,member.gkd.versionName==null?null:member.gkd.versionName.signature))
                    throw new IllegalArgumentException("共享组版本名称条件必须一致");
                String codeSignature=converted.get(0).gkd.versionCode==null?null:converted.get(0).gkd.versionCode.signature;
                for(Rule member:converted)if(!Objects.equals(codeSignature,member.gkd.versionCode==null?null:member.gkd.versionCode.signature))
                    throw new IllegalArgumentException("共享组版本代码条件必须一致");
                String activitySignature=converted.get(0).gkd.activityScope==null?null:converted.get(0).gkd.activityScope.signature;
                for(Rule member:converted)if(!Objects.equals(activitySignature,member.gkd.activityScope==null?null:member.gkd.activityScope.signature))
                    throw new IllegalArgumentException("共享组 Activity 条件必须一致");
            }
            report.rules.addAll(converted);
            report.packageRules.put(pkg,report.packageRules.getOrDefault(pkg,0)+converted.size());
        }catch(IllegalArgumentException|JSONException invalid){
            // Dependencies are imported atomically: never leave a borrower with its target omitted.
            for(int i=0;i<rules.length();i++)report.skip("共享组含悬空/重复/非法 key/重置差异/未实现条件或超预算，整组跳过");
        }
    }
    private static boolean keys(JSONObject o, String... allowed) {
        Set<String> set = new HashSet<>(Arrays.asList(allowed));
        Iterator<String> keys = o.keys(); while(keys.hasNext()) if(!set.contains(keys.next())) return false;
        return true;
    }
    private static void ltt(JSONArray list, Collection<String> installed, Report r) throws JSONException {
        Map<String,String> hashes = new HashMap<>(); Set<String> collision = new HashSet<>();
        for (String pkg : installed) {
            String key = Integer.toString(pkg.hashCode());
            if (hashes.containsKey(key) && !pkg.equals(hashes.get(key))) collision.add(key);
            hashes.put(key,pkg);
        }
        for(int i=0;i<list.length();i++) {
            JSONObject entry = list.getJSONObject(i); Iterator<String> it = entry.keys();
            while(it.hasNext()) {
                String hash=it.next();
                String pkg=Rule.validPackage(hash)?hash:collision.contains(hash)?null:hashes.get(hash);
                if(pkg==null) { r.skip("李跳跳包名哈希未解析或碰撞：不猜测包名"); continue; }
                Object raw=entry.get(hash);
                JSONObject app=raw instanceof JSONObject?(JSONObject)raw:new JSONObject((String)raw);
                if(!keys(app,"keywords_append","keywords","popup_rules")) { r.skip("李跳跳存在未支持的应用行为设置"); continue; }
                JSONArray pop=app.optJSONArray("popup_rules");
                if(pop!=null) for(int j=0;j<pop.length();j++) r.skip("李跳跳弹窗/条件动作尚不支持");
                for(String key: new String[]{"keywords", "keywords_append"}) {
                    JSONArray words=app.optJSONArray(key); if(words==null) continue;
                    for(int j=0;j<words.length();j++) {
                        String value=words.getString(j);
                        if(value.startsWith("=") && LABELS.contains(value.substring(1))) add(r,pkg,value.substring(1),false);
                        else r.skip("李跳跳仅接收 =精确跳过文字，不扩大包含/ID/组合匹配");
                    }
                }
            }
        }
    }
    private static void add(Report r,String pkg,String label,boolean textOnly) {
        if(r.rules.size()>=Config.MAX_RULES) throw new IllegalArgumentException("最多转换 "+Config.MAX_RULES+" 条");
        for(Rule old:r.rules) if(old.packageName.equals(pkg)&&old.label.equals(label)&&old.textOnly==textOnly) return;
        r.rules.add(new Rule("import-"+r.rules.size(),pkg,label,"",false,textOnly));
    }
}
