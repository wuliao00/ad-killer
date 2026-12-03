package io.github.adkiller.ui;

import android.Manifest;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import io.github.adkiller.core.Rule;
import io.github.adkiller.data.Config;
import io.github.adkiller.data.Store;
import io.github.adkiller.service.AdAccessibilityService;
import io.github.adkiller.service.EngineHostService;
import rikka.shizuku.Shizuku;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native, offline UI. No WebView, analytics SDK, ad SDK or account. */
public final class MainActivity extends Activity {
    private static final int BG = 0xFFF5F6F2, INK = 0xFF1E3029, MUTED = 0xFF748078;
    private static final int GREEN = 0xFF176D59, PALE = 0xFFE7EEE5, LINE = 0xFFE3E7DF, WHITE = Color.WHITE;
    private static final int IMPORT = 100, EXPORT = 101;
    private Store store;
    private LinearLayout shell, content, nav, appRows;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<AppEntry> apps = new ArrayList<>();
    private boolean appsLoaded;
    private int page;
    private String appFilter = "";
    private boolean shizukuListeners;
    private boolean pendingPrivileged;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener statusListener = (prefs, key) -> {
        if ("config".equals(key) || "engineStatus".equals(key)) main.post(() -> {
            if (!isDestroyed() && (page == 0 || page == 3)) render();
        });
    };
    private final Shizuku.OnBinderReceivedListener binderReceived = () -> refreshSettings();
    private final Shizuku.OnBinderDeadListener binderDead = () -> refreshSettings();
    private final Shizuku.OnRequestPermissionResultListener permissionResult = (code, result) -> {
        if (code == 50) {
            toast(result == PackageManager.PERMISSION_GRANTED ? "Shizuku 已授权" : "未授权，未开启特权模式");
            if (pendingPrivileged && result == PackageManager.PERMISSION_GRANTED) selectEngine(true);
            pendingPrivileged = false;
            refreshSettings();
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        store = new Store(this);
        getSharedPreferences("local", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(statusListener);
        if (state != null) page = state.getInt("page", 0);
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceived);
            Shizuku.addBinderDeadListener(binderDead);
            Shizuku.addRequestPermissionResultListener(permissionResult);
            shizukuListeners = true;
        } catch (RuntimeException ignored) { /* Optional bridge may be unavailable on this device. */ }
        loadApps();
    }

