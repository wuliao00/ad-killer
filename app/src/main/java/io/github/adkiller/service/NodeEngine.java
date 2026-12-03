package io.github.adkiller.service;

import android.graphics.Rect;
import android.os.Handler;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.adkiller.core.Policy;
import io.github.adkiller.core.ScanBudget;
import io.github.adkiller.core.SessionGate;
import io.github.adkiller.data.Config;
import java.util.ArrayDeque;

/** The same fail-closed engine is used in the app UID and in the authorized Shizuku UID. */
public final class NodeEngine {
    private static final String OWN_PACKAGE = "io.github.adkiller";
    public interface Environment {
        Config config();
        boolean consented();
        boolean locked();
        AccessibilityNodeInfo root();
        void onAttempt(String pkg, boolean success);
        boolean mayClick(String pkg, Config candidate);
        void contentEvents(boolean enabled);
    }
    private final Environment environment;
    private final Handler handler;
    private final SessionGate gate = new SessionGate();
    private final ScanBudget budget = new ScanBudget();
    private String foreground, pendingPackage;
    private long lastScan;
    private boolean scheduled;
    private final Runnable scanTask = () -> scan(pendingPackage);
    private final Runnable expireTask = this::stopContentEvents;

    public NodeEngine(Handler handler, Environment environment) {
        this.handler = handler;
        this.environment = environment;
    }

    public void reset() {
        handler.removeCallbacks(scanTask);
        handler.removeCallbacks(expireTask);
        scheduled = false;
        foreground = null;
        gate.reset();
        budget.reset();
        environment.contentEvents(false);
    }

    private boolean locked() { return environment.locked(); }

    public void event(int type, String pkg) {
        if (pkg == null) return;
        Config config = environment.config();
        if (!config.master || !environment.consented() || locked()) { reset(); return; }
        long now = SystemClock.elapsedRealtime();
        boolean allowed = Policy.allowedPackage(pkg, OWN_PACKAGE, config.enabledApps, config.whitelist);
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (allowed) {
                AccessibilityNodeInfo root = environment.root();
                if (root == null) return;
                try { if (root.getPackageName() == null || !pkg.contentEquals(root.getPackageName())) return; }
                finally { root.recycle(); }
            }
            if (!pkg.equals(foreground)) {
                stopContentEvents();
                foreground = pkg;
                gate.foreground(pkg, now);
                budget.reset();
                if (allowed) {
                    environment.contentEvents(true);
                    handler.postDelayed(expireTask, SessionGate.WINDOW_MS);
                }
            }
        }
        if (!allowed || !gate.canAttempt(pkg, now)) return;
        pendingPackage = pkg;
        if (!scheduled) {
            scheduled = true;
            handler.postDelayed(scanTask, Math.max(120, ScanBudget.INTERVAL_MS - (now - lastScan)));
        }
    }

    private void stopContentEvents() {
        handler.removeCallbacks(scanTask);
        handler.removeCallbacks(expireTask);
        scheduled = false;
        environment.contentEvents(false);
    }

    private void scan(String pkg) {
        scheduled = false;
        lastScan = SystemClock.elapsedRealtime();
        if (pkg == null) return;
        Config config = environment.config();
        if (!config.master || !environment.consented() || locked() || !gate.canAttempt(pkg, lastScan)
                || !Policy.allowedPackage(pkg, OWN_PACKAGE, config.enabledApps, config.whitelist)) return;
        if (!budget.tryScan(lastScan)) { stopContentEvents(); return; }
        AccessibilityNodeInfo root = environment.root();
        if (root == null) return;
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        try {
            if (root.getPackageName() == null || !pkg.contentEquals(root.getPackageName())) return;
            Rect window = new Rect();
            root.getBoundsInScreen(window);
            queue.add(AccessibilityNodeInfo.obtain(root));
            int visited = 0;
            while (!queue.isEmpty() && visited++ < 300) {
                AccessibilityNodeInfo node = queue.removeFirst();
                try {
                    if (tryNode(node, pkg, window, config)) return;
                    if (!node.isPassword() && !node.isEditable() && node.isVisibleToUser()) {
                        for (int i = 0; i < node.getChildCount() && queue.size() < 300; i++) {
                            AccessibilityNodeInfo child = node.getChild(i);
                            if (child != null) queue.addLast(child);
                        }
                    }
                } finally { node.recycle(); }
            }
        } catch (RuntimeException ignored) {
            // A disappearing window must result in no click, never a coordinate fallback.
        } finally {
            root.recycle();
            while (!queue.isEmpty()) queue.removeFirst().recycle();
        }
    }

    private boolean tryNode(AccessibilityNodeInfo node, String pkg, Rect window, Config config) {
        if (!node.isVisibleToUser() || !node.isEnabled() || node.isPassword() || node.isEditable()
                || node.isCheckable() || node.isScrollable() || node.getPackageName() == null
                || !pkg.contentEquals(node.getPackageName())) return false;
        String text = node.getText() == null ? "" : node.getText().toString().trim();
        if (text.isEmpty() && node.getContentDescription() != null) text = node.getContentDescription().toString().trim();
        if (Policy.matchingRule(pkg, text, node.getViewIdResourceName(), config.builtin, config.rules) == null) return false;
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        if (!safe(bounds, window)) return false;
        // No ancestor/coordinate fallback: clicking a container can open the ad itself.
        if (!node.isClickable() || !node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)) return false;
        // A node can become stale while an app changes screens. Refresh and verify the active window.
        if (!node.refresh() || !node.isVisibleToUser() || !node.isEnabled() || !node.isClickable()
                || node.isPassword() || node.isEditable() || node.isCheckable() || node.isScrollable()
                || node.getPackageName() == null || !pkg.contentEquals(node.getPackageName())) return false;
        AccessibilityNodeInfo current = environment.root();
        if (current == null) return false;
        try {
            if (current.getWindowId() != node.getWindowId() || current.getPackageName() == null
                    || !pkg.contentEquals(current.getPackageName())) return false;
            Rect currentWindow = new Rect();
            current.getBoundsInScreen(currentWindow);
            node.getBoundsInScreen(bounds);
            if (!safe(bounds, currentWindow)) return false;
        } finally { current.recycle(); }
        text = node.getText() == null ? "" : node.getText().toString().trim();
        if (text.isEmpty() && node.getContentDescription() != null) text = node.getContentDescription().toString().trim();
        // Revalidate latest configuration immediately before any side effect.
        Config latest = environment.config();
        long now = SystemClock.elapsedRealtime();
        if (!latest.master || locked() || !gate.canAttempt(pkg, now)
                || !Policy.allowedPackage(pkg, OWN_PACKAGE, latest.enabledApps, latest.whitelist)
                || Policy.matchingRule(pkg, text, node.getViewIdResourceName(), latest.builtin, latest.rules) == null
                || !environment.mayClick(pkg, latest)) return false;
        gate.recordAttempt(now); // Even a failed action consumes the session budget.
        boolean success = node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        environment.onAttempt(pkg, success);
        stopContentEvents();
        return true;
    }

    private boolean safe(Rect r, Rect w) {
        return Policy.safeBounds(r.left, r.top, r.right, r.bottom, w.left, w.top, w.right, w.bottom);
    }
}
