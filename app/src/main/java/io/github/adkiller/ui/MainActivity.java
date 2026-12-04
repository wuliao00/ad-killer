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
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.graphics.drawable.Drawable;
import io.github.adkiller.R;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import io.github.adkiller.core.Rule;
import io.github.adkiller.core.RuleImport;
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
public final class MainActivity extends LocalizedActivity {
    private int BG = 0xFFF6F7F9, INK = 0xFF17221E, MUTED = 0xFF52645D;
    private int GREEN = 0xFF176D59, PALE = 0xFFEBF3EF, LINE = 0xFFE5EAE7, WHITE = Color.WHITE;
    private int SURFACE = Color.WHITE, ON_ACCENT = Color.WHITE;
    private static final int IMPORT = 100, EXPORT = 101;
    private Store store;
    private LinearLayout shell, content, nav, appRows;
    private ScrollView scroll;
    private int displayedPage = -1;
    private int page;
    private int rulePage;
    private final List<LinearLayout> tabs = new ArrayList<>();
    private final List<ImageView> tabIcons = new ArrayList<>();
    private final List<TextView> tabLabels = new ArrayList<>();
    private final Runnable refreshUi = () -> { if (!isDestroyed() && (page == 0 || page == 3)) render(); };
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<AppEntry> apps = new ArrayList<>();
    private boolean appsLoaded;
    private String appFilter = "";
    private boolean shizukuListeners;
    private boolean pendingPrivileged;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener statusListener = (prefs, key) -> {
        if ("config".equals(key) || "engineStatus".equals(key)) {
            main.removeCallbacks(refreshUi); main.postDelayed(refreshUi, 48);
        }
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
        applyAppearance();
        super.onCreate(state);
        getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(isDark() ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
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

    private void buildShell() {
        shell = column(); shell.setBackgroundColor(BG); setContentView(shell);
        shell.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout());
                android.graphics.Insets ime = insets.getInsets(android.view.WindowInsets.Type.ime());
                v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            } else v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        shell.requestApplyInsets();
        LinearLayout header = row(); header.setId(R.id.main_header);
        header.setPadding(dp(20), dp(12), dp(20), dp(12));
        ImageView mark = new ImageView(this); mark.setImageResource(R.mipmap.ic_launcher);
        mark.setContentDescription(getString(R.string.brand_icon));
        header.addView(mark, new LinearLayout.LayoutParams(dp(36), dp(36)));
        TextView brand = text(getString(R.string.brand), 21, INK, true); brand.setPadding(dp(10), 0, dp(8), 0);
        header.addView(brand, new LinearLayout.LayoutParams(0, -2, 1));
        TextView badge = text(getString(R.string.offline_badge), 12, GREEN, false);
        badge.setPadding(dp(10), dp(6), dp(10), dp(6)); badge.setBackground(round(PALE, 12)); header.addView(badge);
        shell.addView(header, new LinearLayout.LayoutParams(-1, -2));
        scroll = new ScrollView(this); scroll.setId(R.id.main_scroll); scroll.setFillViewport(false);
        scroll.setClipToPadding(false); scroll.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(this) {
            @Override protected void onMeasure(int width, int height) {
                super.onMeasure(View.MeasureSpec.makeMeasureSpec(Math.min(View.MeasureSpec.getSize(width), dp(680)), View.MeasureSpec.EXACTLY), height);
            }
        };
        content.setOrientation(LinearLayout.VERTICAL); content.setId(R.id.main_content);
        content.setPadding(dp(20), dp(14), dp(20), dp(28));
        FrameLayout.LayoutParams body = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_HORIZONTAL);
        scroll.addView(content, body); shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        nav = row(); nav.setId(R.id.main_nav); nav.setBackgroundColor(SURFACE);
        nav.setPadding(dp(8), dp(6), dp(8), dp(6)); nav.setElevation(dp(3)); nav.setBaselineAligned(false);
        String[] labels = {getString(R.string.nav_home),getString(R.string.nav_apps),getString(R.string.nav_rules),getString(R.string.nav_settings)};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_apps, R.drawable.ic_rules, R.drawable.ic_settings};
        int[] ids = {R.id.nav_home, R.id.nav_apps, R.id.nav_rules, R.id.nav_settings};
        for (int i = 0; i < labels.length; i++) {
            int target = i;
            LinearLayout tab = column(); tab.setId(ids[i]); tab.setGravity(Gravity.CENTER);
            tab.setMinimumHeight(dp(64)); tab.setPadding(dp(4), dp(8), dp(4), dp(8));
            ImageView icon = icon(icons[i], MUTED); tab.addView(icon, new LinearLayout.LayoutParams(dp(23), dp(23)));
            TextView label = text(labels[i], 12, MUTED, false); marginAdd(tab, label, 4); label.setGravity(Gravity.CENTER);
            tab.setOnClickListener(v -> { if (page != target) { page = target; render(); } });
            UiMotion.touch(tab); tabs.add(tab); tabIcons.add(icon); tabLabels.add(label);
            nav.addView(tab, new LinearLayout.LayoutParams(0, -2, 1));
        }
        shell.addView(nav, new LinearLayout.LayoutParams(-1, -2));
    }

    private void render() {
        if (isDestroyed()) return;
        if (shell == null) buildShell();
        boolean changed = displayedPage != page;
        int oldScroll = changed ? 0 : scroll.getScrollY();
        content.animate().cancel(); content.setAlpha(1); content.setTranslationY(0);
        content.removeAllViews(); appRows = null;
        if (page == 0) home(); else if (page == 1) applicationPage(); else if (page == 2) rulesPage(); else settingsPage();
        for (int i = 0; i < tabs.size(); i++) {
            boolean selected = page == i;
            tabs.get(i).setSelected(selected); tabs.get(i).setBackground(round(selected ? PALE : SURFACE, 16));
            tabIcons.get(i).setImageTintList(android.content.res.ColorStateList.valueOf(selected ? GREEN : MUTED));
            tabLabels.get(i).setTextColor(selected ? GREEN : MUTED);
            tabs.get(i).setContentDescription(tabLabels.get(i).getText() + (selected ? getString(R.string.nav_current) : ""));
        }
        displayedPage = page;
        scroll.post(() -> scroll.scrollTo(0, oldScroll));
        if (changed) UiMotion.enter(content, dp(8));
    }

    private void home() {
        Config config = store.load();
        heading(getString(R.string.nav_home), getString(R.string.home_subtitle));
        boolean authorized = config.privileged ? shizukuAuthorized() : accessibilityEnabled();
        boolean active = config.master && authorized && store.consented() && (!config.privileged || EngineHostService.running);
        LinearLayout hero = card();
        LinearLayout control = row();
        LinearLayout labels = column(); labels.addView(text(getString(R.string.home_toggle), 23, INK, true));
        marginAdd(labels, text(active ? getString(R.string.home_active) : config.master ? getString(R.string.home_preparing) : getString(R.string.home_paused), 14, MUTED, false), 8);
        control.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        Switch toggle = new Switch(this); toggle.setId(R.id.master_toggle); toggle.setContentDescription(getString(R.string.home_toggle_accessibility));
        toggle.setMinHeight(dp(48)); toggle.setChecked(config.master);
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (!checked) { store.setMaster(false); render(); }
            else { toggle.setOnCheckedChangeListener(null); toggle.setChecked(false); enableMaster(); }
        });
        control.addView(toggle); hero.addView(control);
        divider(hero);
        hero.addView(text(config.privileged ? getString(R.string.home_shizuku) + store.engineStatus() : getString(R.string.home_accessibility) + (authorized ? getString(R.string.status_authorized) : getString(R.string.status_not_authorized)), 13, GREEN, false));
        content.addView(hero);
        LinearLayout stats = row(); stats.setGravity(Gravity.TOP); stats.setBaselineAligned(false);
        stats.addView(stat(String.valueOf(store.today()), getString(R.string.home_confirmed_today)), weighted(0, 1));
        LinearLayout.LayoutParams gap = weighted(0, 1); gap.leftMargin = dp(8);
        stats.addView(stat(String.valueOf(effectiveCount(config)), getString(R.string.home_enabled_apps)), gap);
        LinearLayout.LayoutParams gap2 = weighted(0, 1); gap2.leftMargin = dp(8);
        stats.addView(stat(String.valueOf(config.whitelist.size()), getString(R.string.home_allowlist)), gap2);
        marginAdd(content, stats, 12);
        section(getString(R.string.home_quick_setup), "");
        LinearLayout setup = card();
        action(setup, "S", getString(R.string.home_engine), config.privileged ? getString(R.string.home_shizuku_choice) : getString(R.string.home_accessibility_choice), getString(R.string.common_manage), () -> { page = 3; render(); });
        divider(setup);
        action(setup, "02", getString(R.string.home_enabled_apps), getString(R.string.home_app_scope), getString(R.string.common_select), () -> { page = 1; render(); });
        divider(setup);
        action(setup, "≡", getString(R.string.home_local_rules), getString(R.string.home_rule_scope), getString(R.string.common_view), () -> { page = 2; render(); });
        content.addView(setup);
        section(getString(R.string.home_safety), "");
        LinearLayout safety = card();
        action(safety, "✓", getString(R.string.home_safety_title), getString(R.string.home_safety_summary), getString(R.string.common_learn_more), this::safetyDialog);
        content.addView(safety);
        footnote(getString(R.string.home_stats_note));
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
                .setMessage("用途：通过无障碍服务或你自愿授权的 Shizuku UI Automation，在你选择的应用进入前台后的 10 秒内，读取当前界面控件的文字、ID 与位置，并尝试点击明确的跳过按钮。\n\n能力：无障碍与 Shizuku 特权模式可以读取屏幕并操作界面，属于敏感授权。特权模式不需开启普通无障碍，但可能与其他 UI 自动化工具冲突，采用通知前台服务常驻。请只安装可信构建。\n\n保护：本应用不联网；自动匹配不截屏、不保存页面文字。已确认的安全跳过节点可在进程内存保留最多 32 个查询提示，绑定应用版本/Activity/尺寸，暂停或配置变化会清除；不写磁盘，不替代规则授权。另行单次确认的 Android 14+ 定格学习会采集窗口图片，在内存最多保留 60 秒；仅你明确保存的跳过规则会持久化，不保存图片。可编辑/密码窗口拒绝学习，但自绘敏感内容未必可识别，请不要采集隐私页面。默认不记录历史；开启后仅保存最多 100 条包名、时间与点击结果。\n\n你可以关闭总开关、使用通知/快捷设置暂停，或在系统撤销权限。白名单优先。默认只在开屏 10 秒内工作；可另行确认开启视频规则或实验性 B 站暂停场景，仅在窗口变化后有限检查，不监听内容事件；每个窗口上下文最多在约 150/600/1500ms 扫描三次，之后出现的广告可能漏过；也可明确启用用户触发的一次返回。退出可能放弃奖励，不保证回原位置。无障碍并不保证支持所有应用。")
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
                    if (!pkg.equals(getPackageName()) && seen.add(pkg)) loaded.add(new AppEntry(info.loadLabel(getPackageManager()).toString(), pkg, info.loadIcon(getPackageManager())));
                }
                loaded.sort(Comparator.comparing(a -> a.label, java.text.Collator.getInstance(getResources().getConfiguration().getLocales().get(0))));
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
            if (app.icon != null) {
                ImageView image = new ImageView(this); image.setImageDrawable(app.icon);
                image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(image, new LinearLayout.LayoutParams(dp(40), dp(40)));
            } else row.addView(avatar, new LinearLayout.LayoutParams(dp(40), dp(40)));
            LinearLayout names = column(); names.setPadding(dp(12), 0, dp(6), 0);
            names.addView(text(app.label, 16, INK, true));
            TextView pkg = text(app.pkg, 12, MUTED, false); pkg.setMaxLines(2); names.addView(pkg);
            row.addView(names, new LinearLayout.LayoutParams(0, -2, 1));
            String status = c.whitelist.contains(app.pkg) ? "白名单" : c.enabledApps.contains(app.pkg) ? "已启用" : "未启用";
            TextView state = text(status + "  ›", 12, c.enabledApps.contains(app.pkg) && !c.whitelist.contains(app.pkg) ? GREEN : MUTED, true);
            row.addView(state);
            item.addView(row);
            item.setOnClickListener(v -> packageDialog(app.pkg, app.label));
            UiMotion.touch(item);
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
        LinearLayout pause = card();
        toggleRow(pause, "B 站视频暂停广告", "实验规则 · 倒计时取消 / 明确的关闭暂停页控件", c.biliPause, checked -> {
            if (!checked) { Config latest = store.load(); latest.biliPause = false; store.save(latest); return; }
            new AlertDialog.Builder(this).setTitle("启用 B 站暂停场景？")
                    .setMessage("依据 GitHub 社区反馈与 B 站用户页面交叉调研，独立实现两条语义规则：\n\n• 播放器内出现“后将展示广告”，只点击同组“取消”。\n• 明确标注“关闭暂停页”，且附近有广告控制入口时才尝试关闭。\n\n社区报告包括 9.12.0 的失配情况；本项目尚未在真实 B 站版本验证，不保证全覆盖。无可访问控件时不盲点。\n\n开启后会为 B 站显式启用应用规则并暂停总开关，白名单仍优先。仅在 B 站视频页窗口变化后做最多三次有界检查，不监听内容事件、不轮询。同一窗口较晚出现的暂停广告可能不会触发检查，不能保证每次暂停均能处理。确认后需到概览手动开启。")
                    .setNegativeButton("取消", (d, w) -> render())
                    .setOnCancelListener(d -> render())
                    .setPositiveButton("启用规则并暂停", (d, w) -> {
                        Config latest = store.load(); latest.biliPause = true; latest.master = false;
                        latest.enabledApps.add(io.github.adkiller.core.PausePolicy.PACKAGE); store.save(latest); render();
                        toast("规则已启用，总开关已暂停；请先用非敏感场景验证");
                    }).show();
        });
        marginAdd(pause, button("来源与覆盖范围", false, this::pauseEvidenceDialog), 12);
        marginAdd(content, pause, 14);
        LinearLayout video = card();
        action(video, "S", "视频广告与手动退出", c.videoApps.size() + " 个应用启用持续识别 · 手动退出" + (c.manualExit ? "已开" : "已关"), "设置", this::videoDialog);
        marginAdd(content, video, 14);
        LinearLayout tools = row();
        tools.addView(button("＋ 新建规则", true, () -> ruleEditor(null)), weighted(0, 1));
        LinearLayout.LayoutParams gap = weighted(0, 1); gap.leftMargin = dp(10);
        tools.addView(button("导入 / 导出", false, this::transferDialog), gap);
        marginAdd(content, tools, 14);
        section("我的规则", c.rules.size() + " 条 · 仅本地");
        if (c.rules.isEmpty()) {
            LinearLayout empty = card();
            ImageView symbol = icon(R.drawable.ic_rules, GREEN);
            LinearLayout.LayoutParams illustration = new LinearLayout.LayoutParams(dp(36), dp(36)); illustration.gravity = Gravity.CENTER_HORIZONTAL;
            empty.addView(symbol, illustration);
            TextView title = text("从一条明确的规则开始", 16, INK, true); title.setGravity(Gravity.CENTER); empty.addView(title);
            TextView hint = text("指定应用、精确文字，可选控件 ID。\n不支持脚本、坐标点击或全局通配符。", 12, MUTED, false); hint.setGravity(Gravity.CENTER);
            marginAdd(empty, hint, 10); content.addView(empty);
        }
        final int pageSize=25;
        rulePage=Math.max(0,Math.min(rulePage,Math.max(0,(c.rules.size()-1)/pageSize)));
        int from=rulePage*pageSize, until=Math.min(c.rules.size(),from+pageSize);
        if(!c.rules.isEmpty()) {
            LinearLayout pages=row();
            pages.addView(button("上一页",false,()->{rulePage=Math.max(0,rulePage-1);render();scroll.post(()->scroll.scrollTo(0,0));}),weighted(0,1));
            TextView index=text((rulePage+1)+" / "+Math.max(1,(c.rules.size()+pageSize-1)/pageSize),13,MUTED,false);index.setGravity(Gravity.CENTER);pages.addView(index,weighted(0,1));
            pages.addView(button("下一页",false,()->{rulePage++;render();scroll.post(()->scroll.scrollTo(0,0));}),weighted(0,1));
            marginAdd(content,pages,12);
        }
        for (int ruleIndex=from;ruleIndex<until;ruleIndex++) {
            Rule rule=c.rules.get(ruleIndex);
            LinearLayout item = card();
            toggleRow(item, rule.label, rule.packageName + (rule.gkd != null ? (rule.gkd.reference ? (rule.gkd.compound ? (rule.gkd.timing!=null ? " · GKD 复合/时序（有界）" : " · GKD 复合条件（完整树）") : " · GKD 关系（完整树/安全跳过）") : " · GKD 单节点（安全跳过）") : rule.textOnly ? " · 仅文字 text" : " · 文字/空文字时描述"), rule.enabled, checked -> {
                Config latest = store.load();
                for (int i = 0; i < latest.rules.size(); i++) if (latest.rules.get(i).id.equals(rule.id)) {
                    latest.rules.set(i, new Rule(rule.id, rule.packageName, rule.label, rule.viewId, checked, rule.textOnly, rule.gkd)); break;
                }
                store.save(latest);
            });
            if (!rule.viewId.isEmpty()) marginAdd(item, text(rule.viewId, 10, MUTED, false), 6);
            marginAdd(item, button("编辑 / 删除", false, () -> ruleEditor(rule)), 10);
            marginAdd(content, item, 10);
        }
        footnote("自定义文字是完全相等匹配（去除首尾空格）。填写控件 ID 后需同时匹配 ID 和文字；所有规则均受白名单和安全区域限制。关闭单条自定义规则不会关闭独立的内置规则。");
    }

    private void pauseEvidenceDialog() {
        TextView evidence = text("证据不是覆盖率保证\n\n① GitHub Lin-arm #212：用户反馈倒计时“取消”有效。\n② GitHub Lin-arm #378：9.12.0 快照反馈，固定层级/先序位置因定位提示失配。本项目不用固定子节点序号。\n③ 社区独立订阅报告“关闭暂停页”语义；可能共享上游快照，不能当作独立真机复测。\n④ B 站 BV1Ubaa6sECw 页面与用户讨论反映暂停广告问题；只读取了页面，没有实际观看或验证教程。\n\n本机尚未验证。仅适配 tv.danmaku.bili 的 UnitedBizDetailsActivity，不包括所有版本、分身、播放器、信息流。无明确控件时不执行。已出现的暂停广告卡片若无明确关闭语义，仍可能漏过。\n\n完整链接、日期、事实与推断区分见仓库 docs/BILIBILI_EVIDENCE.md。", 14, INK, false);
        evidence.setPadding(dp(24), dp(14), dp(24), dp(20)); evidence.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this); scroll.addView(evidence);
        new AlertDialog.Builder(this).setTitle("社区证据与限制").setView(scroll).setPositiveButton("了解", null).show();
    }

    private void ruleEditor(Rule original) {
        if (original != null && original.gkd != null) {
            new AlertDialog.Builder(this).setTitle("导入的 GKD 条件（只读）")
                    .setMessage(original.packageName + "\n" + original.gkd.expression() + "\n\n上下文、时间和选择器作为整体保存，不可用文字编辑器删掉条件。可在列表启停；如需修改，请编辑源文件后重新导入。")
                    .setNegativeButton("关闭",null).setPositiveButton("删除此条",(d,w)->new AlertDialog.Builder(this).setTitle("删除规则？")
                        .setNegativeButton("取消",null).setPositiveButton("删除",(a,b)->{Config c=store.load();c.rules.removeIf(r->r.id.equals(original.id));store.save(c);render();}).show()).show();
            return;
        }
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
                        pkg.getText().toString().trim(), label.getText().toString().trim(), id.getText().toString().trim(), original == null || original.enabled, original != null && original.textOnly);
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
        section("偏好与工具", "按需启用，不伪造系统授权");
        LinearLayout preferences = card();
        action(preferences, "S", "保活策略", "通知 / 悬浮控制 / 电池与后台设置指引", "设置", this::residencyDialog);
        divider(preferences);
        action(preferences, "i", "界面设置", "跟随系统、浅色、深色 / Android 12+ 动态配色", "设置", this::appearanceDialog);
        divider(preferences);
        action(preferences,"i",getString(R.string.language_title),getString(R.string.language_summary),getString(R.string.common_select),this::languageDialog);
        divider(preferences);
        action(preferences, "≡", "工具与诊断", "本地诊断、结构快照、窗口事件记录", "打开", this::toolsDialog);
        content.addView(preferences);
        section("隐私与数据", "不出设备");
        LinearLayout privacy = card();
        toggleRow(privacy, "保存本地操作记录", "默认关闭 · 最多 100 条包名、时间和操作结果", c.logging, checked -> {
            Config latest = store.load(); latest.logging = checked; store.save(latest);
        });
        divider(privacy);
        action(privacy, "≡", "查看操作记录", "不包含页面文字、图片或输入内容", "查看", this::historyDialog);
        divider(privacy);
        action(privacy, "↺", "清除记录与统计", "关闭记录不会自动清除已有记录；新版确认计数不沿用历史请求数", "清除", () -> new AlertDialog.Builder(this)
                .setTitle("清除本地记录与统计？").setMessage("不删除应用选择和规则，清除后无法恢复。")
                .setNegativeButton("取消", null).setPositiveButton("清除", (d, w) -> { store.clearHistory(); toast("已清除"); render(); }).show());
        content.addView(privacy);
        section("可选网络过滤", "默认不修改系统设置");
        LinearLayout dns=card();
        action(dns,"i","Private DNS · Shizuku","仅确认后修改；先保存原值，可核对恢复。独立于自动点击总开关。", "管理",
                ()->startActivity(new Intent(this,PrivateDnsActivity.class)));
        if(new io.github.adkiller.data.PrivateDnsJournal(this).exists())
            marginAdd(dns,text("存在 DNS 恢复记录：暂停自动点击不会恢复 DNS。请先在管理页核对并恢复，再卸载或清除存储。",13,MUTED,false),12);
        content.addView(dns);
        section("安全与说明", "透明，可撤回");
        LinearLayout about = card();
        action(about, "i", "参考项目与订阅", "轻跳 / 净屏 / AdSkipper / GKD 667 · 来源与兼容边界", "查看", this::researchDialog);
        divider(about);
        action(about, "✓", "防误触说明", "宁可不点击，也不猜测", "阅读", this::safetyDialog);
        divider(about);
        action(about, "i", "隐私与能力边界", "无联网权限 · 无 VPN · 无远程规则", "阅读", this::privacyDialog);
        divider(about);
        action(about, "↓", "规则备份", "使用系统文件选择器，本地 JSON 文件", "管理", this::transferDialog);
        divider(about);
        action(about, "×", "停用并重置", "暂停操作，清除规则、记录与授权同意", "重置", this::resetDialog);
        content.addView(about);
        action(about,"i","开源许可","GPL-3.0 / GKD 参考编译器 / Shizuku / RE2/J / Kotlin","查看",this::licensesDialog);
        footnote("净启 "+io.github.adkiller.BuildConfig.VERSION_NAME+" · 原生 Android / 本地优先\nGPL-3.0；包含获授权的 GKD 参考编译器改作，不是 GKD 或李跳跳的官方发行版，不打包第三方订阅。");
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
        new AlertDialog.Builder(this).setTitle("宁可漏过，不盲目点击")
                .setMessage("共同保护\n总开关默认关闭，应用必须明确启用，白名单始终优先。只处理可见、可用、非密码/输入控件；执行前刷新节点、窗口与配置授权。不模拟坐标，不执行支付、安装或授权操作。\n\n开屏规则\n进入前台后 10 秒内，每次会话最多尝试一次，失败也不重试。仅屏幕右上方小控件，只点击控件自身，不点击父容器。\n\nB 站暂停场景（需另行确认）\n仅在精确的视频 Activity 里按窗口变化启动最多三次有界检查，不监听内容变化。三次检查后才出现的广告可能漏过。场景查询仍至少间隔 750ms。验证广告倒计时和同组“取消”，或明确“关闭暂停页”且附近有广告控制语义。后者仅允许一层、很小且内容无歧义的关闭容器，不点击整张广告卡片。不同动作有冷却，最多 10 次/10 分钟；没有轮询。\n\n任何自动操作都无法保证零误触或零漏杀。规则可能因版本变化失效，不建议为金融、支付等敏感应用启用。异常时立即暂停并加入白名单。")
                .setPositiveButton("了解", null).show();
    }

    private void privacyDialog() {
        new AlertDialog.Builder(this).setTitle("隐私与能力边界")
                .setMessage("• 未声明 INTERNET 或 VPN 权限，没有分析、广告 SDK，无账户。\n• 自动匹配的界面文字与 ID 仅在内存处理，不写日志或文件。密码与输入控件不参与自动匹配。单独确认的 Android 14+ 定格学习会将应用窗口图片和安全候选在内存保留最多 60 秒；图片可能含个人信息，不写文件、不上传。保存禁用草稿时仅持久化你选中的跳过文字/ID/包名，不保存图片或坐标轨迹。\n• 配置和计数保存在应用私有目录，禁用系统备份与设备迁移。\n• 可选操作历史只存包名、时间与请求结果，最多 100 条；默认不记录。可选窗口日志仅存包名、事件类型与时间。显式单次结构快照仅存窗口尺寸、节点数与包名，不含文字或图片。\n• 导出 JSON 包含你的应用选择和规则，不含历史；目标位置由你选择。第三方文件提供器可能上传到云盘，请自行选择可信位置。\n• 规则导入：净启备份或 GKD/李跳跳 JSON 保守子集，最多 4 MiB（净启备份受本地容量限制） / 500 条，不执行代码。备份导入替换并关闭所有授权场景；外部规则只追加禁用项并暂停，不扩大应用范围。\n• 无障碍不能去除所有广告，不能解锁会员、修改应用、拦截网络请求或移除视频/信息流内嵌广告。\n• Shizuku 特权模式在授权进程通过 UI Automation 操作真实控件；不执行 shell 或坐标点击。另行确认的 Private DNS 工具会通过独立 Shizuku 进程修改系统 DNS 两项设置，写入前保存原值，独立于点击总开关；DNS 提供商可看到查询，可能造成断网，不保证过滤效果。卸载或清除存储不自动恢复系统 DNS，务必先恢复；备份不随规则导出。前台服务会显示常驻通知，不持有唤醒锁。\n• 可通过系统设置撤销无障碍权限；卸载将删除应用私有数据，不会删除你自己导出的文件。")
                .setPositiveButton("了解", null).show();
    }

    private void researchDialog() {
        new AlertDialog.Builder(this).setTitle("参考来源（浏览器打开）")
            .setItems(new String[]{"GKD 667 JSON5 · 下载后本地导入", "轻跳 Releases · 实现无明确许可，不复制", "净屏源码 · MIT，功能与安全边界对照", "Ad Skipper · alfeugds（YouTube / MIT）", "ADSkipper · donething（开屏 / 未明确许可）", "能力边界与本项目说明"},(d,w)->{
                if(w==5){message("能力与证据边界","这些是用户给定或名称匹配的参考来源，不是对其有效性背书。AdSkipper 存在同名项目，未确认你具体指哪款。没有运行第三方 APK，也未实机复现其效果。\n\nGKD JSON5 可本地解析，不代表完整 DSL 可执行；导入报告逐类统计跳过原因。没有静默下载订阅或复制未知许可代码/规则。\n\n点击后只在同一目标应用窗口中最多读取三次，连续两次控件消失才计数；这仍不能证明广告 SDK 已关闭或奖励已发放。\n\n网络调试、Cookie 上传、触摸轨迹、完整多语言和完整 GKD DSL 仍未实现，不宣称“全部完成”。");return;}
                String[] urls={"https://gkd-subscription-667.pages.dev/gkd.json5","https://github.com/songxialixue/qingtiao/releases","https://github.com/jeagsdg/android-ad-cleaner-mobile","https://github.com/alfeugds/adskipper","https://github.com/donething/ADSkipper"};
                openSetting(new Intent(Intent.ACTION_VIEW,Uri.parse(urls[w])));
            }).setNegativeButton("关闭",null).show();
    }

    private void historyDialog() {
        List<String> events = store.events();
        ScrollView scroll = new ScrollView(this);
        TextView history = text(events.isEmpty() ? "暂无记录。\n\n本地记录默认关闭，可在设置中开启。" : String.join("\n\n", events), 13, INK, false);
        history.setPadding(dp(24), dp(16), dp(24), dp(24)); history.setTextIsSelectable(true); scroll.addView(history);
        new AlertDialog.Builder(this).setTitle("本地操作记录").setView(scroll).setPositiveButton("关闭", null).show();
    }

    private void resetDialog() {
        if(new io.github.adkiller.data.PrivateDnsJournal(this).exists()){
            new AlertDialog.Builder(this).setTitle("请先处理 DNS 恢复记录")
                    .setMessage("自动点击与系统 DNS 相互独立。请先进入 Private DNS 管理核对并恢复原值；普通重置不会删除这份恢复记录，卸载或清除应用存储仍会丢失备份。")
                    .setNegativeButton("取消",null).setPositiveButton("管理 DNS",(d,w)->startActivity(new Intent(this,PrivateDnsActivity.class))).show();return;
        }
        new AlertDialog.Builder(this).setTitle("停用并清空本地数据？")
                .setMessage("将先关闭总开关，再清除规则、应用选择、记录与同意状态。不会删除已导出文件。你仍需到系统设置撤销无障碍权限，并在 Shizuku 中撤销授权。")
                .setNegativeButton("取消", null).setPositiveButton("清空并停用", (d, w) -> {
                    store.setMaster(false); store.reset(); page = 0; render(); toast("已停用并清空，请在系统设置中撤销权限");
                }).show();
    }

    private void transferDialog() {
        new AlertDialog.Builder(this).setTitle("本地规则备份")
                .setItems(new String[]{"一键选择规则文件 · 净启 / GKD JSON5 / 李跳跳", "导出净启 JSON · 包含应用选择和白名单", "667 预设订阅 · 浏览器下载后导入"}, (d, which) -> {
                    try {
                        if (which == 2) { subscriptionDialog(); return; }
                        if (which == 0 && !appsLoaded) { toast("应用列表仍在加载，请稍后再导入"); return; }
                        if (which == 0) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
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
            Config snapshot = store.load(); snapshot.master = false; snapshot.logging = false; snapshot.privileged = false; snapshot.biliPause = false; snapshot.manualExit = false; snapshot.videoApps.clear();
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
            final java.util.Set<String> installed = new HashSet<>();
            for (AppEntry app : apps) installed.add(app.pkg);
            toast("正在读取并校验，不会执行导入的规则…");
            worker.execute(() -> {
                try (InputStream in = getContentResolver().openInputStream(uri); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                    if (in == null) throw new IllegalArgumentException("无法读取文件");
                    byte[] buffer = new byte[4096]; int count;
                    while ((count = in.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted()) return;
                        if (bytes.size() + count > io.github.adkiller.core.Json5.MAX_BYTES) throw new IllegalArgumentException("文件超过 4 MiB（净启备份受本地容量限制） 限制");
                        bytes.write(buffer, 0, count);
                    }
                    RuleImport.Report imported = RuleImport.parseForApps(new String(bytes.toByteArray(), StandardCharsets.UTF_8), installed, installed, io.github.adkiller.selector.SnapshotSelectors::validate);
                    postUi(() -> { if (imported.nativeConfig != null) confirmImport(imported.nativeConfig); else confirmExternalImport(imported); });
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
                        + " 个已选应用\n" + imported.whitelist.size() + " 个白名单应用\n\n将覆盖现有规则和应用选择，无法撤销。导入后总开关、视频/手动退出/暂停场景与记录功能关闭，切回普通引擎；操作历史不变。")
                .setNegativeButton("取消", null).setPositiveButton("替换并暂停", (d, w) -> {
                    try { store.save(imported); render(); toast("已导入，当前已暂停，请先检查配置"); }
                    catch(IllegalArgumentException tooLarge) { toast("配置超过本地容量预算或无效，原配置未改变"); }
                }).show();
    }

    private android.content.SharedPreferences local() { return getSharedPreferences("local", MODE_PRIVATE); }
    private boolean isDark() {
        int mode = local().getInt("themeMode", 0);
        return mode == 2 || mode == 0 && (getResources().getConfiguration().uiMode & 48) == 32;
    }
    private void applyAppearance() {
        boolean dark = isDark();
        boolean dynamic = Build.VERSION.SDK_INT >= 31 && local().getBoolean("dynamicColors", false);
        setTheme(dynamic ? (dark ? R.style.AppThemeDarkDynamic : R.style.AppThemeDynamic) : (dark ? R.style.AppThemeDark : R.style.AppTheme));
        if (dark) { BG=0xFF111916; INK=0xFFE5EEE8; MUTED=0xFFAFBFB6; GREEN=0xFF8FD6BA; PALE=0xFF203B30; LINE=0xFF35483E; SURFACE=0xFF1A2520; ON_ACCENT=0xFF10271D; }
        if (Build.VERSION.SDK_INT >= 31 && dynamic) {
            GREEN=getColor(dark ? android.R.color.system_accent1_200 : android.R.color.system_accent1_700);
            PALE=getColor(dark ? android.R.color.system_accent1_800 : android.R.color.system_accent1_50);
        }
    }
    private ScrollView dialogBody(LinearLayout body) {
        body.setPadding(dp(22), dp(12), dp(22), dp(16));
        ScrollView view=new ScrollView(this); view.addView(body); return view;
    }
    private void message(String title, String detail) {
        LinearLayout body=column(); TextView label=text(detail,14,INK,false); label.setTextIsSelectable(true); body.addView(label);
        new AlertDialog.Builder(this).setTitle(title).setView(dialogBody(body)).setPositiveButton("关闭", null).show();
    }
    private void openSetting(Intent intent) {
        try { startActivity(intent); } catch (RuntimeException missing) { toast("此系统没有该设置入口，请在应用信息中手动管理"); }
    }
    private void appDetails() { openSetting(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:"+getPackageName()))); }
    private void appearanceDialog() {
        final AlertDialog[] current = new AlertDialog[1];
        LinearLayout body=column();
        action(body,"i","主题模式",new String[]{"跟随系统","浅色","深色"}[Math.max(0,Math.min(2,local().getInt("themeMode",0)))],"选择",() ->
                new AlertDialog.Builder(this).setTitle("主题模式").setSingleChoiceItems(new String[]{"跟随系统","浅色","深色"},local().getInt("themeMode",0),(d,w)->{
                    local().edit().putInt("themeMode",w).apply(); d.dismiss(); if(current[0]!=null) current[0].dismiss(); recreate();
                }).setNegativeButton("取消",null).show());
        divider(body);
        toggleRow(body,"动态配色",Build.VERSION.SDK_INT>=31?"使用系统壁纸调色板；不读取壁纸图片":"需要 Android 12+，当前不可用",local().getBoolean("dynamicColors",false), value -> {
            if(Build.VERSION.SDK_INT<31) { toast("需要 Android 12+"); return; }
            local().edit().putBoolean("dynamicColors",value).apply(); if(current[0]!=null) current[0].dismiss(); recreate();
        });
        marginAdd(body,text("语言：当前界面仅简体中文。尚未加入完整翻译，不提供无效的多语言开关。字体与动画跟随系统。",13,MUTED,false),20);
        current[0] = new AlertDialog.Builder(this).setTitle("界面设置").setView(dialogBody(body)).setPositiveButton("完成",null).show();
    }
    private void languageDialog(){
        io.github.adkiller.core.UiLanguage[] values=io.github.adkiller.core.UiLanguage.values();
        String[] labels={getString(R.string.language_system),"简体中文","English","日本語"};
        int selected=AppLanguage.choice(this).ordinal();
        new AlertDialog.Builder(this).setTitle(R.string.language_title)
                .setSingleChoiceItems(labels,selected,(dialog,which)->{
                    dialog.dismiss();
                    try{
                        if(AppLanguage.select(this,values[which]) && Build.VERSION.SDK_INT<33)recreate();
                    }catch(RuntimeException unavailable){toast(getString(R.string.language_failed));}
                }).setNeutralButton(R.string.common_learn_more,(dialog,which)->message(getString(R.string.language_title),getString(R.string.language_scope)))
                .setNegativeButton(R.string.common_close,null).show();
    }

    private void residencyDialog() {
        LinearLayout body=column();
        toggleRow(body,"常驻通知（普通引擎）","只是状态与暂停入口，不保证系统不杀后台；特权前台服务通知不可关闭",local().getBoolean("ongoingNotification",true),v->{local().edit().putBoolean("ongoingNotification",v).apply();store.refreshStatus();});
        divider(body);
        toggleRow(body,"悬浮退出控制（普通无障碍）","需先开启手动退出、总开关和已选应用。长按暂停；不是绕过系统的保活手段",local().getBoolean("exitOverlay",false),v->{local().edit().putBoolean("exitOverlay",v).apply();store.refreshStatus();});
        divider(body);
        android.os.PowerManager power=getSystemService(android.os.PowerManager.class);
        action(body,"S","电池优化",power.isIgnoringBatteryOptimizations(getPackageName())?"系统报告：未优化":"系统报告：仍可能被优化；豁免会增加耗电风险","管理",()->openSetting(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        divider(body);
        action(body,"i","允许自启动 / 后台运行","厂商入口不统一，打开应用信息后手动设置；本应用不接收开机广播","管理",this::appDetails);
        divider(body);
        action(body,"i","锁定最近任务","打开最近任务，按厂商菜单选择锁定；Android 无通用授权接口","说明",()->message("锁定任务","请手动打开系统最近任务列表，长按净启卡片或点菜单查找“锁定”。并非所有系统都支持，锁定也不保证永久驻留。"));
        divider(body);
        action(body,"S","快捷开关唤起","系统下拉面板 → 编辑 → 添加“净启”；该磁贴只暂停，不静默启用","说明",()->message("快捷设置","下拉两次通知栏，在编辑磁贴中添加净启。紧急时一按暂停，不会改变白名单或自动授予权限。"));
        marginAdd(body,text("通知权限："+(getSystemService(android.app.NotificationManager.class).areNotificationsEnabled()?"已允许":"未允许")+"。可在系统应用信息中调整。没有唤醒锁、保活音乐、透明全屏窗或自动重启。",13,MUTED,false),16);
        new AlertDialog.Builder(this).setTitle("保活策略与系统引导").setView(dialogBody(body)).setPositiveButton("完成",null).show();
    }
    private void videoDialog() {
        LinearLayout body=column(); Config c=store.load();
        toggleRow(body,"手动退出广告","仅用户按下后发送一次系统返回；可能放弃奖励或离开当前页，不模拟广告完成",c.manualExit,v->{
            if(!v){Config latest=store.load();latest.manualExit=false;store.save(latest);return;}
            new AlertDialog.Builder(this).setTitle("启用手动退出？").setMessage("退出不等于完成观看/点击，也不保证领取奖励。只返回一次，不点击领取、不伪造回调、不循环返回或重启应用。原位置由原应用的导航栈决定。\n\n从运行通知“退出广告”操作；普通引擎也可开启悬浮控制。仅已选且非白名单应用、解锁状态、总开关开启时执行。启用后先暂停总开关。")
                    .setNegativeButton("取消",(d,w)->{}).setPositiveButton("确认并暂停",(d,w)->{Config latest=store.load();latest.manualExit=true;latest.master=false;store.save(latest);render();}).show();
        });
        divider(body);
        action(body,"S","视频广告持续识别",c.videoApps.size()+" 个应用；仅精确“跳过广告” / “Skip ad”，右上方小控件","选择",()->videoAppsDialog());
        marginAdd(body,text("只对单独确认的应用在窗口变化后做最多三次有界检查，不监听内容事件、不轮询；场景查询间隔至少 750ms，最多尝试 10 次/10 分钟，同一目标不重复点击。同一窗口稍后出现的广告可能漏过。YouTube 另支持明确 skip_ad_button 且有广告进度标记的小型右侧控件。不自动静音、不快进或破解视频流，不点通用叉号/奖励按钮，无明确可访问控件会漏过。无真实视频 App 兼容性或功耗测试结论。",14,MUTED,false),16);
        new AlertDialog.Builder(this).setTitle("视频广告与手动退出").setView(dialogBody(body)).setPositiveButton("完成",null).show();
    }
    private void videoAppsDialog() {
        Config c=store.load(); List<String> packages=new ArrayList<>(c.enabledApps); java.util.Collections.sort(packages);
        if(packages.isEmpty()){toast("先在应用页明确选择应用");return;}
        String[] labels=packages.toArray(new String[0]); boolean[] selected=new boolean[labels.length];
        for(int i=0;i<labels.length;i++) selected[i]=c.videoApps.contains(labels[i]);
        new AlertDialog.Builder(this).setTitle("持续视频规则 · 选择应用")
                .setMultiChoiceItems(labels,selected,(d,w,v)->selected[w]=v)
                .setNegativeButton("取消",null).setPositiveButton("确认并暂停",(d,w)->{
                    Config latest=store.load(); latest.videoApps.clear();
                    for(int i=0;i<labels.length;i++) if(selected[i]) latest.videoApps.add(labels[i]);
                    latest.master=false;store.save(latest);render();toast("已保存并暂停；仅窗口变化后有限检查，请手动开启总开关");
                }).show();
    }
    private void confirmExternalImport(RuleImport.Report report) {
        String summary;
        try { summary=report.summary().toString(2); local().edit().putString("lastImportReport",summary).apply(); }
        catch (org.json.JSONException invalid) { toast("无法生成兼容性报告，未导入"); return; }
        String detail=summary+"\n\n"+String.join("\n",report.issues)
                +"\n\n仅追加禁用规则并暂停，不改应用选择/白名单。不完整支持 GKD DSL；支持通过类型核验的有界关系/函数与 RE2/J 正则；支持多 matches/anyMatches 与排除组，保留目标顺序；未知属性、全局组、动作链等未实现条件仍整条跳过。保留精确活动/版本上下文和较短开屏时间；运行时额外要求明确跳过文字、右上小控件。解析成功不等于全规则可执行。";
        LinearLayout body=column();body.addView(text(detail,14,INK,false));
        new AlertDialog.Builder(this).setTitle("规则兼容性报告").setView(dialogBody(body)).setNegativeButton("取消",null)
                .setPositiveButton("追加并暂停",(d,w)->{
                    Config latest=store.load();
                    if(latest.rules.size()+report.rules.size()>500){toast("合计超过 500 条，未改变配置");return;}
                    if(report.rules.isEmpty()){toast("没有兼容规则，未改变配置");return;}
                    for(Rule rule:report.rules) latest.rules.add(new Rule(UUID.randomUUID().toString(),rule.packageName,rule.label,rule.viewId,false,rule.textOnly,rule.gkd));
                    latest.master=false;
                    try { store.save(latest); render(); toast("已追加禁用规则并暂停；请检查后逐条启用"); }
                    catch(IllegalArgumentException tooLarge) { toast("追加后配置超过本地容量预算或无效，原配置未改变"); }
                }).show();
    }
    private void subscriptionDialog() {
        new AlertDialog.Builder(this).setTitle("667 预设订阅地址")
                .setMessage("https://gkd-subscription-667.pages.dev/gkd.json5\n\n该地址由第三方维护，不代表安全背书。未获得规则再分发许可，因此安装包不内置原始规则。本应用不联网、不自动更新订阅；浏览器下载后，通过规则导入选择文件，核对兼容性报告。导入后默认禁用，不扩大应用授权。")
                .setNegativeButton("取消", null)
                .setNeutralButton("选择已下载文件", (d,w) -> {
                    if (!appsLoaded) { toast("应用列表仍在加载"); return; }
                    try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                            .addCategory(Intent.CATEGORY_OPENABLE), IMPORT); }
                    catch (RuntimeException unavailable) { toast("设备没有可用的文件选择器"); }
                })
                .setPositiveButton("浏览器下载", (d,w) -> openSetting(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://gkd-subscription-667.pages.dev/gkd.json5")))).show();
    }

    private void selectorDiagnosticDialog() {
        EditText input = new EditText(this);
        input.setHint("@TextView[text='跳过'] < FrameLayout");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4096)});
        input.setPadding(dp(24), dp(16), dp(24), dp(16));
        new AlertDialog.Builder(this).setTitle("GKD 参考语法检查 · 不执行")
                .setMessage("固定 GKD v1.13.2 的选择器编译器，支持关系与函数语法；正则限 RE2/J。仅诊断，不采集页面、不保存输入、不启用规则。此输入框不启用规则。导入器可接纳通过类型核验的有界关系选择器，但不代表完整订阅条件与动作可执行。")
                .setView(input).setNegativeButton("取消", null).setPositiveButton("检查", (d,w) -> {
                    String source = input.getText().toString();
                    toast("正在检查语法，不执行规则…");
                    worker.execute(() -> {
                        try {
                            String result = io.github.adkiller.selector.SelectorSyntax.validate(source);
                            postUi(() -> message("语法通过 · 未执行", "规范化表达式：\n" + result
                                    + "\n\n仅参考编译器通过；导入器仍有独立的条件/动作限制。本工具不会触发点击或保存输入。"));
                        } catch (RuntimeException invalid) {
                            postUi(() -> message("语法未通过", "表达式语法错误、超出长度/复杂度限制，或正则使用了 RE2/J 不支持的功能。未保存或执行。"));
                        }
                    });
                }).show();
    }

    private void licensesDialog() {
        String[] titles={"项目 / GKD · GPL-3.0","Shizuku API · MIT","RE2/J · BSD-3-Clause","Kotlin · Apache-2.0","Gradle · Apache-2.0（构建工具）"};
        String[] files={"GKD-GPL-3.0.txt","Shizuku-API-MIT.txt","RE2J-LICENSE.txt","Kotlin-Apache-2.0.txt","Gradle-Apache-2.0.txt"};
        new AlertDialog.Builder(this).setTitle("开源许可 · 完整文本随包提供")
                .setItems(titles,(d,w)->worker.execute(()->{
                    try(InputStream in=getAssets().open(files[w]);ByteArrayOutputStream out=new ByteArrayOutputStream()){
                        byte[] bytes=new byte[4096];int n;while((n=in.read(bytes))!=-1){if(out.size()+n>65536)throw new java.io.IOException();out.write(bytes,0,n);}
                        String license=new String(out.toByteArray(),StandardCharsets.UTF_8);
                        postUi(()->message(titles[w],license));
                    }catch(java.io.IOException missing){postUi(()->toast("许可资源读取失败"));}
                })).setNegativeButton("关闭",null).show();
    }

    private void learningDialog() {
        new AlertDialog.Builder(this).setTitle("单次定格截图学习 · Android 14+")
                .setMessage("这会真实截取你所选应用的当前窗口，图片可能包含个人信息；系统安全窗口会拒绝。仅支持 Android 14+ 普通无障碍引擎，不会降级为整屏采集或借用 Shizuku 截屏。\n\n确认后立即暂停自动操作，请在 15 秒内切到已选且非白名单应用；只尝试一次。发现可编辑/密码控件、结构过大或窗口变化时拒绝采集，但不能保证识别所有自绘敏感内容，请只在无隐私页面使用。\n\n图片、候选与预览内触摸轨迹只在内存保留最多 60 秒，不写文件、不上传。返回工具页打开预览；切后台、失焦、锁屏、配置改变或超时会清除。点选只操作图片，保存的是默认禁用的精确文字/ID 规则；坐标仅供观察，不执行坐标点击。\n\n当前状态："+AdAccessibilityService.learningStatus())
                .setNegativeButton("取消",null)
                .setNeutralButton("打开已有预览",(d,w)->openLearningPreview())
                .setPositiveButton("同意单次采集并暂停",(d,w)->{store.setMaster(false);toast(AdAccessibilityService.armLearningCapture());render();}).show();
    }
    private void openLearningPreview() {
        if(!io.github.adkiller.learning.LearningBuffer.available()){toast("没有有效定格，请重新单次采集");return;}
        startActivity(new Intent(this,LearningActivity.class));
    }

    private void toolsDialog() {
        LinearLayout body=column();
        action(body,"≡","定格截图与点选学习","Android 14+ · 单次确认、自动暂停、内存预览与禁用规则草稿","打开",this::learningDialog);
        divider(body);
        action(body,"≡","打开定格预览","返回本页后手动打开；60 秒有效，不自动弹窗","预览",this::openLearningPreview);
        divider(body);
        action(body,"≡","GKD 选择器语法检查","GPL-3.0 参考编译器；仅诊断，不代表完整订阅可执行","检查",this::selectorDiagnosticDialog);
        divider(body);
        action(body,"i","外部调用接口","仅暂停 / 打开管理页；不接受规则、坐标、返回或启用命令","说明",()->message("外部调用 · 安全边界", "支持显式 Activity Intent，组件 io.github.adkiller/.ui.ControlActivity\n\n暂停：io.github.adkiller.action.PAUSE\n打开管理页：io.github.adkiller.action.OPEN\n\n不读取附加参数，不接受 URI，不返回配置或历史。暂停接口可被其他应用调用，因此其他应用可能使净启暂停；只有你在本应用中手动操作才能重新开启。不提供远程点击、奖励退出或规则导入接口。"));
        divider(body);
        action(body,"≡","最近导入兼容性报告","只保存来源元数据、数量和跳过原因，不保存整份订阅","查看",()->message("导入报告",local().getString("lastImportReport","尚无报告")));
        divider(body);
        action(body,"i","诊断","只显示本机权限与计数，不上传","查看",()->{
            Config c=store.load();
            message("本地诊断","净启 "+io.github.adkiller.BuildConfig.VERSION_NAME+"\nAndroid API "+Build.VERSION.SDK_INT+"\n无障碍："+accessibilityEnabled()+"\nShizuku："+shizukuStatus()+"\n总开关："+c.master+"\n特权引擎："+c.privileged+"\n已选应用："+c.enabledApps.size()+" / 白名单："+c.whitelist.size()+"\n规则："+c.rules.size()+" / 视频应用："+c.videoApps.size()+"\n通知允许："+getSystemService(android.app.NotificationManager.class).areNotificationsEnabled()+"\n\n没有真机耗电测量，不推断保活成功。");
        });
        divider(body);
        action(body,"i","低功耗扫描统计","匿名、仅内存 256 次；CPU / 墙钟 P50/P95，不是电池耗电测量","查看",()->message("扫描统计", "按最后到达的层级分组，耗时包括该次前置扫描，不是单层推理耗时。重启服务会清空。\n\n普通引擎\n"+AdAccessibilityService.performanceReport()+"\n\nShizuku 引擎\n"+io.github.adkiller.service.EngineHostService.performanceReport()));
        action(body,"×","清除扫描统计","不影响规则与权限","清除",()->{AdAccessibilityService.clearPerformance();io.github.adkiller.service.EngineHostService.clearPerformance();toast("已清除扫描统计");});
        divider(body);
        action(body,"≡","采集一次结构快照","仅普通无障碍引擎；15 秒内切到已选应用。无截图、文字或输入内容","采集",()->{
            new AlertDialog.Builder(this).setTitle("采集结构快照？").setMessage("只保存包名、节点数与窗口尺寸，不读取/保存页面文字、图片或输入。仅本机最近一份；不会自动共享。确认后请在 15 秒内切到已选、非白名单应用，总开关需开启。特权模式暂不支持。")
                    .setNegativeButton("取消",null).setPositiveButton("准备采集",(d,w)->toast(AdAccessibilityService.armSnapshot()?"请在 15 秒内切换目标应用":"普通引擎未运行，未采集")).show();
        });
        divider(body);
        action(body,"≡","最近结构快照","仅保留一份，可清除；不是完整 GKD 快照","查看",()->message("最近结构快照",local().getString("structureSnapshot","尚无快照")));
        divider(body);
        toggleRow(body,"窗口切换日志","仅普通引擎、已选应用，总开关开启时记录包名/事件类型/时间，最多 100 条",local().getBoolean("windowLogging",false),v->local().edit().putBoolean("windowLogging",v).apply());
        action(body,"≡","查看窗口日志","没有页面文字或所有内容事件流","查看",()->message("窗口事件日志",local().getString("windowEvents","[]")));
        divider(body);
        action(body,"×","清除工具数据","清除定格、结构快照与窗口日志；保留规则","清除",()->{AdAccessibilityService.clearLearningCapture();local().edit().remove("structureSnapshot").remove("windowEvents").remove("lastImportReport").apply();toast("已清除");});
        marginAdd(body,text("网络调试服务、Cookie 上传、界面/事件信息悬浮窗、触摸轨迹与完整多语言尚未实现。外部调用仅支持安全暂停/打开管理页，不允许静默启用或执行动作。本版不增加联网权限或收集 GitHub Cookie，不用占位开关冒充能力。",13,MUTED,false),20);
        new AlertDialog.Builder(this).setTitle("工具").setView(dialogBody(body)).setPositiveButton("完成",null).show();
    }

    // Small native UI toolkit: consistent spacing, large touch targets, no external resources.
    private LinearLayout column() { LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private LinearLayout row() { LinearLayout v = new LinearLayout(this); v.setBaselineAligned(false); v.setOrientation(LinearLayout.HORIZONTAL); v.setGravity(Gravity.CENTER_VERTICAL); return v; }
    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(color);
        view.setIncludeFontPadding(false); view.setLineSpacing(dp(3), 1); if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return view;
    }
    private GradientDrawable round(int color, int radius) { GradientDrawable bg = new GradientDrawable(); bg.setColor(color); bg.setCornerRadius(dp(radius)); return bg; }
    private LinearLayout card() { LinearLayout c = column(); c.setPadding(dp(18), dp(18), dp(18), dp(18)); c.setBackground(round(SURFACE, 20)); c.setElevation(dp(1)); return c; }
    private void heading(String title, String subtitle) {
        String label = page == 0 ? "概览" : page == 1 ? "应用" : page == 2 ? "规则" : "设置";
        String detail = page == 0 ? "少一点打扰，多一点专注。" : page == 1 ? "只在你允许的地方生效。" : page == 2 ? "规则透明，行为可控。" : "权限、隐私与执行方式。";
        content.addView(text(label, 28, INK, true));
        marginAdd(content, text(detail, 14, MUTED, false), 8);
        View gap = new View(this); content.addView(gap, new LinearLayout.LayoutParams(1, dp(24)));
    }
    private void section(String title, String subtitle) {
        LinearLayout group = column(); group.addView(text(title, 17, INK, true));
        if (!subtitle.isEmpty()) marginAdd(group, text(subtitle, 12, MUTED, false), 5);
        marginAdd(content, group, 24);
        View gap = new View(this); content.addView(gap, new LinearLayout.LayoutParams(1, dp(12)));
    }
    private void footnote(String value) { TextView note = text(value, 13, MUTED, false); note.setLineSpacing(dp(4), 1); marginAdd(content, note, 20); }
    private void divider(LinearLayout parent) {
        View line = new View(this); line.setBackgroundColor(LINE); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
        lp.topMargin = dp(15); lp.bottomMargin = dp(15); parent.addView(line, lp);
    }
    private LinearLayout stat(String value, String label) {
        LinearLayout v = card(); v.setPadding(dp(12), dp(18), dp(12), dp(18));
        v.addView(text(value, 24, INK, true)); marginAdd(v, text(label, 12, MUTED, false), 6); return v;
    }
    private LinearLayout.LayoutParams weighted(int width, float weight) { return new LinearLayout.LayoutParams(width, -2, weight); }
    private void marginAdd(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2); params.topMargin = dp(top); parent.addView(child, params);
    }
    private TextView button(String label, boolean primary, Runnable click) {
        TextView b = text(label, 13, primary ? ON_ACCENT : GREEN, true); b.setGravity(Gravity.CENTER);
        b.setPadding(dp(12), dp(13), dp(12), dp(13)); b.setMinHeight(dp(48)); b.setBackground(round(primary ? GREEN : PALE, 13));
        b.setOnClickListener(v -> click.run()); UiMotion.touch(b); return b;
    }
    private ImageView icon(int resource, int color) {
        ImageView image = new ImageView(this); image.setImageResource(resource);
        image.setImageTintList(android.content.res.ColorStateList.valueOf(color));
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); return image;
    }
    private void action(LinearLayout parent, String symbol, String title, String subtitle, String verb, Runnable click) {
        LinearLayout item = row(); item.setMinimumHeight(dp(56));
        int resource = symbol.equals("S") || symbol.equals("A") ? R.drawable.ic_bolt : symbol.equals("02") ? R.drawable.ic_apps
                : symbol.equals("≡") ? R.drawable.ic_rules : R.drawable.ic_info;
        ImageView leading = icon(resource, GREEN);
        item.addView(leading, new LinearLayout.LayoutParams(dp(24), dp(24)));
        LinearLayout labels = column(); labels.setPadding(dp(14), dp(4), dp(10), dp(4));
        labels.addView(text(title, 16, INK, true)); marginAdd(labels, text(subtitle, 13, MUTED, false), 6);
        item.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        item.addView(icon(R.drawable.ic_chevron, MUTED), new LinearLayout.LayoutParams(dp(16), dp(20)));
        item.setOnClickListener(v -> click.run()); UiMotion.touch(item);
        item.setContentDescription(title + "，" + subtitle + "，" + verb); parent.addView(item);
    }
    private interface OnToggle { void change(boolean checked); }
    private void toggleRow(LinearLayout parent, String title, String subtitle, boolean checked, OnToggle action) {
        LinearLayout row = row(); LinearLayout labels = column(); labels.setPadding(0, 0, dp(10), 0);
        labels.addView(text(title, 16, INK, true)); marginAdd(labels, text(subtitle, 13, MUTED, false), 5);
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
        final Drawable icon;
        AppEntry(String label, String pkg) { this(label, pkg, null); }
        AppEntry(String label, String pkg, Drawable icon) { this.label = label.isEmpty() ? pkg : label; this.pkg = pkg; this.icon = icon; }
    }
}