    @Override protected void onResume() {
        super.onResume();
        if (store.load().master && store.load().privileged && !EngineHostService.started) {
            store.setMaster(false);
            store.engineStatus("已暂停 · 请手动开启特权后台服务");
        }
        store.refreshStatus(); render();
    }
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == 30) store.refreshStatus();
    }
    @Override protected void onSaveInstanceState(Bundle state) { super.onSaveInstanceState(state); state.putInt("page", page); }
    @Override protected void onDestroy() {
        getSharedPreferences("local", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(statusListener);
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
        if (shizukuListeners) {
            Shizuku.removeBinderReceivedListener(binderReceived);
            Shizuku.removeBinderDeadListener(binderDead);
            Shizuku.removeRequestPermissionResultListener(permissionResult);
        }
        super.onDestroy();
    }

    private void refreshSettings() { main.post(() -> { if (!isDestroyed() && page == 3) render(); }); }

    private void render() {
        if (isDestroyed()) return;
        shell = column();
        shell.setBackgroundColor(BG);
        shell.setFitsSystemWindows(true);
        setContentView(shell);
        // Target 35 uses edge-to-edge: explicitly apply system bar insets on every supported API.
        shell.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        shell.requestApplyInsets();
        LinearLayout header = row();
        header.setPadding(dp(24), dp(20), dp(24), dp(12));
        TextView mark = text("净", 20, WHITE, true);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(round(GREEN, 13));
        header.addView(mark, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout brand = column();
        brand.setPadding(dp(12), 0, 0, 0);
        brand.addView(text("净启", 22, INK, true));
        brand.addView(text("少一点打扰，多一点专注", 11, MUTED, false));
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        TextView badge = text("本地 · 无 VPN", 11, GREEN, true);
        badge.setPadding(dp(10), dp(7), dp(10), dp(7));
        badge.setBackground(round(PALE, 20));
        header.addView(badge);
        shell.addView(header);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        content = column();
        content.setPadding(dp(22), dp(12), dp(22), dp(24));
        scroll.addView(content);
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (page == 0) home(); else if (page == 1) applicationPage(); else if (page == 2) rulesPage(); else settingsPage();
        nav = row();
        nav.setPadding(dp(12), dp(8), dp(12), dp(10));
        nav.setBackgroundColor(WHITE);
        String[] labels = {"概览", "应用", "规则", "设置"};
        String[] glyphs = {"◈", "▦", "≡", "⚙"};
        for (int i = 0; i < labels.length; i++) {
            int target = i;
            LinearLayout tab = column();
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(0, dp(7), 0, dp(7));
            if (page == i) tab.setBackground(round(PALE, 16));
            TextView icon = text(glyphs[i], 23, page == i ? GREEN : MUTED, true);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            tab.addView(icon);
            tab.addView(text(labels[i], 11, page == i ? GREEN : MUTED, page == i));
            tab.setContentDescription(labels[i] + (page == i ? "，当前页" : ""));
            tab.setOnClickListener(v -> { page = target; render(); });
            nav.addView(tab, new LinearLayout.LayoutParams(0, dp(64), 1));
        }
        shell.addView(nav);
    }

    private void home() {
        Config config = store.load();
        heading("把清净，还给每一次打开", "DASHBOARD  /  运行概览");
        boolean authorized = config.privileged ? shizukuAuthorized() : accessibilityEnabled();
        boolean active = config.master && authorized && store.consented()
                && (!config.privileged || EngineHostService.running);
        LinearLayout hero = column();
        hero.setPadding(dp(22), dp(22), dp(22), dp(22));
        hero.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF174D40, 0xFF237960}));
        ((GradientDrawable) hero.getBackground()).setCornerRadius(dp(24));
        TextView eyebrow = text(active ? "●  安全跳过 · 已就绪" : "○  安全跳过 · " + (config.master ? "等待授权" : "已暂停"), 12, 0xFFD2E4D7, true);
        hero.addView(eyebrow);
        LinearLayout control = row();
        TextView title = text(active ? "让广告，轻轻跳过。" : "少等几秒，\n自在开启。", 28, WHITE, true);
        title.setLineSpacing(dp(3), 1);
        control.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Switch toggle = new Switch(this);
        toggle.setContentDescription("安全跳过总开关");
        toggle.setChecked(config.master);
        toggle.setMinHeight(dp(56));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (!checked) { store.setMaster(false); render(); }
            else {
                toggle.setOnCheckedChangeListener(null);
                toggle.setChecked(false);
                render();
                enableMaster();
            }
        });
        control.addView(toggle);
        marginAdd(hero, control, 18);
        marginAdd(hero, text("不接管网络，不打扰正常操作。\n只在已选应用的启动短窗口内，尝试点击明确的跳过按钮。", 12, 0xFFD2E4D7, false), 16);
        content.addView(hero);
        LinearLayout stats = row();
        stats.addView(stat(String.valueOf(store.today()), "今日操作"), weighted(0, 1));
        LinearLayout.LayoutParams statGap = weighted(0, 1); statGap.leftMargin = dp(10);
        stats.addView(stat(String.valueOf(effectiveCount(config)), "已选应用"), statGap);
        LinearLayout.LayoutParams statGap2 = weighted(0, 1); statGap2.leftMargin = dp(10);
        stats.addView(stat(String.valueOf(config.whitelist.size()), "白名单"), statGap2);
        marginAdd(content, stats, 14);
        section("开启前的三件小事", "只授权必要能力");
        LinearLayout steps = card();
        if (config.privileged) action(steps, "01", "Shizuku 特权引擎（实验）", store.engineStatus(), "管理", this::shizukuDialog);
        else action(steps, "01", "无障碍引擎", authorized ? "已授权 · 也可在设置选择 Shizuku 特权模式" : "未授权 · 或在设置选择 Shizuku 模式", "管理", this::showConsent);
        divider(steps);
        action(steps, "02", "选择生效应用", effectiveCount(config) + " 个应用已选 · 新应用默认不处理", "选择", () -> { page = 1; render(); });
        divider(steps);
        action(steps, "03", "防误触保护", "精确匹配 / 右上小控件 / 每次前台最多一次", "查看", this::safetyDialog);
        content.addView(steps);
        section("为隐私，少做一点", "PRIVACY FIRST");
        LinearLayout privacy = card();
        privacy.addView(text("离线运行，数据只在你的设备", 15, INK, true));
        marginAdd(privacy, text("没有账号、追踪或云端规则。白名单优先于任何规则，随时一键暂停。", 12, MUTED, false), 8);
        content.addView(privacy);
        footnote("操作次数仅表示系统接受了点击请求，不保证广告已消失。\n本工具不是网络广告拦截器，无法移除信息流与视频内嵌广告。");
    }

    private int effectiveCount(Config c) { HashSet<String> enabled = new HashSet<>(c.enabledApps); enabled.removeAll(c.whitelist); return enabled.size(); }

    private void enableMaster() {
        if (!store.consented()) { consentDialog(this::enableMaster); return; }
        if (store.load().privileged && !shizukuAuthorized()) { shizukuDialog(); return; }
        if (!store.load().privileged && !accessibilityEnabled()) {
            new AlertDialog.Builder(this).setTitle("还需要无障碍授权")
                    .setMessage("请在系统设置中找到“净启 · 安全跳过”并开启，然后返回这里手动打开总开关。不会自动启用。")
                    .setNegativeButton("暂不", null).setPositiveButton("前往设置", (d, w) -> accessibilitySettings()).show();
            return;
        }
        if (effectiveCount(store.load()) == 0) { toast("请先选择至少一个生效应用"); page = 1; render(); return; }
        store.setMaster(true);
        if (store.load().privileged) {
            try { EngineHostService.start(this); }
            catch (RuntimeException unavailable) { store.setMaster(false); toast("无法启动前台服务，已暂停"); }
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 30);
        }
        render();
    }

    private void showConsent() {
        if (store.consented()) accessibilitySettings(); else consentDialog(this::accessibilitySettings);
    }

    private void consentDialog(Runnable next) {
        new AlertDialog.Builder(this).setTitle("请先了解界面自动操作权限")
                .setMessage("用途：通过无障碍服务或你自愿授权的 Shizuku UI Automation，在你选择的应用进入前台后的 10 秒内，读取当前界面控件的文字、ID 与位置，并尝试点击明确的跳过按钮。\n\n能力：无障碍与 Shizuku 特权模式可以读取屏幕并操作界面，属于敏感授权。特权模式不需开启普通无障碍，但可能与其他 UI 自动化工具冲突，采用通知前台服务常驻。请只安装可信构建。\n\n保护：本应用不联网、不截屏、不保存界面文字；不读取密码或输入框。默认不记录历史；开启后仅保存最多 100 条包名、时间与点击结果。\n\n你可以关闭总开关、使用通知/快捷设置暂停，或在系统撤销权限。白名单优先。无障碍并不保证支持所有应用。")
                .setNegativeButton("不同意", (d, w) -> { store.setMaster(false); render(); })
                .setPositiveButton("了解并同意", (d, w) -> { store.consent(); next.run(); }).show();
    }

    private void accessibilitySettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            intent.putExtra(":settings:fragment_args_key", new ComponentName(this, AdAccessibilityService.class).flattenToString());
            startActivity(intent);
        } catch (RuntimeException error) { toast("无法打开，请手动进入系统设置 → 无障碍 → 净启"); }
    }

    private boolean accessibilityEnabled() {
        AccessibilityManager manager = getSystemService(AccessibilityManager.class);
        for (AccessibilityServiceInfo info : manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            if (info.getResolveInfo() != null && getPackageName().equals(info.getResolveInfo().serviceInfo.packageName)
                    && AdAccessibilityService.class.getName().equals(info.getResolveInfo().serviceInfo.name)) return true;
        }
        return false;
    }

    private void applicationPage() {
        heading("由你决定，在哪里生效", "APPLICATIONS  /  应用管理");
        LinearLayout intro = card();
        intro.addView(text("默认不处理任何应用", 15, GREEN, true));
        marginAdd(intro, text("点击应用设置为「启用跳过」或「白名单」。白名单无条件优先；银行、支付与验证码页面不建议启用。", 12, MUTED, false), 8);
        content.addView(intro);
        EditText search = input("搜索应用名称或包名", appFilter);
        search.setSingleLine(true);
        marginAdd(content, search, 16);
        TextView manual = button("＋  手动添加应用包名", false, this::manualPackage);
        marginAdd(content, manual, 12);
        appRows = column();
        marginAdd(content, appRows, 14);
        fillApps();
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { appFilter = s.toString(); fillApps(); }
            @Override public void afterTextChanged(Editable e) {}
        });
        footnote("只查询带启动入口的应用，不申请“查询所有应用”权限。\n系统列表中未出现的应用可通过完整包名手动添加。");
    }

    private void loadApps() {
        worker.execute(() -> {
            List<AppEntry> loaded = new ArrayList<>();
            try {
                Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                HashSet<String> seen = new HashSet<>();
                for (ResolveInfo info : getPackageManager().queryIntentActivities(launcher, 0)) {
                    String pkg = info.activityInfo.packageName;
                    if (!pkg.equals(getPackageName()) && seen.add(pkg)) loaded.add(new AppEntry(info.loadLabel(getPackageManager()).toString(), pkg));
                }
                loaded.sort(Comparator.comparing(a -> a.label, java.text.Collator.getInstance(Locale.CHINA)));
            } catch (RuntimeException ignored) { /* Manual package entry remains available. */ }
            main.post(() -> {
                if (isDestroyed()) return;
                apps.clear(); apps.addAll(loaded); appsLoaded = true;
                if (page == 1) fillApps();
            });
        });
    }

    private void fillApps() {
        if (appRows == null || page != 1) return;
        appRows.removeAllViews();
        Config c = store.load();
        List<AppEntry> visible = new ArrayList<>(apps);
        HashSet<String> seen = new HashSet<>();
        for (AppEntry app : visible) seen.add(app.pkg);
        HashSet<String> configured = new HashSet<>(c.enabledApps); configured.addAll(c.whitelist);
        for (String pkg : configured) if (seen.add(pkg)) visible.add(0, new AppEntry(pkg, pkg));
        String filter = appFilter.toLowerCase(Locale.ROOT);
        int count = 0;
        for (AppEntry app : visible) {
            if (!app.label.toLowerCase(Locale.ROOT).contains(filter) && !app.pkg.toLowerCase(Locale.ROOT).contains(filter)) continue;
            LinearLayout item = card();
            LinearLayout row = row();
            TextView avatar = text(app.label.substring(0, 1).toUpperCase(Locale.ROOT), 18, GREEN, true);
            avatar.setBackground(round(PALE, 12)); avatar.setGravity(Gravity.CENTER);
            row.addView(avatar, new LinearLayout.LayoutParams(dp(42), dp(42)));
            LinearLayout names = column(); names.setPadding(dp(12), 0, dp(6), 0);
            names.addView(text(app.label, 14, INK, true));
            TextView pkg = text(app.pkg, 10, MUTED, false); pkg.setMaxLines(2); names.addView(pkg);
            row.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
            String status = c.whitelist.contains(app.pkg) ? "白名单" : c.enabledApps.contains(app.pkg) ? "已启用" : "未启用";
            TextView state = text(status + "  ›", 12, c.enabledApps.contains(app.pkg) && !c.whitelist.contains(app.pkg) ? GREEN : MUTED, true);
            row.addView(state);
            item.addView(row);
            item.setOnClickListener(v -> packageDialog(app.pkg, app.label));
            item.setContentDescription(app.label + "，" + status + "，点按设置");
            marginAdd(appRows, item, 8);
            count++;
        }
        if (count == 0) {
            LinearLayout empty = card();
            empty.addView(text(appsLoaded ? "没有找到应用" : "正在读取本机应用…", 15, INK, true));
            marginAdd(empty, text("可搜索其他名称，或手动输入完整包名。", 12, MUTED, false), 8);
            appRows.addView(empty);
        }
    }

    private void packageDialog(String pkg, String label) {
        Config c = store.load();
        int selected = c.whitelist.contains(pkg) ? 2 : c.enabledApps.contains(pkg) ? 1 : 0;
        new AlertDialog.Builder(this).setTitle(label).setSingleChoiceItems(new String[]{"不处理（默认）", "启用跳过 · 受防误触限制", "白名单 · 任何规则都不执行"}, selected, (dialog, which) -> {
            Config latest = store.load(); latest.enabledApps.remove(pkg); latest.whitelist.remove(pkg);
            if (which == 1) latest.enabledApps.add(pkg);
            if (which == 2) latest.whitelist.add(pkg);
            store.save(latest); dialog.dismiss(); fillApps();
        }).setNegativeButton("取消", null).show();
    }

    private void manualPackage() {
        EditText value = input("例如 com.example.reader", "");
        LinearLayout form = column(); form.setPadding(dp(24), dp(12), dp(24), 0); form.addView(value);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("手动添加应用").setView(form)
                .setNegativeButton("取消", null).setPositiveButton("继续", null).create();
        dialog.setOnShowListener(v -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            String pkg = value.getText().toString().trim();
            if (!Rule.validPackage(pkg)) { value.setError("请输入完整包名，不能使用通配符"); return; }
            dialog.dismiss(); packageDialog(pkg, pkg);
        }));
        dialog.show();
    }

    private void rulesPage() {
        Config c = store.load();
        heading("规则透明，操作才安心", "LOCAL RULES  /  规则工作台");
        LinearLayout builtin = card();
        toggleRow(builtin, "保守内置规则", "精确识别“跳过”“跳过广告”“Skip ad”及倒计时", c.builtin, checked -> {
            Config latest = store.load(); latest.builtin = checked; store.save(latest);
        });
        divider(builtin);
        builtin.addView(text("仅限右上方小型可点击控件；应用进入前台 10 秒内，每次最多尝试一次。内置规则同样需要你先选择应用。", 12, MUTED, false));
        content.addView(builtin);
        LinearLayout tools = row();
        tools.addView(button("＋ 新建规则", true, () -> ruleEditor(null)), weighted(0, 1));
        LinearLayout.LayoutParams gap = weighted(0, 1); gap.leftMargin = dp(10);
        tools.addView(button("导入 / 导出", false, this::transferDialog), gap);
        marginAdd(content, tools, 14);
        section("我的规则", c.rules.size() + " 条 · 仅本地");
        if (c.rules.isEmpty()) {
            LinearLayout empty = card();
            TextView symbol = text("≡", 38, GREEN, false); symbol.setGravity(Gravity.CENTER);
            empty.addView(symbol);
            TextView title = text("从一条明确的规则开始", 16, INK, true); title.setGravity(Gravity.CENTER); empty.addView(title);
            TextView hint = text("指定应用、精确文字，可选控件 ID。\n不支持脚本、坐标点击或全局通配符。", 12, MUTED, false); hint.setGravity(Gravity.CENTER);
            marginAdd(empty, hint, 10); content.addView(empty);
        }
        for (Rule rule : c.rules) {
            LinearLayout item = card();
            toggleRow(item, rule.label, rule.packageName, rule.enabled, checked -> {
                Config latest = store.load();
                for (int i = 0; i < latest.rules.size(); i++) if (latest.rules.get(i).id.equals(rule.id)) {
                    latest.rules.set(i, new Rule(rule.id, rule.packageName, rule.label, rule.viewId, checked)); break;
                }
                store.save(latest);
            });
            if (!rule.viewId.isEmpty()) marginAdd(item, text(rule.viewId, 10, MUTED, false), 6);
            marginAdd(item, button("编辑 / 删除", false, () -> ruleEditor(rule)), 10);
            marginAdd(content, item, 10);
        }
        footnote("自定义文字是完全相等匹配（去除首尾空格）。填写控件 ID 后需同时匹配 ID 和文字；所有规则均受白名单和安全区域限制。关闭单条自定义规则不会关闭独立的内置规则。");
    }

    private void ruleEditor(Rule original) {
        LinearLayout form = column(); form.setPadding(dp(24), dp(10), dp(24), dp(8));
        EditText pkg = input("应用包名，例如 com.example.reader", original == null ? "" : original.packageName);
        EditText label = input("精确按钮文字，例如 跳过广告", original == null ? "" : original.label);
        EditText id = input("可选：应用包名:id/skip", original == null ? "" : original.viewId);
        form.addView(text("应用包名", 12, MUTED, true)); marginAdd(form, pkg, 6);
        marginAdd(form, text("完整按钮文字（必须）", 12, MUTED, true), 14); marginAdd(form, label, 6);
        marginAdd(form, text("控件资源 ID（可留空）", 12, MUTED, true), 14); marginAdd(form, id, 6);
        marginAdd(form, text("规则不会自动启用对应应用。请先在“应用”页选择；不支持付款、安装或授权类操作。", 12, MUTED, false), 14);
        ScrollView scroll = new ScrollView(this); scroll.addView(form);
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(original == null ? "新建本地规则" : "编辑规则")
                .setView(scroll).setNegativeButton("取消", null).setPositiveButton("保存", null);
        if (original != null) builder.setNeutralButton("删除", (d, w) -> {
            new AlertDialog.Builder(this).setTitle("删除这条规则？").setMessage(original.label + "\n" + original.packageName)
                    .setNegativeButton("取消", null).setPositiveButton("删除", (confirm, which) -> {
                        Config c = store.load(); c.rules.removeIf(r -> r.id.equals(original.id)); store.save(c); render();
                    }).show();
        });
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(v -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            try {
                Rule result = new Rule(original == null ? UUID.randomUUID().toString() : original.id,
                        pkg.getText().toString().trim(), label.getText().toString().trim(), id.getText().toString().trim(), original == null || original.enabled);
                Config c = store.load();
                if (original != null) c.rules.removeIf(r -> r.id.equals(original.id));
                if (c.rules.size() >= 500) throw new IllegalArgumentException("最多 500 条规则");
                c.rules.add(result); store.save(c); dialog.dismiss(); render();
            } catch (IllegalArgumentException e) { toast(e.getMessage()); }
        }));
        dialog.show();
    }

    private void settingsPage() {
        Config c = store.load();
        heading("掌控权限，也掌控边界", "PREFERENCES  /  设置与隐私");
        LinearLayout permissions = card();
        action(permissions, "A", "无障碍服务", accessibilityEnabled() ? "已授权 · 基础跳过使用此能力" : "未授权 · 必须由你手动开启", "管理", this::showConsent);
        divider(permissions);
        action(permissions, "S", "Shizuku 特权引擎（实验）", shizukuStatus(), "查看", this::shizukuDialog);
        content.addView(permissions);
        section("隐私与数据", "不出设备");
        LinearLayout privacy = card();
        toggleRow(privacy, "保存本地操作记录", "默认关闭 · 最多 100 条包名、时间和操作结果", c.logging, checked -> {
            Config latest = store.load(); latest.logging = checked; store.save(latest);
        });
        divider(privacy);
        action(privacy, "≡", "查看操作记录", "不包含页面文字、图片或输入内容", "查看", this::historyDialog);
        divider(privacy);
        action(privacy, "↺", "清除记录与统计", "关闭记录不会自动清除已有记录", "清除", () -> new AlertDialog.Builder(this)
                .setTitle("清除本地记录与统计？").setMessage("不删除应用选择和规则，清除后无法恢复。")
                .setNegativeButton("取消", null).setPositiveButton("清除", (d, w) -> { store.clearHistory(); toast("已清除"); render(); }).show());
        content.addView(privacy);
        section("安全与说明", "透明，可撤回");
        LinearLayout about = card();
        action(about, "✓", "防误触说明", "宁可不点击，也不猜测", "阅读", this::safetyDialog);
        divider(about);
        action(about, "i", "隐私与能力边界", "无联网权限 · 无 VPN · 无远程规则", "阅读", this::privacyDialog);
        divider(about);
        action(about, "↓", "规则备份", "使用系统文件选择器，本地 JSON 文件", "管理", this::transferDialog);
        divider(about);
        action(about, "×", "停用并重置", "暂停操作，清除规则、记录与授权同意", "重置", this::resetDialog);
        content.addView(about);
        footnote("净启 0.2.0-beta.1 · 原生 Android / 本地优先\n未复制李跳跳或 GKD 的代码与规则，不是其官方或衍生发行版。");
    }

    private String shizukuStatus() {
        try {
            if (!Shizuku.pingBinder()) return "服务未运行 · 不影响基础功能";
            if (Shizuku.isPreV11()) return "Shizuku 版本过旧，请更新";
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ? "已授权 · " + (store.load().privileged ? store.engineStatus() : "可选择特权引擎") : "服务运行中 · 尚未授权";
        } catch (RuntimeException unavailable) { return "服务不可用 · 不影响基础功能"; }
    }

    private boolean shizukuAuthorized() {
        try { return Shizuku.pingBinder() && !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED; }
        catch (RuntimeException unavailable) { return false; }
    }

    private void selectEngine(boolean privileged) {
        Config config = store.load(); config.master = false; config.privileged = privileged;
        store.save(config);
        stopService(new Intent(this, EngineHostService.class));
        store.engineStatus("已选择特权引擎 · 尚未开启");
        toast("已选择" + (privileged ? "特权" : "无障碍") + "引擎并暂停，请在概览手动开启");
        render();
    }

    private void shizukuDialog() {
        new AlertDialog.Builder(this).setTitle("Shizuku 特权引擎 · 实验性")
                .setMessage(shizukuStatus() + "\n\n授权后可在 shell/root 进程通过系统 UI Automation 查找和点击真实跳过控件，不需开启普通无障碍服务。沿用相同白名单、精确文字、区域与单次操作限制，不执行 shell 命令或坐标点击。\n\n仅主用户支持。与其他 UI 自动化工具可能冲突；连接失败会暂停，不静默切换引擎。使用保留其他无障碍服务的连接标志。\n\n后台使用可见通知前台服务，不轮询保活、不持有唤醒锁，不保证厂商系统永不杀进程。节电效果需要真机测量，不能保证一定优于无障碍。切换引擎后须手动开启总开关。")
                .setNegativeButton("取消", null).setNeutralButton("使用无障碍", (d, w) -> selectEngine(false))
                .setPositiveButton("授权并选择特权", (d, w) -> {
                    try {
                        if (!Shizuku.pingBinder() || Shizuku.isPreV11()) { toast("请先在 Shizuku 中启动并更新服务"); return; }
                        if (shizukuAuthorized()) { selectEngine(true); return; }
                        pendingPrivileged = true;
                        Shizuku.requestPermission(50);
                    } catch (RuntimeException error) { pendingPrivileged = false; toast("Shizuku 不可用，请检查服务状态"); }
                }).show();
    }

    private void safetyDialog() {
        new AlertDialog.Builder(this).setTitle("宁可漏跳，不冒险误触")
                .setMessage("1. 总开关默认关闭，应用必须单独启用，白名单始终优先。\n\n2. 仅在应用进入前台后的 10 秒内生效；同一前台会话最多尝试一次，失败也不重试。连续两次尝试至少间隔 1.5 秒。\n\n3. 仅匹配可见、可用、非输入框的小控件，完整落在窗口右上区域（右侧 45%、顶部 40%）。面积不超过窗口的 6%。\n\n4. 只点击文字所在控件本身，不点父容器，不模拟坐标，不滑动、不关闭应用。\n\n5. 精确匹配文字；指定 ID 时必须同时匹配。拒绝明显涉及支付、安装、授权的文字。\n\n任何自动点击都无法保证零误触。应用布局可能变化，请不要为金融、支付或其他敏感应用启用。遇到异常立即暂停，并加入白名单。")
                .setPositiveButton("了解", null).show();
    }

    private void privacyDialog() {
        new AlertDialog.Builder(this).setTitle("隐私与能力边界")
                .setMessage("• 未声明 INTERNET 或 VPN 权限，没有分析、广告 SDK，无账户。\n• 当前界面文字与控件 ID 仅在内存中用于匹配，不写日志或文件。密码与输入控件不参与遍历。\n• 配置和计数保存在应用私有目录，禁用系统备份与设备迁移。\n• 可选历史只存包名、时间与点击请求结果，最多 100 条；默认不记录。\n• 导出 JSON 包含你的应用选择和规则，不含历史；目标位置由你选择。第三方文件提供器可能上传到云盘，请自行选择可信位置。\n• 导入仅支持本项目的 JSON 格式，最多 256 KiB / 500 条规则，不执行代码。导入后强制暂停、关闭日志并切回普通无障碍模式。\n• 无障碍不能去除所有广告，不能解锁会员、修改应用、拦截网络请求或移除视频/信息流内嵌广告。\n• Shizuku 特权模式在授权进程通过 UI Automation 操作真实控件；不执行 shell、坐标点击或系统设置修改。前台服务会显示常驻通知，不持有唤醒锁。\n• 可通过系统设置撤销无障碍权限；卸载将删除应用私有数据，不会删除你自己导出的文件。")
                .setPositiveButton("了解", null).show();
    }

    private void historyDialog() {
        List<String> events = store.events();
        ScrollView scroll = new ScrollView(this);
        TextView history = text(events.isEmpty() ? "暂无记录。\n\n本地记录默认关闭，可在设置中开启。" : String.join("\n\n", events), 13, INK, false);
        history.setPadding(dp(24), dp(16), dp(24), dp(24)); history.setTextIsSelectable(true); scroll.addView(history);
        new AlertDialog.Builder(this).setTitle("本地操作记录").setView(scroll).setPositiveButton("关闭", null).show();
    }

    private void resetDialog() {
        new AlertDialog.Builder(this).setTitle("停用并清空本地数据？")
                .setMessage("将先关闭总开关，再清除规则、应用选择、记录与同意状态。不会删除已导出文件。你仍需到系统设置撤销无障碍权限，并在 Shizuku 中撤销授权。")
                .setNegativeButton("取消", null).setPositiveButton("清空并停用", (d, w) -> {
                    store.setMaster(false); store.reset(); page = 0; render(); toast("已停用并清空，请在系统设置中撤销权限");
                }).show();
    }

    private void transferDialog() {
        new AlertDialog.Builder(this).setTitle("本地规则备份")
                .setItems(new String[]{"导入 JSON · 预览后替换全部配置", "导出 JSON · 包含应用选择和白名单"}, (d, which) -> {
                    try {
                        if (which == 0) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("application/json")
                                .addCategory(Intent.CATEGORY_OPENABLE), IMPORT);
                        else startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, "jingqi-rules.json"), EXPORT);
                    } catch (RuntimeException error) { toast("设备没有可用的文件选择器"); }
                }).setNegativeButton("取消", null).show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == EXPORT) {
            Config snapshot = store.load(); snapshot.master = false; snapshot.logging = false; snapshot.privileged = false;
            toast("正在导出…");
            worker.execute(() -> {
                try {
                    byte[] bytes = snapshot.toJson().toString(2).getBytes(StandardCharsets.UTF_8);
                    try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new IllegalArgumentException("无法写入文件");
                        out.write(bytes);
                    }
                    postUi(() -> toast("已导出规则与应用选择（不含操作记录）"));
                } catch (Exception error) { postUi(() -> toast("导出失败，请检查目标文件权限")); }
            });
        } else if (request == IMPORT) {
            toast("正在读取并校验，不会执行导入的规则…");
            worker.execute(() -> {
                try (InputStream in = getContentResolver().openInputStream(uri); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                    if (in == null) throw new IllegalArgumentException("无法读取文件");
                    byte[] buffer = new byte[4096]; int count;
                    while ((count = in.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted()) return;
                        if (bytes.size() + count > 256 * 1024) throw new IllegalArgumentException("文件超过 256 KiB 限制");
                        bytes.write(buffer, 0, count);
                    }
                    Config imported = Config.fromImport(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
                    postUi(() -> confirmImport(imported));
                } catch (Exception error) {
                    // Do not echo arbitrary parser/file-provider messages (may contain file contents).
                    postUi(() -> toast("未导入：文件无效、过大、版本不支持或权限不足。原配置未改变。"));
                }
            });
        }
    }

    private void postUi(Runnable action) {
        main.post(() -> { if (!isDestroyed() && !isFinishing()) action.run(); });
    }

    private void confirmImport(Config imported) {
        new AlertDialog.Builder(this).setTitle("确认替换本地配置？")
                .setMessage("已校验文件：\n" + imported.rules.size() + " 条规则\n" + imported.enabledApps.size()
                        + " 个已选应用\n" + imported.whitelist.size() + " 个白名单应用\n\n将覆盖现有规则和应用选择，无法撤销。导入后总开关与记录功能保持关闭，操作历史不变。")
                .setNegativeButton("取消", null).setPositiveButton("替换并暂停", (d, w) -> {
                    store.save(imported); render(); toast("已导入，当前已暂停，请先检查配置");
                }).show();
    }

    // Small native UI toolkit: consistent spacing, large touch targets, no external resources.
    private LinearLayout column() { LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private LinearLayout row() { LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.HORIZONTAL); v.setGravity(Gravity.CENTER_VERTICAL); return v; }
    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(color);
        view.setLineSpacing(dp(3), 1); if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return view;
    }
    private GradientDrawable round(int color, int radius) { GradientDrawable bg = new GradientDrawable(); bg.setColor(color); bg.setCornerRadius(dp(radius)); return bg; }
    private LinearLayout card() { LinearLayout c = column(); c.setPadding(dp(18), dp(18), dp(18), dp(18)); c.setBackground(round(WHITE, 20)); return c; }
    private void heading(String title, String subtitle) {
        content.addView(text(subtitle, 10, MUTED, true));
        TextView heading = text(title, 23, INK, true); marginAdd(content, heading, 9);
        View gap = new View(this); content.addView(gap, new LinearLayout.LayoutParams(1, dp(22)));
    }
    private void section(String title, String subtitle) {
        LinearLayout row = row(); row.addView(text(title, 15, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(text(subtitle, 10, MUTED, false)); marginAdd(content, row, 24);
        View gap = new View(this); content.addView(gap, new LinearLayout.LayoutParams(1, dp(12)));
    }
    private void footnote(String value) { TextView note = text(value, 11, MUTED, false); note.setLineSpacing(dp(4), 1); marginAdd(content, note, 20); }
    private void divider(LinearLayout parent) {
        View line = new View(this); line.setBackgroundColor(LINE); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
        lp.topMargin = dp(15); lp.bottomMargin = dp(15); parent.addView(line, lp);
    }
    private LinearLayout stat(String value, String label) {
        LinearLayout v = card(); v.setPadding(dp(12), dp(18), dp(12), dp(18));
        v.addView(text(value, 26, GREEN, true)); marginAdd(v, text(label, 11, MUTED, false), 6); return v;
    }
    private LinearLayout.LayoutParams weighted(int width, float weight) { return new LinearLayout.LayoutParams(width, -2, weight); }
    private void marginAdd(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2); params.topMargin = dp(top); parent.addView(child, params);
    }
    private TextView button(String label, boolean primary, Runnable click) {
        TextView b = text(label, 13, primary ? WHITE : GREEN, true); b.setGravity(Gravity.CENTER);
        b.setPadding(dp(12), dp(13), dp(12), dp(13)); b.setMinHeight(dp(48)); b.setBackground(round(primary ? GREEN : PALE, 13));
        b.setOnClickListener(v -> click.run()); return b;
    }
    private void action(LinearLayout parent, String symbol, String title, String subtitle, String verb, Runnable click) {
        LinearLayout row = row(); row.setMinimumHeight(dp(54));
        TextView icon = text(symbol, 16, GREEN, true); icon.setGravity(Gravity.CENTER); icon.setBackground(round(PALE, 10));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout labels = column(); labels.setPadding(dp(12), 0, dp(8), 0);
        labels.addView(text(title, 14, INK, true)); marginAdd(labels, text(subtitle, 11, MUTED, false), 4);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(text(verb + " ›", 12, GREEN, true)); row.setOnClickListener(v -> click.run());
        row.setContentDescription(title + "，" + subtitle + "，" + verb); parent.addView(row);
    }
    private interface OnToggle { void change(boolean checked); }
    private void toggleRow(LinearLayout parent, String title, String subtitle, boolean checked, OnToggle action) {
        LinearLayout row = row(); LinearLayout labels = column(); labels.setPadding(0, 0, dp(10), 0);
        labels.addView(text(title, 14, INK, true)); marginAdd(labels, text(subtitle, 11, MUTED, false), 5);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        Switch toggle = new Switch(this); toggle.setMinHeight(dp(48)); toggle.setContentDescription(title); toggle.setChecked(checked);
        toggle.setOnCheckedChangeListener((v, value) -> action.change(value)); row.addView(toggle); parent.addView(row);
    }
    private EditText input(String hint, String value) {
        EditText input = new EditText(this); input.setTextSize(13); input.setTextColor(INK); input.setHintTextColor(MUTED);
        input.setPadding(dp(14), dp(12), dp(14), dp(12)); input.setMinHeight(dp(50)); input.setBackground(round(PALE, 12));
        input.setSingleLine(true); input.setHint(hint); input.setText(value);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        return input;
    }
    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }
    private static final class AppEntry {
        final String label, pkg;
        AppEntry(String label, String pkg) { this.label = label.isEmpty() ? pkg : label; this.pkg = pkg; }
    }
}
