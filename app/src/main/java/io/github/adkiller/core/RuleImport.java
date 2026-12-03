package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import org.json.*;
import java.util.*;
import java.util.regex.*;

/** Deliberately small, fail-closed format adapter. Never evaluates a selector DSL or JavaScript. */
public final class RuleImport {
    public static final class Report {
        public final List<Rule> rules = new ArrayList<>();
        public final List<String> issues = new ArrayList<>();
        public int skipped;
        public String format;
        public Config nativeConfig;
        void skip(String reason) { skipped++; if (issues.size() < 25) issues.add(reason); }
    }
    private static final Pattern SELECTOR = Pattern.compile("\\[text=([\"'])([^\"'\\\\\\[\\]]{1,32})\\1\\]");
    private static final Set<String> LABELS = new HashSet<>(Arrays.asList("跳过", "跳过广告", "Skip", "Skip ad", "Skip Ad"));
    private RuleImport() {}
    public static Report parse(String input, Collection<String> installed) throws JSONException {
        Config.validateEnvelope(input);
        Report r = new Report();
        String data = input.trim();
        if (data.startsWith("[")) {
            r.format = "李跳跳 JSON（保守子集）";
            ltt(new JSONArray(data), installed, r);
        } else {
            JSONObject object = new JSONObject(data);
            if (object.has("enabledApps")) {
                r.format = "净启备份"; r.nativeConfig = Config.fromImport(data); return r;
            }
            if (!object.has("apps")) throw new IllegalArgumentException("未知规则格式");
            r.format = "GKD JSON（保守子集）";
            JSONArray apps = object.getJSONArray("apps");
            JSONArray global = object.optJSONArray("globalGroups");
            if (global != null) for (int i=0;i<global.length();i++) r.skip("全局规则：不转换为全应用点击");
            for (int i=0;i<apps.length();i++) {
                JSONObject app = apps.getJSONObject(i);
                String pkg = app.getString("id");
                JSONArray groups = app.getJSONArray("groups");
                for (int j=0;j<groups.length();j++) {
                    JSONObject group = groups.getJSONObject(j);
                    JSONArray rules = group.optJSONArray("rules");
                    if (rules == null) { r.skip("缺少规则数组"); continue; }
                    boolean safe = keys(app, "id", "name", "groups") && keys(group, "key", "name", "desc", "enable", "rules");
                    for (int k=0;k<rules.length();k++) {
                        Object raw = rules.get(k);
                        JSONObject rule = raw instanceof JSONObject ? (JSONObject)raw : new JSONObject().put("matches", raw);
                        if (!safe || !keys(rule, "key", "name", "desc", "enable", "matches", "action")
                                || !"click".equals(rule.optString("action", "click"))) {
                            r.skip("GKD 含活动/版本/链式/位置/时序或非 click 条件，整条跳过"); continue;
                        }
                        Object match = rule.opt("matches");
                        if (match instanceof JSONArray && ((JSONArray)match).length()==1) match=((JSONArray)match).get(0);
                        Matcher m = SELECTOR.matcher(match instanceof String ? (String)match : "");
                        if (!m.matches() || !LABELS.contains(m.group(2))) {
                            r.skip("GKD 仅接收单个 [text=精确跳过文字]，不降级复杂选择器"); continue;
                        }
                        add(r, pkg, m.group(2), true);
                    }
                }
            }
        }
        return r;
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
        if(r.rules.size()>=500) throw new IllegalArgumentException("最多转换 500 条");
        for(Rule old:r.rules) if(old.packageName.equals(pkg)&&old.label.equals(label)&&old.textOnly==textOnly) return;
        r.rules.add(new Rule("import-"+r.rules.size(),pkg,label,"",false,textOnly));
    }
}
