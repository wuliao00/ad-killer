package io.github.adkiller.data;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Private preferences only. No node text, resource ID or screenshots in logs. */
public final class Store {
    private final SharedPreferences prefs;
    public Store(Context context) { prefs = context.getSharedPreferences("local", Context.MODE_PRIVATE); }

    public Config load() {
        try {
            java.util.Map<String, ?> snapshot = prefs.getAll();
            Config config = Config.fromJson((String) snapshot.get("config"));
            Object revision = snapshot.get("configVersion");
            config.localRevision = revision instanceof Long ? (Long) revision : 0;
            return config;
        } catch (Exception invalid) { return new Config(); }
    }

    public void save(Config config) {
        try {
            String json=config.toJson().toString();
            if(json.length()>Config.MAX_JSON_CHARS)throw new IllegalArgumentException("配置超过本地容量预算，未保存");
            prefs.edit().putString("config", json).putLong("configVersion", System.nanoTime()).apply();
        }
        catch (Exception invalid) { throw new IllegalArgumentException("配置无效", invalid); }
    }

    public String engineStatus() { return prefs.getString("engineStatus", "尚未启动"); }
    public void engineStatus(String status) { prefs.edit().putString("engineStatus", status).apply(); }
    public void refreshStatus() { prefs.edit().putLong("notificationRefresh", System.nanoTime()).apply(); }
    public void setMaster(boolean enabled) { Config c = load(); c.master = enabled; save(c); }
    // v2 consent cannot silently authorize the newly disclosed explicit-ad-close region.
    public boolean consented() { return Boolean.TRUE.equals(prefs.getAll().get("consent_v3")); }
    public void consent() { prefs.edit().putBoolean("consent_v3", true).apply(); }
    public int total() { return prefs.getInt("confirmedTotal", 0); }
    public int today() {
        return day().equals(prefs.getString("confirmedDay", "")) ? prefs.getInt("confirmedToday", 0) : 0;
    }
    private String day() { return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()); }

    public void record(String pkg, boolean success) {
        SharedPreferences.Editor edit = prefs.edit();
        if (success) edit.putInt("confirmedTotal", total() + 1).putInt("confirmedToday", today() + 1).putString("confirmedDay", day());
        if (load().logging) {
            JSONArray next = new JSONArray();
            try {
                next.put(new JSONObject().put("time", System.currentTimeMillis()).put("package", pkg).put("success", success).put("verification", "two-absence-v1"));
                JSONArray old = new JSONArray(prefs.getString("events", "[]"));
                for (int i = 0; i < Math.min(99, old.length()); i++) next.put(old.get(i));
            } catch (Exception ignored) { /* A corrupt log is discarded, never acted upon. */ }
            edit.putString("events", next.toString());
        }
        edit.apply();
    }

    public io.github.adkiller.core.HistoryLog.Result events() {
        Object source=prefs.getAll().get("events");
        // Wrong private-preference types are unreadable, not an empty/successful history.
        return io.github.adkiller.core.HistoryLog.read(source==null?null:source instanceof String?(String)source:"invalid");
    }

    public void clearHistory() { prefs.edit().remove("events").remove("total").remove("today").remove("day").remove("confirmedTotal").remove("confirmedToday").remove("confirmedDay").apply(); }
    public void reset() { prefs.edit().clear().apply(); }
}
