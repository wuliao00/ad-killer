package io.github.adkiller.data;

import io.github.adkiller.core.Rule;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class Config {
    /** Single cap for imported, learned and saved rules. Private config bytes stay capped separately (262144 UTF-16 units). */
    public static final int MAX_RULES = 2000;
    public static final int MAX_JSON_CHARS = 256 * 1024;
    /** Private in-memory revision, never accepted from or written to rule files. */
    public long localRevision;
    public boolean master;
    /** Local confirmation of an app-selection snapshot, NOT a runtime all-packages permission. */
    public boolean bulkScopeConfirmed;
    public boolean privileged;
    public boolean biliPause;
    public boolean manualExit;
    public final Set<String> videoApps = new HashSet<>();
    public final Set<String> advancedApps = new HashSet<>();
    public boolean builtin = true;
    public boolean logging = false;
    /** Explicit user opt-in for non-click GKD actions and centre gestures. Never set by external files. */
    public boolean fullSemantics = false;
    public final Set<String> enabledApps = new HashSet<>();
    public final Set<String> whitelist = new HashSet<>();
    public final List<Rule> rules = new ArrayList<>();

    public JSONObject toJson() throws JSONException {
        JSONObject json = new JSONObject().put("version", rules.stream().anyMatch(r -> r.gkd != null) ? 2 : 1).put("master", master)
                .put("manualExit", manualExit).put("biliPause", biliPause).put("privileged", privileged).put("builtin", builtin).put("logging", logging).put("fullSemantics", fullSemantics).put("bulkScopeConfirmed", bulkScopeConfirmed);
        json.put("videoApps", new JSONArray(videoApps.stream().sorted().toArray()));
        json.put("advancedApps", new JSONArray(advancedApps.stream().sorted().toArray()));
        json.put("enabledApps", new JSONArray(enabledApps.stream().sorted().toArray()));
        json.put("whitelist", new JSONArray(whitelist.stream().sorted().toArray()));
        JSONArray list = new JSONArray();
        for (Rule r : rules) list.put(new JSONObject().put("id", r.id).put("package", r.packageName)
                .put("label", r.label).put("viewId", r.viewId).put("enabled", r.enabled).put("textOnly", r.textOnly).put("gkd", r.gkd == null ? JSONObject.NULL : r.gkd.json()));
        return json.put("rules", list);
    }

    public static Config fromJson(String input) throws JSONException {
        validateEnvelope(input);
        JSONObject json = new JSONObject(input);
        Object schema=json.get("version");
        if (!Integer.valueOf(1).equals(schema) && !Integer.valueOf(2).equals(schema)) throw new IllegalArgumentException("不支持的规则文件版本");
        Config result = new Config();
        result.manualExit = json.has("manualExit") && bool(json, "manualExit");
        result.biliPause = json.has("biliPause") && bool(json, "biliPause");
        result.privileged = json.has("privileged") && bool(json, "privileged");
        result.master = json.has("master") && bool(json, "master");
        result.bulkScopeConfirmed = json.has("bulkScopeConfirmed") && bool(json,"bulkScopeConfirmed");
        result.builtin = bool(json, "builtin");
        result.logging = json.has("logging") && bool(json, "logging");
        result.fullSemantics = json.has("fullSemantics") && bool(json, "fullSemantics");
        if (json.has("videoApps")) readPackages(json.getJSONArray("videoApps"), result.videoApps);
        if (json.has("advancedApps")) readPackages(json.getJSONArray("advancedApps"), result.advancedApps);
        readPackages(json.getJSONArray("enabledApps"), result.enabledApps);
        readPackages(json.getJSONArray("whitelist"), result.whitelist);
        JSONArray rules = json.getJSONArray("rules");
        if (rules.length() > MAX_RULES) throw new IllegalArgumentException("最多导入 "+MAX_RULES+" 条规则");
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < rules.length(); i++) {
            JSONObject item = rules.getJSONObject(i);
            Rule r = new Rule(string(item, "id"), string(item, "package"), string(item, "label"),
                    string(item, "viewId"), bool(item, "enabled"), item.has("textOnly") && bool(item, "textOnly"), item.isNull("gkd") ? null : new io.github.adkiller.core.GkdSpec(item.getJSONObject("gkd")));
            if (r.gkd != null && !Integer.valueOf(2).equals(schema)) throw new IllegalArgumentException("结构化规则需要 v2 配置，不能降级条件");
            if (!ids.add(r.id)) throw new IllegalArgumentException("规则 ID 重复");
            result.rules.add(r);
        }
        return result;
    }

    /** External files never get to activate automation or turn on logging. */
    public static Config fromImport(String input) throws JSONException {
        Config config = fromJson(input);
        config.master = false;
        config.bulkScopeConfirmed = false;
        config.privileged = false;
        config.manualExit = false;
        config.biliPause = false;
        config.videoApps.clear();
        config.advancedApps.clear();
        config.logging = false;
        config.fullSemantics = false;
        return config;
    }

    private static boolean bool(JSONObject object, String key) throws JSONException {
        Object value = object.get(key);
        if (!(value instanceof Boolean)) throw new IllegalArgumentException(key + " 必须是布尔值");
        return (Boolean) value;
    }

    private static String string(JSONObject object, String key) throws JSONException {
        Object value = object.get(key);
        if (!(value instanceof String)) throw new IllegalArgumentException(key + " 必须是字符串");
        return (String) value;
    }

    // Android's JSON parser has no configurable nesting limit. Reject excessive nesting first.
    public static void validateEnvelope(String input) {
        if (input == null || input.length() > MAX_JSON_CHARS) throw new IllegalArgumentException("配置文件过大");
        int depth = 0;
        boolean quoted = false, escaped = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (quoted) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') quoted = false;
            } else if (c == '"') quoted = true;
            else if (c == '{' || c == '[') {
                if (++depth > 24) throw new IllegalArgumentException("配置嵌套过深");
            } else if (c == '}' || c == ']') {
                if (--depth < 0) throw new IllegalArgumentException("JSON 结构无效");
            }
        }
        if (quoted || depth != 0) throw new IllegalArgumentException("JSON 结构不完整");
    }

    private static void readPackages(JSONArray values, Set<String> target) throws JSONException {
        if (values.length() > 1000) throw new IllegalArgumentException("应用列表过长");
        for (int i = 0; i < values.length(); i++) {
            Object raw = values.get(i);
            if (!(raw instanceof String)) throw new IllegalArgumentException("包名必须是字符串");
            String pkg = (String) raw;
            if (!Rule.validPackage(pkg)) throw new IllegalArgumentException("包名无效：" + pkg);
            if (!target.add(pkg)) throw new IllegalArgumentException("应用列表包含重复包名");
        }
    }
}
