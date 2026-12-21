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
    private boolean appsComplete;
    private String appFilter = "";
    private long lastSwitchClick = -1000;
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
            toast(result == PackageManager.PERMISSION_GRANTED ? getString(R.string.permission_shizuku_granted) : getString(R.string.permission_shizuku_denied));
            if (pendingPrivileged && result == PackageManager.PERMISSION_GRANTED) selectEngine(true);
            pendingPrivileged = false;
            refreshSettings();
        }
    };

    @Override public void onCreate(Bundle state) {
        applyAppearance();
        super.onCreate(state);
        RecentsVisibility.apply(this, RecentsVisibility.enabled(this));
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
        RecentsVisibility.apply(this, RecentsVisibility.enabled(this));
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
        nav.setPadding(dp(8), dp(6), dp(8), dp(6)); nav.setElevation(dp(1)); nav.setBaselineAligned(false);
        String[] labels = {getString(R.string.nav_home),getString(R.string.nav_apps),getString(R.string.nav_rules),getString(R.string.nav_settings)};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_apps, R.drawable.ic_rules, R.drawable.ic_settings};
        int[] ids = {R.id.nav_home, R.id.nav_apps, R.id.nav_rules, R.id.nav_settings};
        for (int i = 0; i < labels.length; i++) {
            int target = i;
            LinearLayout tab = column(); tab.setId(ids[i]); tab.setGravity(Gravity.CENTER);
            tab.setMinimumHeight(dp(64)); tab.setPadding(dp(4), dp(8), dp(4), dp(8));
            ImageView icon = icon(icons[i], MUTED); tab.addView(icon, new LinearLayout.LayoutParams(dp(23), dp(23)));
            TextView label = text(labels[i], 13, MUTED, false); marginAdd(tab, label, 4); label.setGravity(Gravity.CENTER);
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
        Config config=store.load();
        boolean authorized=config.privileged?shizukuAuthorized():accessibilityEnabled();
        boolean active=config.master && authorized && store.consented() && (!config.privileged || EngineHostService.running);
        io.github.adkiller.core.QuickStartPlan.Step step=io.github.adkiller.core.QuickStartPlan.next(
                config.master,effectiveCount(config),hasEnabledRules(config),store.consented(),authorized);
        heading(getString(R.string.home_toggle),getString(R.string.home_subtitle));
        LinearLayout hero=card();hero.setPadding(dp(24),dp(24),dp(24),dp(24));
        TextView state=text(active?getString(R.string.home_active):config.master?getString(R.string.home_preparing):getString(R.string.home_paused),15,GREEN,true);
        state.setId(R.id.home_state);hero.addView(state);
        marginAdd(hero,text(getString(config.master?R.string.start_running_title:R.string.start_ready_title),28,INK,true),12);
        marginAdd(hero,text(getString(config.bulkScopeConfirmed?R.string.bulk_snapshot_summary:R.string.bulk_summary),16,MUTED,false),12);
        android.widget.Button start=new android.widget.Button(this);start.setId(R.id.master_toggle);
        start.setText(getString(config.master?R.string.start_pause:R.string.bulk_start));start.setAllCaps(false);
        start.setTextSize(18);start.setTypeface(Typeface.DEFAULT,Typeface.BOLD);start.setTextColor(ON_ACCENT);
        start.setBackground(round(GREEN,16));start.setMinHeight(dp(60));start.setPadding(dp(20),dp(16),dp(20),dp(16));
        start.setContentDescription(getString(R.string.home_toggle_accessibility));start.setSelected(config.master);
        start.setOnClickListener(view->startFromHome());UiMotion.touch(start);marginAdd(hero,start,24);
        TextView next=text(getString(!config.master && !config.bulkScopeConfirmed?R.string.bulk_first_hint:startHint(step)),14,MUTED,false);next.setId(R.id.home_next_step);marginAdd(hero,next,12);
        if(!config.master){
            TextView selected=button(getString(R.string.bulk_selected_only),false,this::startSelectedFromHome);
            selected.setId(R.id.home_start_selected);marginAdd(hero,selected,12);
        }
        content.addView(hero);
        if (!config.privileged && accessibilityEnabled()) {
            io.github.adkiller.core.KeepAliveNotice.Battery battery =
                    io.github.adkiller.core.KeepAliveNotice.battery(batteryExempt());
            LinearLayout keep = card(); keep.setId(R.id.home_keepalive_card); keep.setPadding(dp(20), dp(16), dp(20), dp(16));
            keep.addView(text(getString(R.string.home_access_enabled), 16, GREEN, true));
            int batteryText = battery == io.github.adkiller.core.KeepAliveNotice.Battery.OPTIMIZED ? R.string.home_battery_optimized
                    : battery == io.github.adkiller.core.KeepAliveNotice.Battery.UNOPTIMIZED ? R.string.home_battery_unoptimized : R.string.home_battery_unknown;
            marginAdd(keep, text(getString(batteryText), 18, INK, true), 10);
            if (io.github.adkiller.core.KeepAliveNotice.showRequestAction(battery)) {
                TextView request = button(getString(R.string.home_battery_action), false, () -> AdAccessibilityService.requestKeepAlive(this));
                request.setId(R.id.home_battery_action);
                marginAdd(keep, request, 12);
                marginAdd(keep, text(getString(R.string.home_battery_unoptimized_hint), 13, MUTED, false), 8);
            } else if (battery == io.github.adkiller.core.KeepAliveNotice.Battery.OPTIMIZED) {
                marginAdd(keep, text(getString(R.string.home_battery_optimized_hint), 13, MUTED, false), 8);
            }
            marginAdd(content, keep, 20);
        }

        LinearLayout setup=card();setup.setPadding(dp(20),dp(6),dp(20),dp(6));
        action(setup,"02",getString(R.string.start_apps_title),getString(R.string.start_apps_count,effectiveCount(config)),getString(R.string.common_select),()->{page=1;render();});
        divider(setup);
        action(setup,"≡",getString(R.string.start_rules_title),getString(config.builtin?R.string.start_rules_default:R.string.start_rules_custom),getString(R.string.common_view),()->{page=2;render();});
        divider(setup);
        action(setup,"S",getString(R.string.home_engine),config.privileged?getString(R.string.home_shizuku_choice):getString(R.string.home_accessibility_choice),getString(R.string.common_manage),this::shizukuDialog);
        marginAdd(content,setup,20);

        // Stored diagnostics stay visible but are not a readiness/authorization token.
        footnote(config.privileged?getString(R.string.home_shizuku)+EngineStatusUi.text(this,store.engineStatus())
                :getString(R.string.home_accessibility)+(authorized?getString(R.string.status_authorized):getString(R.string.status_not_authorized)));
        LinearLayout summary=row();summary.setGravity(Gravity.TOP);
        summary.addView(stat(String.valueOf(store.today()),getString(R.string.home_confirmed_today)),weighted(0,1));
        LinearLayout.LayoutParams gap=weighted(0,1);gap.leftMargin=dp(12);
        summary.addView(stat(String.valueOf(config.whitelist.size()),getString(R.string.home_allowlist)),gap);
        marginAdd(content,summary,20);
        TextView safety=button(getString(R.string.start_safety_details),false,this::safetyDialog);marginAdd(content,safety,16);
        footnote(getString(R.string.home_stats_note));
    }

    private boolean hasEnabledRules(Config config){
        if(config.builtin || config.biliPause)return true;
        for(String pkg:config.videoApps)if(config.enabledApps.contains(pkg) && !config.whitelist.contains(pkg))return true;
        for(Rule rule:config.rules)if(rule.enabled && config.enabledApps.contains(rule.packageName) && !config.whitelist.contains(rule.packageName))return true;
        return false;
    }
    private int startHint(io.github.adkiller.core.QuickStartPlan.Step step){
        switch(step){
            case PAUSE:return R.string.start_hint_pause;
            case CHOOSE_APPS:return R.string.start_hint_apps;
            case CHOOSE_RULES:return R.string.start_hint_rules;
            case CONSENT:return R.string.start_hint_consent;
            case AUTHORIZE:return R.string.start_hint_permission;
            default:return R.string.start_hint_ready;
        }
    }
    private void startFromHome(){
        Config config=store.load();
        if(config.master){store.setMaster(false);render();return;}
        if(!config.bulkScopeConfirmed){bulkAppsDialog(true);return;}
        startSelectedFromHome();
    }
    private void startSelectedFromHome(){
        Config config=store.load();
        if(config.master){store.setMaster(false);render();return;}
        if(effectiveCount(config)==0){page=1;render();toast(getString(R.string.select_app_first));return;}
        if(!hasEnabledRules(config)){page=2;render();toast(getString(R.string.start_hint_rules));return;}
        enableMaster();
    }
    private AlertDialog bulkAppsDialog(boolean startAfter){
        if(!appsLoaded || !appsComplete){toast(getString(R.string.bulk_unavailable));return null;}
        java.util.List<String> visible=new ArrayList<>();for(AppEntry app:apps)visible.add(app.pkg);
        Config before=store.load();final int count;
        try{count=io.github.adkiller.core.BulkAppSelection.additions(visible,getPackageName(),before).size();}
        catch(IllegalArgumentException invalid){toast(getString(R.string.bulk_unavailable));return null;}
        return new AlertDialog.Builder(this).setTitle(getString(R.string.bulk_title))
                .setMessage(getString(R.string.bulk_notice,count))
                .setNegativeButton(getString(R.string.common_cancel),null)
                .setPositiveButton(getString(startAfter?R.string.bulk_confirm_start:R.string.bulk_confirm),(dialog,which)->{
                    Config latest=store.load();
                    if(latest.localRevision!=before.localRevision){toast(getString(R.string.bulk_changed));return;}
                    try{
                        io.github.adkiller.core.BulkAppSelection.apply(visible,getPackageName(),latest);
                        store.save(latest);
                    }catch(IllegalArgumentException invalid){toast(getString(R.string.bulk_unavailable));return;}
                    render();if(startAfter)enableMaster();
                }).show();
    }

    private int effectiveCount(Config c) { HashSet<String> enabled = new HashSet<>(c.enabledApps); enabled.removeAll(c.whitelist); return enabled.size(); }

    private void enableMaster() {
        if (!store.consented()) { consentDialog(this::enableMaster); return; }
        if (store.load().privileged && !shizukuAuthorized()) { shizukuDialog(); return; }
        if (!store.load().privileged && !accessibilityEnabled()) {
            new AlertDialog.Builder(this).setTitle(getString(R.string.authorization_needed))
                    .setMessage(getString(R.string.authorization_how))
                    .setNegativeButton(getString(R.string.common_not_now), null).setPositiveButton(getString(R.string.common_open_settings), (d, w) -> accessibilitySettings()).show();
            return;
        }
        if (effectiveCount(store.load()) == 0) { toast(getString(R.string.select_app_first)); page = 1; render(); return; }
        store.setMaster(true);
        if (store.load().privileged) {
            try { EngineHostService.start(this); }
            catch (RuntimeException unavailable) { store.setMaster(false); toast(getString(R.string.engine_start_failed)); }
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 30);
        }
        render();
    }

    private void showConsent() {
        if (store.consented()) accessibilitySettings(); else consentDialog(this::accessibilitySettings);
    }

    private AlertDialog consentDialog(Runnable next) {
        return new AlertDialog.Builder(this).setTitle(getString(R.string.consent_title))
                .setMessage(getString(R.string.consent_body))
                .setNegativeButton(getString(R.string.consent_decline), (d, w) -> { store.setMaster(false); render(); })
                .setPositiveButton(getString(R.string.consent_accept), (d, w) -> { store.consent(); next.run(); }).show();
    }

    private void accessibilitySettings() {
        try {
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            intent.putExtra(":settings:fragment_args_key", new ComponentName(this, AdAccessibilityService.class).flattenToString());
            startActivity(intent);
        } catch (RuntimeException error) { toast(getString(R.string.settings_open_failed)); }
    }

    private Boolean batteryExempt() {
        try { return getSystemService(android.os.PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()); }
        catch (RuntimeException unknown) { return null; }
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
        heading(getString(R.string.nav_apps), getString(R.string.apps_title));
        LinearLayout intro = card();
        intro.addView(text(getString(R.string.apps_default), 15, GREEN, true));
        marginAdd(intro, text(getString(R.string.apps_hint), 12, MUTED, false), 8);
        marginAdd(intro,button(getString(R.string.bulk_refresh),false,()->bulkAppsDialog(false)),12);
        content.addView(intro);
        EditText search = input(getString(R.string.apps_search), appFilter);
        search.setSingleLine(true);
        marginAdd(content, search, 16);
        TextView manual = button(getString(R.string.apps_add), false, this::manualPackage);
        marginAdd(content, manual, 12);
        appRows = column();
        marginAdd(content, appRows, 14);
        fillApps();
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { appFilter = s.toString(); fillApps(); }
            @Override public void afterTextChanged(Editable e) {}
        });
        footnote(getString(R.string.apps_visibility));
    }

    private void loadApps() {
        worker.execute(() -> {
            List<AppEntry> loaded = new ArrayList<>();boolean complete=false;
            try {
                Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
                HashSet<String> seen = new HashSet<>();
                for (ResolveInfo info : getPackageManager().queryIntentActivities(launcher, 0)) {
                    String pkg = info.activityInfo.packageName;
                    if (!pkg.equals(getPackageName()) && seen.add(pkg)) loaded.add(new AppEntry(info.loadLabel(getPackageManager()).toString(), pkg, info.loadIcon(getPackageManager())));
                }
                loaded.sort(Comparator.comparing(a -> a.label, java.text.Collator.getInstance(getResources().getConfiguration().getLocales().get(0))));
                complete=true;
            } catch (RuntimeException ignored) { /* Manual package entry remains available. */ }
            final boolean catalogComplete=complete;
            main.post(() -> {
                if (isDestroyed()) return;
                apps.clear(); apps.addAll(loaded); appsLoaded = true;appsComplete=catalogComplete;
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
            String status = c.whitelist.contains(app.pkg) ? getString(R.string.home_allowlist) : c.enabledApps.contains(app.pkg) ? getString(R.string.status_enabled) : getString(R.string.status_disabled);
            final TextView state = text(status + "  ›", 12, c.enabledApps.contains(app.pkg) && !c.whitelist.contains(app.pkg) ? GREEN : MUTED, true);
            row.addView(state);
            final boolean wasEnabled = c.enabledApps.contains(app.pkg);
            final Switch quick = new Switch(this);
            quick.setMinHeight(dp(48));
            quick.setPadding(dp(6), 0, dp(6), 0);
            quick.setContentDescription(getString(R.string.apps_quick_toggle, app.label));
            quick.setChecked(wasEnabled);
            quick.setOnClickListener(v -> { lastSwitchClick = android.os.SystemClock.uptimeMillis(); });
            quick.setOnCheckedChangeListener((v, checked) -> {
                Config latest = store.load();
                latest.bulkScopeConfirmed = false;
                latest.enabledApps.remove(app.pkg);
                if (checked) { latest.whitelist.remove(app.pkg); latest.enabledApps.add(app.pkg); }
                try { store.save(latest); }
                catch (IllegalArgumentException tooLarge) { v.setChecked(!checked); toast(getString(R.string.apps_save_failed)); return; }
                String newStatus = latest.whitelist.contains(app.pkg) ? getString(R.string.home_allowlist)
                        : latest.enabledApps.contains(app.pkg) ? getString(R.string.status_enabled) : getString(R.string.status_disabled);
                state.setText(newStatus + "  ›");
                state.setTextColor(latest.enabledApps.contains(app.pkg) && !latest.whitelist.contains(app.pkg) ? GREEN : MUTED);
            });
            row.addView(quick, new LinearLayout.LayoutParams(dp(56), dp(48)));
            item.addView(row);
            item.setOnClickListener(v -> {
                if (android.os.SystemClock.uptimeMillis() - lastSwitchClick < 800) return;
                packageDialog(app.pkg, app.label);
            });
            UiMotion.touch(item);
            item.setContentDescription(getString(R.string.apps_description,app.label,status));
            marginAdd(appRows, item, 8);
            count++;
        }
        if (count == 0) {
            LinearLayout empty = card();
            empty.addView(text(appsLoaded ? getString(R.string.apps_none) : getString(R.string.apps_loading), 15, INK, true));
            marginAdd(empty, text(getString(R.string.apps_empty_hint), 12, MUTED, false), 8);
            appRows.addView(empty);
        }
    }

    private AlertDialog packageDialog(String pkg, String label) {
        Config c = store.load();
        int selected = c.whitelist.contains(pkg) ? 2 : c.enabledApps.contains(pkg) ? 1 : 0;
        return new AlertDialog.Builder(this).setTitle(label).setSingleChoiceItems(new String[]{getString(R.string.apps_ignore), getString(R.string.apps_enable), getString(R.string.apps_allow)}, selected, (dialog, which) -> {
            Config latest = store.load(); latest.bulkScopeConfirmed=false;latest.enabledApps.remove(pkg); latest.whitelist.remove(pkg);
            if (which == 1) latest.enabledApps.add(pkg);
            if (which == 2) latest.whitelist.add(pkg);
            if(which!=1)latest.advancedApps.remove(pkg);
            store.save(latest); dialog.dismiss(); fillApps();
        }).setNegativeButton(getString(R.string.common_cancel), null).show();
    }

    private void manualPackage() {
        EditText value = input(getString(R.string.apps_example), "");
        LinearLayout form = column(); form.setPadding(dp(24), dp(12), dp(24), 0); form.addView(value);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(getString(R.string.apps_manual_title)).setView(form)
                .setNegativeButton(getString(R.string.common_cancel), null).setPositiveButton(getString(R.string.common_continue), null).create();
        dialog.setOnShowListener(v -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
            String pkg = value.getText().toString().trim();
            if (!Rule.validPackage(pkg)) { value.setError(getString(R.string.apps_invalid)); return; }
            dialog.dismiss(); packageDialog(pkg, pkg);
        }));
        dialog.show();
    }

    private void rulesPage() {
        Config c = store.load();
        heading(getString(R.string.nav_rules), getString(R.string.rules_title));
        LinearLayout builtin = card();
        toggleRow(builtin, getString(R.string.rules_builtin), getString(R.string.rules_builtin_hint), c.builtin, checked -> {
            Config latest = store.load(); latest.builtin = checked; store.save(latest);
        });
        divider(builtin);
        builtin.addView(text(getString(R.string.rules_builtin_scope), 12, MUTED, false));
        content.addView(builtin);
        LinearLayout pause = card();
        toggleRow(pause, getString(R.string.rules_bili), getString(R.string.rules_bili_hint), c.biliPause, checked -> {
            if (!checked) { Config latest = store.load(); latest.biliPause = false; store.save(latest); return; }
            new AlertDialog.Builder(this).setTitle(getString(R.string.bili_confirm))
                    .setMessage(getString(R.string.bili_body))
                    .setNegativeButton(getString(R.string.common_cancel), (d, w) -> render())
                    .setOnCancelListener(d -> render())
                    .setPositiveButton(getString(R.string.bili_enable_pause), (d, w) -> {
                        Config latest = store.load(); latest.biliPause = true; latest.master = false;
                        latest.enabledApps.add(io.github.adkiller.core.PausePolicy.PACKAGE); store.save(latest); render();
                        toast(getString(R.string.bili_enabled));
                    }).show();
        });
        marginAdd(pause, button(getString(R.string.bili_sources), false, this::pauseEvidenceDialog), 12);
        marginAdd(content, pause, 14);
        LinearLayout video = card();
        action(video, "S", getString(R.string.rules_video), getString(R.string.rules_video_state,c.videoApps.size(),getString(c.manualExit?R.string.status_on:R.string.status_off)), getString(R.string.nav_settings), this::videoDialog);
        marginAdd(content, video, 14);
        LinearLayout advanced=card();
        action(advanced,"S",getString(R.string.advanced_title),getString(R.string.advanced_count,c.advancedApps.size()),getString(R.string.common_select),this::advancedDialog);
        marginAdd(content,advanced,14);
        LinearLayout fullSemantics=card();
        action(fullSemantics,"S",getString(R.string.full_semantics_title),getString(c.fullSemantics?R.string.full_semantics_state_on:R.string.full_semantics_state_off),getString(R.string.common_select),this::fullSemanticsDialog);
        marginAdd(content,fullSemantics,14);
        LinearLayout tools = row();
        tools.addView(button(getString(R.string.rules_new), true, () -> ruleEditor(null)), weighted(0, 1));
        LinearLayout.LayoutParams gap = weighted(0, 1); gap.leftMargin = dp(10);
        tools.addView(button(getString(R.string.rules_transfer), false, this::transferDialog), gap);
        marginAdd(content, tools, 14);
        section(getString(R.string.rules_mine), getString(R.string.rules_count,c.rules.size()));
        if (c.rules.isEmpty()) {
            LinearLayout empty = card();
            ImageView symbol = icon(R.drawable.ic_rules, GREEN);
            LinearLayout.LayoutParams illustration = new LinearLayout.LayoutParams(dp(36), dp(36)); illustration.gravity = Gravity.CENTER_HORIZONTAL;
            empty.addView(symbol, illustration);
            TextView title = text(getString(R.string.rules_empty), 16, INK, true); title.setGravity(Gravity.CENTER); empty.addView(title);
            TextView hint = text(getString(R.string.rules_empty_hint), 12, MUTED, false); hint.setGravity(Gravity.CENTER);
            marginAdd(empty, hint, 10); content.addView(empty);
        }
        final int pageSize=25;
        rulePage=Math.max(0,Math.min(rulePage,Math.max(0,(c.rules.size()-1)/pageSize)));
        int from=rulePage*pageSize, until=Math.min(c.rules.size(),from+pageSize);
        if(!c.rules.isEmpty()) {
            LinearLayout pages=row();
            pages.addView(button(getString(R.string.rules_previous),false,()->{rulePage=Math.max(0,rulePage-1);render();scroll.post(()->scroll.scrollTo(0,0));}),weighted(0,1));
            TextView index=text((rulePage+1)+" / "+Math.max(1,(c.rules.size()+pageSize-1)/pageSize),13,MUTED,false);index.setGravity(Gravity.CENTER);pages.addView(index,weighted(0,1));
            pages.addView(button(getString(R.string.rules_next),false,()->{rulePage++;render();scroll.post(()->scroll.scrollTo(0,0));}),weighted(0,1));
            marginAdd(content,pages,12);
        }
        for (int ruleIndex=from;ruleIndex<until;ruleIndex++) {
            Rule rule=c.rules.get(ruleIndex);
            LinearLayout item = card();
            toggleRow(item, rule.label, rule.packageName + (rule.gkd != null ? (rule.gkd.reference ? (rule.gkd.compound ? (rule.gkd.timing!=null ? getString(R.string.rules_timing_mode) : getString(R.string.rules_compound_mode)) : getString(R.string.rules_tree_mode)) : getString(R.string.rules_single_mode)) : rule.textOnly ? getString(R.string.rules_text_mode) : getString(R.string.rules_description_mode))
                    + (rule.gkd!=null && rule.gkd.sharing!=null && rule.gkd.sharing.sourceOrdered?getString(R.string.rules_sharing_source_mode):""), rule.enabled, checked -> {
                Config latest = store.load();
                for (int i = 0; i < latest.rules.size(); i++) if (latest.rules.get(i).id.equals(rule.id)) {
                    latest.rules.set(i, new Rule(rule.id, rule.packageName, rule.label, rule.viewId, checked, rule.textOnly, rule.gkd)); break;
                }
                store.save(latest);
            });
            if (!rule.viewId.isEmpty()) marginAdd(item, text(rule.viewId, 10, MUTED, false), 6);
            marginAdd(item, button(getString(R.string.rules_edit_delete), false, () -> ruleEditor(rule)), 10);
            marginAdd(content, item, 10);
        }
        footnote(getString(R.string.rules_matching_scope));
    }

    private void pauseEvidenceDialog() {
        TextView evidence = text(getString(R.string.bili_evidence), 14, INK, false);
        evidence.setPadding(dp(24), dp(14), dp(24), dp(20)); evidence.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this); scroll.addView(evidence);
        new AlertDialog.Builder(this).setTitle(getString(R.string.bili_evidence_title)).setView(scroll).setPositiveButton(getString(R.string.common_learn_more), null).show();
    }

    private AlertDialog ruleEditor(Rule original) {
        if (original != null && original.gkd != null) {
            return new AlertDialog.Builder(this).setTitle(getString(R.string.rule_readonly))
                    .setMessage(original.packageName + "\n" + original.gkd.description() + (original.gkd.order==null?"":getString(R.string.rules_order_hint,original.gkd.order.value)) + (original.gkd.queryScope==null?"":getString(original.gkd.queryScope.matchRoot?R.string.rules_match_root_true_hint:R.string.rules_match_root_false_hint)) + (original.gkd.versionName==null?"":getString(original.gkd.versionName.patternSchema?R.string.rules_version_pattern_hint:R.string.rules_version_name_hint)) + (original.gkd.versionCode==null?"":getString(R.string.rules_version_code_hint)) + (original.gkd.activityScope==null?"":getString(R.string.rules_activity_prefix_hint)) + (original.gkd.prerequisites==null?"":getString(R.string.rules_prerequisites_hint)) + (original.gkd.sharing!=null && original.gkd.sharing.sourceOrdered?getString(R.string.rules_sharing_source_hint):"") + getString(R.string.rule_readonly_hint))
                    .setNegativeButton(getString(R.string.common_close),null).setPositiveButton(getString(R.string.rule_delete_this),(d,w)->new AlertDialog.Builder(this).setTitle(getString(R.string.rule_delete_question))
                        .setNegativeButton(getString(R.string.common_cancel),null).setPositiveButton(getString(R.string.common_delete),(a,b)->{Config c=store.load();c.rules.removeIf(r->r.id.equals(original.id));store.save(c);render();}).show()).show();
        }
        LinearLayout form = column(); form.setPadding(dp(24), dp(10), dp(24), dp(8));
        EditText pkg = input(getString(R.string.rule_package_hint), original == null ? "" : original.packageName);
        EditText label = input(getString(R.string.rule_text_hint), original == null ? "" : original.label);
        EditText id = input(getString(R.string.rule_id_hint), original == null ? "" : original.viewId);
        pkg.setId(R.id.rule_package);label.setId(R.id.rule_text);id.setId(R.id.rule_view_id);
        form.addView(text(getString(R.string.rule_package_label), 12, MUTED, true)); marginAdd(form, pkg, 6);
        marginAdd(form, text(getString(R.string.rule_text_label), 12, MUTED, true), 14); marginAdd(form, label, 6);
        marginAdd(form, text(getString(R.string.rule_id_label), 12, MUTED, true), 14); marginAdd(form, id, 6);
        marginAdd(form, text(getString(R.string.rule_authorization_hint), 12, MUTED, false), 14);
        ScrollView scroll = new ScrollView(this); scroll.addView(form);
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(original == null ? getString(R.string.rule_new_title) : getString(R.string.rule_edit_title))
                .setView(scroll).setNegativeButton(getString(R.string.common_cancel), null).setPositiveButton(getString(R.string.common_save), null);
        if (original != null) builder.setNeutralButton(getString(R.string.common_delete), (d, w) -> {
            new AlertDialog.Builder(this).setTitle(getString(R.string.rule_delete_confirm)).setMessage(original.label + "\n" + original.packageName)
                    .setNegativeButton(getString(R.string.common_cancel), null).setPositiveButton(getString(R.string.common_delete), (confirm, which) -> {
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
                if (c.rules.size() >= Config.MAX_RULES) { toast(getString(R.string.rule_capacity)); return; }
                c.rules.add(result); store.save(c); dialog.dismiss(); render();
            } catch (Rule.ValidationException invalid) {
                switch(invalid.field){
                    case PACKAGE:pkg.setError(getString(R.string.rule_error_package));break;
                    case TEXT:label.setError(getString(R.string.rule_error_text));break;
                    case VIEW_ID:id.setError(getString(R.string.rule_error_id));break;
                    default:toast(getString(R.string.rule_error_identity));
                }
            } catch (IllegalArgumentException e) { toast(getString(R.string.rule_save_failed)); }
        }));
        dialog.show();return dialog;
    }

    private void settingsPage() {
        Config c = store.load();
        heading(getString(R.string.nav_settings), getString(R.string.settings_title));
        LinearLayout permissions = card();
        action(permissions, "A", getString(R.string.settings_accessibility), accessibilityEnabled() ? getString(R.string.settings_accessibility_on) : getString(R.string.settings_accessibility_off), getString(R.string.common_manage), this::showConsent);
        divider(permissions);
        action(permissions, "S", getString(R.string.settings_shizuku), shizukuStatus(), getString(R.string.common_view), this::shizukuDialog);
        content.addView(permissions);
        section(getString(R.string.settings_preferences), getString(R.string.settings_optional));
        LinearLayout preferences = card();
        Switch hideRecents = toggleRow(preferences, getString(R.string.settings_hide_recents), getString(R.string.settings_hide_recents_hint),
                RecentsVisibility.enabled(this), checked -> {
            if (!checked) {
                boolean ok = RecentsVisibility.apply(this, false);
                if (!ok) toast(getString(R.string.settings_hide_recents_failed));
                else local().edit().putBoolean(RecentsVisibility.KEY, false).apply();
                render();
            } else {
                new AlertDialog.Builder(this).setTitle(R.string.settings_hide_recents_confirm_title)
                        .setMessage(R.string.settings_hide_recents_confirm_body)
                        .setNegativeButton(R.string.common_cancel, (d, w) -> render())
                        .setOnCancelListener(d -> render())
                        .setPositiveButton(R.string.common_continue, (d, w) -> {
                            if (RecentsVisibility.apply(this, true)) {
                                local().edit().putBoolean(RecentsVisibility.KEY, true).apply();
                            } else toast(getString(R.string.settings_hide_recents_failed));
                            render();
                        }).show();
            }
        });
        hideRecents.setId(R.id.settings_hide_recents_switch);
        divider(preferences);
        action(preferences, "S", getString(R.string.settings_residency), getString(R.string.settings_residency_hint), getString(R.string.nav_settings), this::residencyDialog);
        divider(preferences);
        action(preferences, "i", getString(R.string.settings_appearance), getString(R.string.settings_appearance_hint), getString(R.string.nav_settings), this::appearanceDialog);
        divider(preferences);
        action(preferences,"i",getString(R.string.language_title),getString(R.string.language_summary),getString(R.string.common_select),this::languageDialog);
        divider(preferences);
        action(preferences, "≡", getString(R.string.settings_tools), getString(R.string.settings_tools_hint), getString(R.string.common_open), this::toolsDialog);
        content.addView(preferences);
        section(getString(R.string.settings_data), getString(R.string.settings_local));
        LinearLayout privacy = card();
        toggleRow(privacy, getString(R.string.settings_history), getString(R.string.settings_history_hint), c.logging, checked -> {
            Config latest = store.load(); latest.logging = checked; store.save(latest);
        });
        divider(privacy);
        action(privacy, "≡", getString(R.string.settings_history_view), getString(R.string.settings_history_private), getString(R.string.common_view), this::historyDialog);
        divider(privacy);
        action(privacy, "↺", getString(R.string.settings_history_clear), getString(R.string.settings_history_clear_hint), getString(R.string.common_clear), () -> new AlertDialog.Builder(this)
                .setTitle(getString(R.string.history_clear_question)).setMessage(getString(R.string.history_clear_scope))
                .setNegativeButton(getString(R.string.common_cancel), null).setPositiveButton(getString(R.string.common_clear), (d, w) -> { store.clearHistory(); toast(getString(R.string.history_cleared)); render(); }).show());
        content.addView(privacy);
        section(getString(R.string.settings_network), getString(R.string.settings_network_hint));
        LinearLayout dns=card();
        action(dns,"i","Private DNS · Shizuku",getString(R.string.settings_dns_hint), getString(R.string.common_manage),
                ()->startActivity(new Intent(this,PrivateDnsActivity.class)));
        if(new io.github.adkiller.data.PrivateDnsJournal(this).exists())
            marginAdd(dns,text(getString(R.string.settings_dns_backup),13,MUTED,false),12);
        content.addView(dns);
        section(getString(R.string.settings_safety), getString(R.string.settings_revocable));
        LinearLayout about = card();
        action(about, "i", getString(R.string.settings_references), getString(R.string.settings_references_hint), getString(R.string.common_view), this::researchDialog);
        divider(about);
        action(about, "✓", getString(R.string.settings_safety_info), getString(R.string.settings_safety_hint), getString(R.string.common_read), this::safetyDialog);
        divider(about);
        action(about, "i", getString(R.string.privacy_title), getString(R.string.settings_privacy_hint), getString(R.string.common_read), this::privacyDialog);
        divider(about);
        action(about, "↓", getString(R.string.settings_backup), getString(R.string.settings_backup_hint), getString(R.string.common_manage), this::transferDialog);
        divider(about);
        action(about, "×", getString(R.string.settings_reset), getString(R.string.settings_reset_hint), getString(R.string.common_reset), this::resetDialog);
        content.addView(about);
        action(about,"i",getString(R.string.settings_licenses),getString(R.string.settings_license_hint),getString(R.string.common_view),this::licensesDialog);
        footnote(getString(R.string.educational_notice));
        footnote(getString(R.string.settings_credits,io.github.adkiller.BuildConfig.VERSION_NAME));
    }

    private String shizukuStatus() {
        try {
            if (!Shizuku.pingBinder()) return getString(R.string.shizuku_stopped);
            if (Shizuku.isPreV11()) return getString(R.string.shizuku_old);
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ? getString(R.string.shizuku_authorized_prefix) + (store.load().privileged ? EngineStatusUi.text(this,store.engineStatus()) : getString(R.string.shizuku_can_select)) : getString(R.string.shizuku_not_authorized);
        } catch (RuntimeException unavailable) { return getString(R.string.shizuku_unavailable); }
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
        toast(getString(R.string.engine_selected,getString(privileged?R.string.engine_privileged:R.string.engine_ordinary)));
        render();
    }

    private AlertDialog shizukuDialog() {
        return new AlertDialog.Builder(this).setTitle(getString(R.string.shizuku_title))
                .setMessage(shizukuStatus() + getString(R.string.shizuku_body))
                .setNegativeButton(getString(R.string.common_cancel), null).setNeutralButton(getString(R.string.shizuku_accessibility), (d, w) -> selectEngine(false))
                .setPositiveButton(getString(R.string.shizuku_authorize), (d, w) -> {
                    try {
                        if (!Shizuku.pingBinder() || Shizuku.isPreV11()) { toast(getString(R.string.shizuku_start_first)); return; }
                        if (shizukuAuthorized()) { selectEngine(true); return; }
                        pendingPrivileged = true;
                        Shizuku.requestPermission(50);
                    } catch (RuntimeException error) { pendingPrivileged = false; toast(getString(R.string.shizuku_check_service)); }
                }).show();
    }

    private void safetyDialog() {
        new AlertDialog.Builder(this).setTitle(getString(R.string.safety_title))
                .setMessage(getString(R.string.safety_body))
                .setPositiveButton(getString(R.string.common_learn_more), null).show();
    }

    private void privacyDialog() {
        new AlertDialog.Builder(this).setTitle(getString(R.string.privacy_title))
                .setMessage(getString(R.string.privacy_body))
                .setPositiveButton(getString(R.string.common_learn_more), null).show();
    }

    private AlertDialog researchDialog() {
        return new AlertDialog.Builder(this).setTitle(getString(R.string.research_title))
            .setItems(new String[]{getString(R.string.research_gkd), getString(R.string.research_qingtiao), getString(R.string.research_cleaner), "Ad Skipper · alfeugds（YouTube / MIT）", getString(R.string.research_donething), getString(R.string.research_about)},(d,w)->{
                if(w==5){message(getString(R.string.research_limits_title),getString(R.string.research_limits));return;}
                String[] urls={"https://gkd-subscription-667.pages.dev/gkd.json5","https://github.com/songxialixue/qingtiao/releases","https://github.com/jeagsdg/android-ad-cleaner-mobile","https://github.com/alfeugds/adskipper","https://github.com/donething/ADSkipper"};
                openSetting(new Intent(Intent.ACTION_VIEW,Uri.parse(urls[w])));
            }).setNegativeButton(getString(R.string.common_close),null).show();
    }
    private AlertDialog historyDialog() {
        io.github.adkiller.core.HistoryLog.Result events = store.events();
        ScrollView scroll = new ScrollView(this);
        TextView history = text(HistoryUi.text(this,events), 13, INK, false);
        history.setPadding(dp(24), dp(16), dp(24), dp(24)); history.setTextIsSelectable(true); scroll.addView(history);
        return new AlertDialog.Builder(this).setTitle(getString(R.string.history_title)).setView(scroll).setPositiveButton(getString(R.string.common_close), null).show();
    }

    private AlertDialog resetDialog() {
        if(new io.github.adkiller.data.PrivateDnsJournal(this).exists()){
            return new AlertDialog.Builder(this).setTitle(getString(R.string.reset_dns_title))
                    .setMessage(getString(R.string.reset_dns_body))
                    .setNegativeButton(getString(R.string.common_cancel),null).setPositiveButton(getString(R.string.reset_manage_dns),(d,w)->startActivity(new Intent(this,PrivateDnsActivity.class))).show();
        }
        return new AlertDialog.Builder(this).setTitle(getString(R.string.reset_title))
                .setMessage(getString(R.string.reset_body))
                .setNegativeButton(getString(R.string.common_cancel), null).setPositiveButton(getString(R.string.reset_confirm), (d, w) -> {
                    store.setMaster(false); store.reset(); RecentsVisibility.apply(this, false); page = 0; render(); toast(getString(R.string.reset_done));
                }).show();
    }

    private AlertDialog transferDialog() {
        return new AlertDialog.Builder(this).setTitle(getString(R.string.transfer_title))
                .setItems(new String[]{getString(R.string.transfer_import), getString(R.string.transfer_export), getString(R.string.transfer_subscription)}, (d, which) -> {
                    try {
                        if (which == 2) { subscriptionDialog(); return; }
                        if (which == 0 && !appsLoaded) { toast(getString(R.string.transfer_loading)); return; }
                        if (which == 0) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                                .addCategory(Intent.CATEGORY_OPENABLE), IMPORT);
                        else startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, "jingqi-rules.json"), EXPORT);
                    } catch (RuntimeException error) { toast(getString(R.string.transfer_no_picker)); }
                }).setNegativeButton(getString(R.string.common_cancel), null).show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == AdAccessibilityService.REQ_KEEPALIVE) {
            boolean exempt = getSystemService(android.os.PowerManager.class).isIgnoringBatteryOptimizations(getPackageName());
            toast(exempt ? getString(R.string.residency_keepalive_granted) : getString(R.string.residency_keepalive_denied));
            store.refreshStatus();
            return;
        }
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == EXPORT) {
            Config snapshot = store.load(); snapshot.master = false; snapshot.logging = false; snapshot.privileged = false; snapshot.biliPause = false; snapshot.manualExit = false; snapshot.videoApps.clear(); snapshot.advancedApps.clear();
            toast(getString(R.string.transfer_exporting));
            worker.execute(() -> {
                try {
                    byte[] bytes = snapshot.toJson().toString(2).getBytes(StandardCharsets.UTF_8);
                    try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new IllegalArgumentException("无法写入文件");
                        out.write(bytes);
                    }
                    postUi(() -> toast(getString(R.string.transfer_exported)));
                } catch (Exception error) { postUi(() -> toast(getString(R.string.transfer_export_failed))); }
            });
        } else if (request == IMPORT) {
            final java.util.Set<String> installed = new HashSet<>();
            for (AppEntry app : apps) installed.add(app.pkg);
            toast(getString(R.string.transfer_reading));
            worker.execute(() -> {
                try (InputStream in = getContentResolver().openInputStream(uri); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                    if (in == null) throw new IllegalArgumentException("无法读取文件");
                    byte[] buffer = new byte[4096]; int count;
                    while ((count = in.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted()) return;
                        if (bytes.size() + count > io.github.adkiller.core.Json5.MAX_BYTES) throw new IllegalArgumentException("文件超过 4 MiB（净启备份受本地容量限制） 限制");
                        bytes.write(buffer, 0, count);
                    }
                    RuleImport.Report imported = RuleImport.parseForApps(new String(bytes.toByteArray(), StandardCharsets.UTF_8), installed, installed, io.github.adkiller.selector.SnapshotSelectors::validate, store.load().fullSemantics);
                    postUi(() -> { if (imported.nativeConfig != null) confirmImport(imported.nativeConfig); else confirmExternalImport(imported); });
                } catch (Exception error) {
                    // Do not echo arbitrary parser/file-provider messages (may contain file contents).
                    postUi(() -> toast(getString(R.string.transfer_import_failed)));
                }
            });
        }
    }
    private void postUi(Runnable action) {
        main.post(() -> { if (!isDestroyed() && !isFinishing()) action.run(); });
    }

    private AlertDialog confirmImport(Config imported) {
        return new AlertDialog.Builder(this).setTitle(getString(R.string.transfer_replace_title))
                .setMessage(getString(R.string.transfer_replace_notice,imported.rules.size(),imported.enabledApps.size(),imported.whitelist.size()))
                .setNegativeButton(getString(R.string.common_cancel), null).setPositiveButton(getString(R.string.transfer_replace), (d, w) -> {
                    try { store.save(imported); render(); toast(getString(R.string.transfer_imported)); }
                    catch(IllegalArgumentException tooLarge) { toast(getString(R.string.transfer_capacity)); }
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
        new AlertDialog.Builder(this).setTitle(title).setView(dialogBody(body)).setPositiveButton(getString(R.string.common_close), null).show();
    }
    private void openSetting(Intent intent) {
        try { startActivity(intent); } catch (RuntimeException missing) { toast(getString(R.string.setting_unavailable)); }
    }
    private void appDetails() { openSetting(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:"+getPackageName()))); }
    private AlertDialog appearanceDialog() {
        final AlertDialog[] current = new AlertDialog[1];
        LinearLayout body=column();
        action(body,"i",getString(R.string.appearance_theme),new String[]{getString(R.string.language_system),getString(R.string.appearance_light),getString(R.string.appearance_dark)}[Math.max(0,Math.min(2,local().getInt("themeMode",0)))],getString(R.string.common_select),() ->
                new AlertDialog.Builder(this).setTitle(getString(R.string.appearance_theme)).setSingleChoiceItems(new String[]{getString(R.string.language_system),getString(R.string.appearance_light),getString(R.string.appearance_dark)},local().getInt("themeMode",0),(d,w)->{
                    local().edit().putInt("themeMode",w).apply(); d.dismiss(); if(current[0]!=null) current[0].dismiss(); recreate();
                }).setNegativeButton(getString(R.string.common_cancel),null).show());
        divider(body);
        toggleRow(body,getString(R.string.appearance_dynamic),Build.VERSION.SDK_INT>=31?getString(R.string.appearance_palette):getString(R.string.appearance_unsupported),local().getBoolean("dynamicColors",false), value -> {
            if(Build.VERSION.SDK_INT<31) { toast(getString(R.string.appearance_requires)); return; }
            local().edit().putBoolean("dynamicColors",value).apply(); if(current[0]!=null) current[0].dismiss(); recreate();
        });
        marginAdd(body,text(getString(R.string.appearance_system),13,MUTED,false),20);
        current[0] = new AlertDialog.Builder(this).setTitle(getString(R.string.settings_appearance)).setView(dialogBody(body)).setPositiveButton(getString(R.string.common_done),null).show();return current[0];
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

    private AlertDialog residencyDialog() {
        LinearLayout body=column();
        toggleRow(body,getString(R.string.residency_notification),getString(R.string.residency_notification_hint),local().getBoolean("ongoingNotification",true),v->{local().edit().putBoolean("ongoingNotification",v).apply();store.refreshStatus();});
        divider(body);
        toggleRow(body,getString(R.string.residency_overlay),getString(R.string.residency_overlay_hint),local().getBoolean("exitOverlay",false),v->{local().edit().putBoolean("exitOverlay",v).apply();store.refreshStatus();});
        divider(body);
        android.os.PowerManager power=getSystemService(android.os.PowerManager.class);
        action(body,"S",getString(R.string.residency_battery),power.isIgnoringBatteryOptimizations(getPackageName())?getString(R.string.residency_battery_exempt):getString(R.string.residency_battery_maybe),getString(R.string.common_manage),()->openSetting(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
        marginAdd(body,button(getString(R.string.residency_keepalive_request),true,()->AdAccessibilityService.requestKeepAlive(this)),12);
        divider(body);
        action(body,"i",getString(R.string.residency_autostart),getString(R.string.residency_autostart_hint),getString(R.string.common_manage),this::appDetails);
        divider(body);
        action(body,"i",getString(R.string.residency_lock),getString(R.string.residency_lock_hint),getString(R.string.residency_info),()->message(getString(R.string.residency_lock_title),getString(R.string.residency_lock_body)));
        divider(body);
        action(body,"S",getString(R.string.residency_tile),getString(R.string.residency_tile_hint),getString(R.string.residency_info),()->message(getString(R.string.residency_tile_title),getString(R.string.residency_tile_body)));
        marginAdd(body,text(getString(R.string.residency_permission,getString(getSystemService(android.app.NotificationManager.class).areNotificationsEnabled()?R.string.residency_allowed:R.string.residency_denied)),13,MUTED,false),16);
        return new AlertDialog.Builder(this).setTitle(getString(R.string.residency_title)).setView(dialogBody(body)).setPositiveButton(getString(R.string.common_done),null).show();
    }
    private AlertDialog advancedDialog() {
        LinearLayout body=column();body.addView(text(getString(R.string.advanced_body),14,INK,false));
        marginAdd(body,button(getString(R.string.advanced_select),false,this::advancedAppsDialog),16);
        return new AlertDialog.Builder(this).setTitle(getString(R.string.advanced_title)).setView(dialogBody(body))
                .setNegativeButton(getString(R.string.common_cancel),null).show();
    }
    private AlertDialog advancedAppsDialog() {
        Config c=store.load();java.util.Set<String> candidates=new java.util.TreeSet<>(c.advancedApps);
        for(String pkg:c.enabledApps)if(io.github.adkiller.core.Policy.allowedPackage(pkg,getPackageName(),c.enabledApps,c.whitelist))candidates.add(pkg);
        if(candidates.isEmpty()){toast(getString(R.string.video_choose_apps_first));return null;}
        String[] labels=candidates.toArray(new String[0]);boolean[] selected=new boolean[labels.length];
        for(int i=0;i<labels.length;i++)selected[i]=c.advancedApps.contains(labels[i]);
        return new AlertDialog.Builder(this).setTitle(getString(R.string.advanced_select))
                .setMultiChoiceItems(labels,selected,(d,w,v)->selected[w]=v).setNegativeButton(getString(R.string.common_cancel),null)
                .setPositiveButton(getString(R.string.common_continue),(d,w)->confirmAdvancedApps(labels,selected)).show();
    }
    private AlertDialog confirmAdvancedApps(String[] labels,boolean[] selected) {
        // Copy pending choices; no settings write until this SECOND explicit confirmation.
        String[] packages=labels.clone();boolean[] choices=selected.clone();
        if(packages.length!=choices.length || packages.length>1000)throw new IllegalArgumentException("Invalid advanced selection");
        return new AlertDialog.Builder(this).setTitle(getString(R.string.advanced_confirm)).setMessage(getString(R.string.advanced_body))
                .setNegativeButton(getString(R.string.common_cancel),null).setPositiveButton(getString(R.string.video_confirm_pause),(d,w)->{
                    Config latest=store.load();latest.advancedApps.clear();
                    for(int i=0;i<packages.length;i++)if(choices[i] && io.github.adkiller.core.Policy.allowedPackage(packages[i],getPackageName(),latest.enabledApps,latest.whitelist))latest.advancedApps.add(packages[i]);
                    latest.master=false;store.save(latest);render();toast(getString(R.string.advanced_saved));
                }).show();
    }
    /** Explicit opt-in for non-click actions and centre gestures. Toggling always drops the master switch. */
    private AlertDialog fullSemanticsDialog() {
        Config c=store.load();
        return new AlertDialog.Builder(this).setTitle(getString(R.string.full_semantics_title)).setMessage(getString(R.string.full_semantics_body))
                .setNegativeButton(getString(R.string.common_cancel),null)
                .setPositiveButton(getString(c.fullSemantics?R.string.full_semantics_turn_off:R.string.full_semantics_turn_on),(d,w)->{
                    Config latest=store.load();latest.fullSemantics=!latest.fullSemantics;latest.master=false;
                    store.save(latest);render();toast(getString(latest.fullSemantics?R.string.full_semantics_saved_on:R.string.full_semantics_saved_off));
                }).show();
    }
    private AlertDialog videoDialog() {
        LinearLayout body=column(); Config c=store.load();
        toggleRow(body,getString(R.string.video_exit),getString(R.string.video_exit_hint),c.manualExit,v->{
            if(!v){Config latest=store.load();latest.manualExit=false;store.save(latest);return;}
            new AlertDialog.Builder(this).setTitle(getString(R.string.video_exit_title)).setMessage(getString(R.string.video_exit_body))
                    .setNegativeButton(getString(R.string.common_cancel),(d,w)->{}).setPositiveButton(getString(R.string.video_confirm_pause),(d,w)->{Config latest=store.load();latest.manualExit=true;latest.master=false;store.save(latest);render();}).show();
        });
        divider(body);
        action(body,"S",getString(R.string.video_continuous),getString(R.string.video_app_count,c.videoApps.size()),getString(R.string.common_select),()->videoAppsDialog());
        marginAdd(body,text(getString(R.string.video_limits),14,MUTED,false),16);
        return new AlertDialog.Builder(this).setTitle(getString(R.string.rules_video)).setView(dialogBody(body)).setPositiveButton(getString(R.string.common_done),null).show();
    }
    private AlertDialog videoAppsDialog() {
        Config c=store.load(); List<String> packages=new ArrayList<>(c.enabledApps); java.util.Collections.sort(packages);
        if(packages.isEmpty()){toast(getString(R.string.video_choose_apps_first));return null;}
        String[] labels=packages.toArray(new String[0]); boolean[] selected=new boolean[labels.length];
        for(int i=0;i<labels.length;i++) selected[i]=c.videoApps.contains(labels[i]);
        return new AlertDialog.Builder(this).setTitle(getString(R.string.video_apps_title))
                .setMultiChoiceItems(labels,selected,(d,w,v)->selected[w]=v)
                .setNegativeButton(getString(R.string.common_cancel),null).setPositiveButton(getString(R.string.video_confirm_pause),(d,w)->{
                    Config latest=store.load(); latest.videoApps.clear();
                    for(int i=0;i<labels.length;i++) if(selected[i]) latest.videoApps.add(labels[i]);
                    latest.master=false;store.save(latest);render();toast(getString(R.string.video_saved));
                }).show();
    }
    private AlertDialog confirmExternalImport(RuleImport.Report report) {
        String summary;
        try { summary=report.summary().toString(2); local().edit().putString("lastImportReport",summary).apply(); }
        catch (org.json.JSONException invalid) { toast(getString(R.string.import_report_failed)); return null; }
        String detail=ImportReportUi.text(this,io.github.adkiller.core.ImportReportDisplay.read(summary))
                +getString(R.string.import_report_limits);
        LinearLayout body=column();body.addView(text(detail,14,INK,false));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(getString(R.string.import_report_title)).setView(dialogBody(body)).setNegativeButton(getString(R.string.common_cancel),null)
                .setNeutralButton(getString(R.string.report_raw_action),null)
                .setPositiveButton(getString(R.string.import_append),(d,w)->{
                    Config latest=store.load();
                    if(latest.rules.size()+report.rules.size()>Config.MAX_RULES){toast(getString(R.string.import_total_limit));return;}
                    if(report.rules.isEmpty()){toast(getString(R.string.import_no_rules));return;}
                    for(Rule rule:report.rules) latest.rules.add(new Rule(UUID.randomUUID().toString(),rule.packageName,rule.label,rule.viewId,false,rule.textOnly,rule.gkd));
                    latest.master=false;latest.advancedApps.clear();
                    try { store.save(latest); render(); toast(getString(R.string.import_appended)); }
                    catch(IllegalArgumentException tooLarge) { toast(getString(R.string.import_append_capacity)); }
                }).show();
        // Opening diagnostics must not accept, cancel or replace the pending import confirmation.
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->rawImportReportDialog(summary));
        return dialog;
    }
    private AlertDialog importReportDialog() {
        String raw=local().getString("lastImportReport",null);
        AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(getString(R.string.tools_import_report_title))
                .setMessage(ImportReportUi.text(this,io.github.adkiller.core.ImportReportDisplay.read(raw)))
                .setPositiveButton(getString(R.string.common_done),null);
        if(raw!=null)builder.setNeutralButton(getString(R.string.report_raw_action),(d,w)->rawImportReportDialog(raw));
        return builder.show();
    }
    private AlertDialog rawImportReportDialog(String raw) {
        String content=raw==null?getString(R.string.tools_no_report):raw.length()>io.github.adkiller.core.ImportReportDisplay.MAX_CHARS
                ?getString(R.string.report_raw_too_large):getString(R.string.report_raw_notice)+raw;
        return new AlertDialog.Builder(this).setTitle(getString(R.string.report_raw_title)).setMessage(content)
                .setPositiveButton(getString(R.string.common_done),null).show();
    }
    private AlertDialog subscriptionDialog() {
        return new AlertDialog.Builder(this).setTitle(getString(R.string.subscription_title))
                .setMessage(getString(R.string.subscription_notice))
                .setNegativeButton(getString(R.string.common_cancel), null)
                .setNeutralButton(getString(R.string.subscription_choose), (d,w) -> {
                    if (!appsLoaded) { toast(getString(R.string.subscription_loading)); return; }
                    try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                            .addCategory(Intent.CATEGORY_OPENABLE), IMPORT); }
                    catch (RuntimeException unavailable) { toast(getString(R.string.transfer_no_picker)); }
                })
                .setPositiveButton(getString(R.string.subscription_download), (d,w) -> openSetting(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://gkd-subscription-667.pages.dev/gkd.json5")))).show();
    }
    private AlertDialog selectorDiagnosticDialog() {
        EditText input = new EditText(this);
        input.setHint("@TextView[text='跳过'] < FrameLayout");
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4096)});
        input.setPadding(dp(24), dp(16), dp(24), dp(16));
        return new AlertDialog.Builder(this).setTitle(getString(R.string.selector_title))
                .setMessage(getString(R.string.selector_notice))
                .setView(input).setNegativeButton(getString(R.string.common_cancel), null).setPositiveButton(getString(R.string.selector_check), (d,w) -> {
                    String source = input.getText().toString();
                    toast(getString(R.string.selector_checking));
                    worker.execute(() -> {
                        try {
                            String result = io.github.adkiller.selector.SelectorSyntax.validate(source);
                            postUi(() -> message(getString(R.string.selector_passed), getString(R.string.selector_normalized) + result
                                    + getString(R.string.selector_passed_notice)));
                        } catch (RuntimeException invalid) {
                            postUi(() -> message(getString(R.string.selector_failed), getString(R.string.selector_failed_notice)));
                        }
                    });
                }).show();
    }
    private AlertDialog licensesDialog() {
        String[] titles={getString(R.string.license_project),"Shizuku API · MIT","RE2/J · BSD-3-Clause","Kotlin · Apache-2.0",getString(R.string.license_gradle),"ONNX Runtime · MIT",getString(R.string.license_ort_notices),getString(R.string.license_ocr_attribution),"OCR · Apache-2.0"};
        String[] files={"GKD-GPL-3.0.txt","Shizuku-API-MIT.txt","RE2J-LICENSE.txt","Kotlin-Apache-2.0.txt","Gradle-Apache-2.0.txt","ONNX-Runtime-MIT.txt","ONNX-Runtime-ThirdPartyNotices.txt","OCR-MODEL-LICENSES.md","OCR-Apache-2.0.txt"};
        return new AlertDialog.Builder(this).setTitle(getString(R.string.license_title))
                .setItems(titles,(d,w)->worker.execute(()->{
                    try(InputStream in=getAssets().open(files[w]);ByteArrayOutputStream out=new ByteArrayOutputStream()){
                        byte[] bytes=new byte[4096];int n;while((n=in.read(bytes))!=-1){if(out.size()+n>524288)throw new java.io.IOException();out.write(bytes,0,n);}
                        String license=new String(out.toByteArray(),StandardCharsets.UTF_8);
                        postUi(()->message(titles[w],license));
                    }catch(java.io.IOException missing){postUi(()->toast(getString(R.string.license_failed)));}
                })).setNegativeButton(getString(R.string.common_close),null).show();
    }
    private AlertDialog learningDialog() {
        return new AlertDialog.Builder(this).setTitle(getString(R.string.learning_capture_title))
                .setMessage(getString(R.string.learning_capture_notice)+LearningStatusUi.text(this,AdAccessibilityService.learningStatus()))
                .setNegativeButton(getString(R.string.common_cancel),null)
                .setNeutralButton(getString(R.string.learning_open),(d,w)->openLearningPreview())
                .setPositiveButton(getString(R.string.learning_agree),(d,w)->{store.setMaster(false);toast(LearningStatusUi.text(this,AdAccessibilityService.armLearningCapture()));render();}).show();
    }
    private void openLearningPreview() {
        if(!io.github.adkiller.learning.LearningBuffer.available()){toast(getString(R.string.learning_no_frame));return;}
        startActivity(new Intent(this,LearningActivity.class));
    }

    private AlertDialog toolsDialog() {
        LinearLayout body=column();
        action(body,"≡",getString(R.string.tools_learning),getString(R.string.tools_learning_hint),getString(R.string.common_open),this::learningDialog);
        divider(body);
        action(body,"≡",getString(R.string.tools_preview),getString(R.string.tools_preview_hint),getString(R.string.tools_preview_action),this::openLearningPreview);
        divider(body);
        action(body,"≡",getString(R.string.tools_selector),getString(R.string.tools_selector_hint),getString(R.string.selector_check),this::selectorDiagnosticDialog);
        divider(body);
        action(body,"i",getString(R.string.tools_external),getString(R.string.tools_external_hint),getString(R.string.residency_info),()->message(getString(R.string.tools_external_title), getString(R.string.tools_external_body)));
        divider(body);
        action(body,"≡",getString(R.string.tools_import_report),getString(R.string.tools_import_report_hint),getString(R.string.common_view),this::importReportDialog);
        divider(body);
        action(body,"i",getString(R.string.tools_diagnostics),getString(R.string.tools_diagnostics_hint),getString(R.string.common_view),this::diagnosticsDialog);
        divider(body);
        action(body,"i",getString(R.string.tools_performance),getString(R.string.tools_performance_hint),getString(R.string.common_view),this::scanPerformanceDialog);
        action(body,"i",getString(R.string.component_metrics_title),getString(R.string.component_metrics_hint),getString(R.string.common_view),this::componentPerformanceDialog);
        action(body,"×",getString(R.string.tools_performance_clear),getString(R.string.tools_performance_clear_hint),getString(R.string.common_clear),()->{AdAccessibilityService.clearPerformance();io.github.adkiller.service.EngineHostService.clearPerformance();toast(getString(R.string.tools_performance_cleared));});
        divider(body);
        action(body,"≡",getString(R.string.tools_snapshot),getString(R.string.tools_snapshot_hint),getString(R.string.tools_capture),()->{
            new AlertDialog.Builder(this).setTitle(getString(R.string.tools_snapshot_title)).setMessage(getString(R.string.tools_snapshot_notice))
                    .setNegativeButton(getString(R.string.common_cancel),null).setPositiveButton(getString(R.string.tools_prepare_capture),(d,w)->toast(AdAccessibilityService.armSnapshot()?getString(R.string.tools_switch_app):getString(R.string.tools_no_engine))).show();
        });
        divider(body);
        action(body,"≡",getString(R.string.tools_latest_snapshot),getString(R.string.tools_latest_snapshot_hint),getString(R.string.common_view),()->message(getString(R.string.tools_latest_snapshot),local().getString("structureSnapshot",getString(R.string.tools_no_snapshot))));
        divider(body);
        toggleRow(body,getString(R.string.tools_window_logging),getString(R.string.tools_window_logging_hint),local().getBoolean("windowLogging",false),v->local().edit().putBoolean("windowLogging",v).apply());
        action(body,"≡",getString(R.string.tools_window_view),getString(R.string.tools_window_hint),getString(R.string.common_view),()->message(getString(R.string.tools_window_title),local().getString("windowEvents","[]")));
        divider(body);
        action(body,"×",getString(R.string.tools_clear),getString(R.string.tools_clear_hint),getString(R.string.common_clear),()->{AdAccessibilityService.clearLearningCapture();local().edit().remove("structureSnapshot").remove("windowEvents").remove("lastImportReport").apply();toast(getString(R.string.history_cleared));});
        marginAdd(body,text(getString(R.string.tools_incomplete),13,MUTED,false),20);
        return new AlertDialog.Builder(this).setTitle(getString(R.string.tools_title)).setView(dialogBody(body)).setPositiveButton(getString(R.string.common_done),null).show();
    }

    private AlertDialog diagnosticsDialog(){
        return new AlertDialog.Builder(this).setTitle(getString(R.string.tools_diagnostics_title))
                .setMessage(DeviceDiagnosticsUi.text(this,DeviceDiagnosticsReader.read(this),io.github.adkiller.BuildConfig.VERSION_NAME))
                .setPositiveButton(getString(R.string.common_done),null).show();
    }

    private AlertDialog scanPerformanceDialog(){
        return new AlertDialog.Builder(this).setTitle(getString(R.string.tools_performance_title))
                .setMessage(ScanPerformanceUi.text(this,AdAccessibilityService.performanceSnapshot(),
                        io.github.adkiller.service.EngineHostService.performanceSnapshot()))
                .setPositiveButton(getString(R.string.common_done),null).show();
    }

    private AlertDialog componentPerformanceDialog(){
        return new AlertDialog.Builder(this).setTitle(getString(R.string.component_metrics_title))
                .setMessage(ComponentPerformanceUi.text(this,io.github.adkiller.learning.LearningPerformance.components()))
                .setPositiveButton(getString(R.string.common_done),null)
                .setNeutralButton(getString(R.string.common_clear),(dialog,which)->io.github.adkiller.learning.LearningPerformance.clear())
                .show();
    }

    // Small native UI toolkit: consistent spacing, large touch targets, no external resources.
    private LinearLayout column() { LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private LinearLayout row() { LinearLayout v = new LinearLayout(this); v.setBaselineAligned(false); v.setOrientation(LinearLayout.HORIZONTAL); v.setGravity(Gravity.CENTER_VERTICAL); return v; }
    private int dp(float value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(color);
        view.setIncludeFontPadding(false); view.setLineSpacing(dp(4), 1.05f); if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return view;
    }
    private GradientDrawable round(int color, int radius) { GradientDrawable bg = new GradientDrawable(); bg.setColor(color); bg.setCornerRadius(dp(radius)); return bg; }
    private LinearLayout card() { LinearLayout c = column(); c.setPadding(dp(18), dp(18), dp(18), dp(18)); c.setBackground(round(SURFACE, 20)); c.setElevation(dp(1)); return c; }
    private void heading(String title, String subtitle) {
        content.addView(text(title, 28, INK, true));
        marginAdd(content, text(subtitle, 14, MUTED, false), 8);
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
        v.addView(text(value, 28, INK, true)); marginAdd(v, text(label, 14, MUTED, false), 8); return v;
    }
    private LinearLayout.LayoutParams weighted(int width, float weight) { return new LinearLayout.LayoutParams(width, -2, weight); }
    private void marginAdd(LinearLayout parent, View child, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2); params.topMargin = dp(top); parent.addView(child, params);
    }
    private TextView button(String label, boolean primary, Runnable click) {
        TextView b = text(label, 15, primary ? ON_ACCENT : GREEN, true); b.setGravity(Gravity.CENTER);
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
        labels.addView(text(title, 17, INK, true)); marginAdd(labels, text(subtitle, 15, MUTED, false), 6);
        item.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        item.addView(icon(R.drawable.ic_chevron, MUTED), new LinearLayout.LayoutParams(dp(16), dp(20)));
        item.setOnClickListener(v -> click.run()); UiMotion.touch(item);
        item.setContentDescription(getString(R.string.action_description,title,subtitle,verb)); parent.addView(item);
    }
    private interface OnToggle { void change(boolean checked); }
    private Switch toggleRow(LinearLayout parent, String title, String subtitle, boolean checked, OnToggle action) {
        LinearLayout row = row(); LinearLayout labels = column(); labels.setPadding(0, 0, dp(10), 0);
        labels.addView(text(title, 16, INK, true)); marginAdd(labels, text(subtitle, 13, MUTED, false), 5);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        Switch toggle = new Switch(this); toggle.setMinHeight(dp(48)); toggle.setContentDescription(title); toggle.setChecked(checked);
        toggle.setOnCheckedChangeListener((v, value) -> action.change(value)); row.addView(toggle); parent.addView(row); return toggle;
    }
    private EditText input(String hint, String value) {
        EditText input = new EditText(this); input.setTextSize(16); input.setTextColor(INK); input.setHintTextColor(MUTED);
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
