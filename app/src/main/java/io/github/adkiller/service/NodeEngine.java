package io.github.adkiller.service;

import android.graphics.Rect;
import android.os.Handler;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.adkiller.core.Policy;
import io.github.adkiller.core.NodeSelector;
import io.github.adkiller.core.OutcomeGate;
import io.github.adkiller.core.Rule;
import io.github.adkiller.core.PausePolicy;
import io.github.adkiller.core.PauseGate;
import io.github.adkiller.core.VideoPolicy;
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
        default boolean back() { return false; }
        default long versionCode(String pkg) { return -1; }
    }
    private final Environment environment;
    private final Handler handler;
    private final SessionGate gate = new SessionGate();
    private final ScanBudget budget = new ScanBudget();
    private final PauseGate pauseGate = new PauseGate();
    private final PauseGate videoGate = new PauseGate();
    private String foreground, pendingPackage, currentActivity;
    private boolean startupOpen;
    private long lastScan, foregroundSince;
    private long appVersion = -1;
    private long lastAction = -3000;
    private boolean scheduled;
    private final Runnable scanTask = () -> scan(pendingPackage);
    private AccessibilityNodeInfo verifying;
    private String verifyingPackage;
    private long verifyingRevision;
    private int verificationReads;
    private OutcomeGate outcome;
    private final Runnable verifyTask = this::verifyOutcome;
    private final Runnable expireTask = this::stopContentEvents;

    public NodeEngine(Handler handler, Environment environment) {
        this.handler = handler;
        this.environment = environment;
    }

    public void reset() {
        cancelVerification();
        handler.removeCallbacks(scanTask);
        handler.removeCallbacks(expireTask);
        scheduled = false;
        foreground = null; currentActivity = null; startupOpen = false;
        pauseGate.leave(); videoGate.leave();
        gate.reset();
        budget.reset();
        environment.contentEvents(false);
    }

    /** Explicit user request only. One BACK, no reward claim, no loop or app relaunch. */
    public boolean manualBack() {
        Config c = environment.config();
        if (verifying != null || !c.manualExit || !c.master || !environment.consented() || locked()) return false;
        AccessibilityNodeInfo root = environment.root();
        if (root == null) return false;
        try {
            String pkg = root.getPackageName() == null ? null : root.getPackageName().toString();
            if (!Policy.allowedPackage(pkg, OWN_PACKAGE, c.enabledApps, c.whitelist)) return false;
            AccessibilityNodeInfo fresh = environment.root();
            if (fresh == null) return false;
            try {
                Config latest = environment.config();
                long now = SystemClock.elapsedRealtime();
                if (!latest.manualExit || !latest.master || locked() || !environment.consented()
                        || fresh.getWindowId() != root.getWindowId() || !pkg.contentEquals(fresh.getPackageName() == null ? "" : fresh.getPackageName())
                        || !Policy.allowedPackage(pkg, OWN_PACKAGE, latest.enabledApps, latest.whitelist)
                        || now - lastAction < 1500 || !environment.mayClick(pkg, latest)) return false;
                lastAction = now;
                return environment.back();
            } finally { fresh.recycle(); }
        } finally { root.recycle(); }
    }

    private boolean locked() { return environment.locked(); }

    private boolean contextual(Config config) {
        return config.biliPause && PausePolicy.activity(foreground, currentActivity)
                && Policy.allowedPackage(foreground, OWN_PACKAGE, config.enabledApps, config.whitelist);
    }

    private boolean video(Config c) {
        return c.videoApps.contains(foreground) && Policy.allowedPackage(foreground, OWN_PACKAGE, c.enabledApps, c.whitelist);
    }

    public void event(int type, String pkg, String activity) {
        if (pkg == null) return;
        Config config = environment.config();
        if (!config.master || !environment.consented() || locked()) { reset(); return; }
        long now = SystemClock.elapsedRealtime();
        boolean allowed = Policy.allowedPackage(pkg, OWN_PACKAGE, config.enabledApps, config.whitelist);
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (allowed && !pkg.equals(foreground)) {
                AccessibilityNodeInfo root = environment.root();
                if (root == null) return;
                try { if (root.getPackageName() == null || !pkg.contentEquals(root.getPackageName())) return; }
                finally { root.recycle(); }
            }
            if (!pkg.equals(foreground)) {
                cancelVerification();
                handler.removeCallbacks(scanTask); handler.removeCallbacks(expireTask); scheduled = false;
                foreground = pkg; currentActivity = activity; startupOpen = allowed;
                foregroundSince = now; appVersion = allowed ? environment.versionCode(pkg) : -1;
                gate.foreground(pkg, now); budget.reset(); pauseGate.leave(); videoGate.leave();
                if (allowed) handler.postDelayed(expireTask, SessionGate.WINDOW_MS);
            } else currentActivity = activity;
            environment.contentEvents(startupOpen || contextual(config) || video(config));
        }
        if (!allowed || !pkg.equals(foreground)
                || (!(startupOpen && gate.canAttempt(pkg, now)) && !contextual(config) && !video(config))) return;
        pendingPackage = pkg;
        if (!scheduled) {
            scheduled = true;
            long interval = startupOpen && gate.canAttempt(pkg, now) ? ScanBudget.INTERVAL_MS : PauseGate.INTERVAL_MS;
            handler.postDelayed(scanTask, Math.max(120, interval - (now - lastScan)));
        }
    }

    private void stopContentEvents() {
        handler.removeCallbacks(scanTask); handler.removeCallbacks(expireTask); scheduled = false; startupOpen = false;
        Config current = environment.config();
        environment.contentEvents(contextual(current) || video(current));
    }

    private void scan(String pkg) {
        scheduled = false;
        if (verifying != null) return;
        lastScan = SystemClock.elapsedRealtime();
        if (pkg == null) return;
        Config config = environment.config();
        if (!config.master || !environment.consented() || locked() || !pkg.equals(foreground)
                || !Policy.allowedPackage(pkg, OWN_PACKAGE, config.enabledApps, config.whitelist)) return;
        boolean startup = startupOpen && gate.canAttempt(pkg, lastScan);
        boolean scene = contextual(config) && pauseGate.scan(lastScan);
        boolean videoScan = video(config) && videoGate.scan(lastScan);
        if (!startup && !scene && !videoScan) return;
        AccessibilityNodeInfo root = environment.root();
        if (root == null) return;
        ArrayDeque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        try {
            if (root.getPackageName() == null || !pkg.contentEquals(root.getPackageName())) return;
            Rect window = new Rect();
            root.getBoundsInScreen(window);
            if (scene && tryPause(root, window, pkg, config)) return;
            if (!startup && !videoScan) return;
            if (startup && !budget.tryScan(lastScan)) { stopContentEvents(); return; }
            queue.add(AccessibilityNodeInfo.obtain(root));
            int visited = 0;
            boolean videoPresent = false;
            while (!queue.isEmpty() && visited++ < 300) {
                AccessibilityNodeInfo node = queue.removeFirst();
                try {
                    if (videoScan) {
                        String label = node.getText() == null ? "" : node.getText().toString().trim();
                        if (label.isEmpty() && node.getContentDescription() != null) label = node.getContentDescription().toString().trim();
                        if (VideoPolicy.label(label)) videoPresent = true;
                        if (tryNode(node, pkg, window, config, true)) return;
                    } else if (tryNode(node, pkg, window, config, false)) return;
                    if (!node.isPassword() && !node.isEditable() && node.isVisibleToUser()) {
                        for (int i = 0; i < node.getChildCount() && queue.size() < 300; i++) {
                            AccessibilityNodeInfo child = node.getChild(i);
                            if (child != null) queue.addLast(child);
                        }
                    }
                } finally { node.recycle(); }
            }
            // Rearm only after a complete, bounded tree actually shows absence, never after truncation.
            if (videoScan && queue.isEmpty()) videoGate.observed(videoPresent, lastScan);
        } catch (RuntimeException ignored) {
            // A disappearing window must result in no click, never a coordinate fallback.
        } finally {
            root.recycle();
            while (!queue.isEmpty()) queue.removeFirst().recycle();
        }
    }

    private boolean tryPause(AccessibilityNodeInfo root, Rect window, String pkg, Config config) {
        long now = SystemClock.elapsedRealtime();
        try (BiliPauseMatcher.Candidate found = BiliPauseMatcher.find(root, currentActivity)) {
            pauseGate.observed(found != null, now);
            if (found == null || !pauseGate.mayAttempt(found.kind, now) || !BiliPauseMatcher.safe(found.target, window)) return false;
            AccessibilityNodeInfo current = environment.root();
            if (current == null) return false;
            try {
                if (current.getWindowId() != found.target.getWindowId() || current.getPackageName() == null || !pkg.contentEquals(current.getPackageName())) return false;
                Rect freshWindow = new Rect(); current.getBoundsInScreen(freshWindow);
                try (BiliPauseMatcher.Candidate fresh = BiliPauseMatcher.find(current, currentActivity)) {
                    Config latest = environment.config();
                    if (fresh == null || !fresh.kind.equals(found.kind) || !fresh.target.equals(found.target)
                            || !fresh.target.refresh() || !BiliPauseMatcher.safe(fresh.target, freshWindow)
                            || !latest.master || !contextual(latest) || locked() || !environment.consented()
                            || now - lastAction < 1500 || !environment.mayClick(pkg, latest)) return false;
                    lastAction = now;
                    pauseGate.attempt(fresh.kind, now);
                    boolean accepted = fresh.target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    beginVerification(fresh.target, pkg, latest, accepted);
                    return true;
                }
            } finally { current.recycle(); }
        }
    }

    private boolean tryNode(AccessibilityNodeInfo node, String pkg, Rect window, Config config, boolean videoMode) {
        if (!node.isVisibleToUser() || !node.isEnabled() || node.isPassword() || node.isEditable()
                || node.isCheckable() || node.isScrollable() || node.getPackageName() == null
                || !pkg.contentEquals(node.getPackageName())) return false;
        String text = node.getText() == null ? "" : node.getText().toString().trim();
        if (text.isEmpty() && node.getContentDescription() != null) text = node.getContentDescription().toString().trim();
        if (videoMode ? !VideoPolicy.label(text) || !videoGate.mayAttempt("video", lastScan)
                : nodeRule(node, pkg, config) == null) return false;
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        if (!safeNode(node,pkg,bounds,window,videoMode)) return false;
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
            if (!safeNode(node,pkg,bounds,currentWindow,videoMode)) return false;
        } finally { current.recycle(); }
        text = node.getText() == null ? "" : node.getText().toString().trim();
        if (text.isEmpty() && node.getContentDescription() != null) text = node.getContentDescription().toString().trim();
        // Revalidate latest configuration immediately before any side effect.
        Config latest = environment.config();
        long now = SystemClock.elapsedRealtime();
        if (!latest.master || !environment.consented() || locked() || (videoMode ? !video(latest) || !videoGate.mayAttempt("video", now) : !gate.canAttempt(pkg, now))
                || !Policy.allowedPackage(pkg, OWN_PACKAGE, latest.enabledApps, latest.whitelist)
                || (videoMode ? !VideoPolicy.label(text) : nodeRule(node, pkg, latest) == null)
                || now - lastAction < 1500 || !environment.mayClick(pkg, latest)) return false;
        lastAction = now;
        if (videoMode) videoGate.attempt("video", now);
        else gate.recordAttempt(now); // Even a failed action consumes the session budget.
        boolean success = node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        beginVerification(node, pkg, latest, success);
        stopContentEvents();
        return true;
    }

    private void beginVerification(AccessibilityNodeInfo node,String pkg,Config config,boolean accepted) {
        if(!accepted){environment.onAttempt(pkg,false);return;}
        cancelVerification(); verifying=AccessibilityNodeInfo.obtain(node);verifyingPackage=pkg;verifyingRevision=config.localRevision;
        outcome=new OutcomeGate();verificationReads=0;handler.postDelayed(verifyTask,180);
    }
    private void cancelVerification() {
        handler.removeCallbacks(verifyTask);
        if(verifying!=null)verifying.recycle();verifying=null;verifyingPackage=null;outcome=null;
    }
    private void verifyOutcome() {
        if(verifying==null)return;
        Config c=environment.config();String pkg=verifyingPackage;
        if(!c.master || !environment.consented() || locked() || c.localRevision!=verifyingRevision
                || !Policy.allowedPackage(pkg,OWN_PACKAGE,c.enabledApps,c.whitelist)) {cancelVerification();return;}
        AccessibilityNodeInfo root=environment.root();boolean valid=false,present=true;
        try {
            valid=root!=null && root.getPackageName()!=null && pkg.contentEquals(root.getPackageName());
            if(valid)present=verifying.refresh() && verifying.isVisibleToUser();
        }catch(RuntimeException stale){valid=false;}
        finally {if(root!=null)root.recycle();}
        boolean confirmed=outcome.observe(valid,present);
        if(confirmed || ++verificationReads>=3) {
            cancelVerification();environment.onAttempt(pkg,confirmed);
        } else handler.postDelayed(verifyTask,200);
    }

    private String nodeRule(AccessibilityNodeInfo node, String pkg, Config c) {
        String text = node.getText() == null ? null : node.getText().toString();
        String desc = node.getContentDescription() == null ? null : node.getContentDescription().toString();
        String label = text == null || text.trim().isEmpty() ? desc : text;
        // Added invariant for imported selectors: even ID/class conditions cannot click an arbitrary close/reward control.
        if (Policy.builtInMatches(label)) {
            NodeSelector.Node data = new NodeSelector.Node();
            data.text=text; data.desc=desc; data.id=node.getViewIdResourceName();
            data.name=node.getClassName()==null?null:node.getClassName().toString();
            data.clickable=node.isClickable(); data.visible=node.isVisibleToUser(); data.childCount=node.getChildCount();
            Rect r=new Rect(); node.getBoundsInScreen(r); data.width=r.width(); data.height=r.height();
            for(Rule rule:c.rules) if(rule.enabled && rule.packageName.equals(pkg) && rule.gkd!=null
                    && rule.gkd.matches(data,pkg,currentActivity,appVersion,SystemClock.elapsedRealtime()-foregroundSince)) return rule.id;
        }
        return Policy.matchingNodeRule(pkg, node.getText() == null ? null : node.getText().toString(),
                node.getContentDescription() == null ? null : node.getContentDescription().toString(), node.getViewIdResourceName(), c.builtin, c.rules);
    }

    private boolean safeNode(AccessibilityNodeInfo node,String pkg,Rect bounds,Rect window,boolean videoMode) {
        if(safe(bounds,window))return true;
        String label=node.getText()==null?"":node.getText().toString().trim();
        if(label.isEmpty() && node.getContentDescription()!=null)label=node.getContentDescription().toString().trim();
        if(!videoMode || !VideoPolicy.explicitPlayerSkip(pkg,node.getViewIdResourceName(),label)
                || bounds.left < window.left+window.width()*.5
                || !PausePolicy.safeBounds(bounds.left,bounds.top,bounds.right,bounds.bottom,window.left,window.top,window.right,window.bottom))return false;
        AccessibilityNodeInfo root=environment.root();
        if(root==null)return false;
        try {
            if(root.getWindowId()!=node.getWindowId() || root.getPackageName()==null || !pkg.contentEquals(root.getPackageName()))return false;
            java.util.List<AccessibilityNodeInfo> markers=root.findAccessibilityNodeInfosByViewId(VideoPolicy.YOUTUBE+":id/ad_progress_text");
            if(markers==null)return false;
            try {
                for(int i=0;i<Math.min(markers.size(),8);i++){
                    AccessibilityNodeInfo marker=markers.get(i);
                    if(marker.isVisibleToUser() && !marker.isPassword() && !marker.isEditable()
                            && pkg.contentEquals(marker.getPackageName()==null?"":marker.getPackageName()))return true;
                }
                return false;
            }finally {for(AccessibilityNodeInfo marker:markers)marker.recycle();}
        }finally {root.recycle();}
    }

    private boolean safe(Rect r, Rect w) {
        return Policy.safeBounds(r.left, r.top, r.right, r.bottom, w.left, w.top, w.right, w.bottom);
    }
}
