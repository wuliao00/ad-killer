package io.github.adkiller.service;

import android.graphics.Rect;
import android.os.Handler;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import io.github.adkiller.core.Policy;
import io.github.adkiller.core.AppVersion;
import io.github.adkiller.core.NodeSelector;
import io.github.adkiller.core.OutcomeGate;
import io.github.adkiller.core.Rule;
import io.github.adkiller.core.PausePolicy;
import io.github.adkiller.core.PauseGate;
import io.github.adkiller.core.VideoPolicy;
import io.github.adkiller.core.ScanBudget;
import io.github.adkiller.core.SessionGate;
import io.github.adkiller.data.Config;
import java.util.*;
import io.github.adkiller.core.WindowGate;
import io.github.adkiller.core.NodeScanPlan;
import io.github.adkiller.core.RuleIndex;
import io.github.adkiller.core.RuleMemo;
import io.github.adkiller.core.ReferenceCaptureFailure;

/** The same fail-closed engine is used in the app UID and in the authorized Shizuku UID. */
public final class NodeEngine {
    private static final String OWN_PACKAGE = "io.github.adkiller";
    public enum ReferencePhase { NONE, CAPTURE, SELECT, TARGET, REVALIDATE_CAPTURE, REVALIDATE_SELECT }
    public enum ReferenceReason { SELECTOR_OPERATIONS, SELECTOR_TIME, TREE_TIME, TREE_INPUT, INVALID_OR_STALE }
    /** At most one anonymous refusal per pass, delivered after the existing performance clocks.
     * No rule/package/node/selector/exception/absolute clock, storage or action authority. */
    public static final class ReferenceFailure {
        public final ReferencePhase phase;
        public final ReferenceReason reason;
        public final int operations;
        public final long elapsedNs;
        private ReferenceFailure(ReferencePhase phase,RuntimeException failure){
            this.phase=phase;
            if(failure instanceof io.github.adkiller.selector.SnapshotSelectors.Limit){
                io.github.adkiller.selector.SnapshotSelectors.Limit limit=(io.github.adkiller.selector.SnapshotSelectors.Limit)failure;
                reason=limit.getReason()==io.github.adkiller.selector.SnapshotSelectors.LimitReason.TIME
                        ?ReferenceReason.SELECTOR_TIME:ReferenceReason.SELECTOR_OPERATIONS;
                operations=limit.getOperations();elapsedNs=limit.getElapsedNanos();
            }else if(failure instanceof ReferenceCaptureFailure){
                ReferenceCaptureFailure capture=(ReferenceCaptureFailure)failure;
                reason=capture.reason==ReferenceCaptureFailure.Reason.TIME?ReferenceReason.TREE_TIME:ReferenceReason.TREE_INPUT;
                operations=-1;elapsedNs=capture.elapsedNs;
            }else{reason=ReferenceReason.INVALID_OR_STALE;operations=-1;elapsedNs=-1;}
        }
        @Override public String toString(){return "phase="+phase+" reason="+reason+" operations="+operations+" elapsedNs="+elapsedNs;}
    }
    public interface Environment {
        Config config();
        boolean consented();
        boolean locked();
        AccessibilityNodeInfo root();
        void onAttempt(String pkg, boolean success);
        boolean mayClick(String pkg, Config candidate);
        void windowEvents();
        default void performance(long cpu,long wall,int tier,int nodes,int queries,long events,long rejected,boolean memoHit){}
        default void referenceRefused(ReferenceFailure failure){}
        default boolean back() { return false; }
        /** Centre tap/long-press; only reachable after the explicit full-semantics opt-in. */
        default boolean tapCenter(Rect bounds, boolean longPress) { return false; }
        default long versionCode(String pkg) { return -1; }
        default AppVersion installedVersion(String pkg) { return new AppVersion(versionCode(pkg),null); }
    }
    private final Environment environment;
    private final Handler handler;
    private final SessionGate gate = new SessionGate();
    private final ScanBudget budget = new ScanBudget();
    private final PauseGate pauseGate = new PauseGate();
    private final PauseGate videoGate = new PauseGate();
    private String foreground, pendingPackage, currentActivity;
    private final io.github.adkiller.core.GkdActivityScope.Observation activityObservation=new io.github.adkiller.core.GkdActivityScope.Observation();
    private boolean startupOpen;
    private long lastScan, foregroundSince, activitySince=-1;
    private long appVersion = -1;
    private AppVersion appMetadata=AppVersion.UNKNOWN;
    private long lastAction = -3000;
    private final WindowGate windowGate=new WindowGate();
    private int activeWindow=-1,passIndex,passTier,passNodes,passQueries;
    private long windowStarted,eventCount,rejectedEvents;
    private boolean passMemoHit,passAttempted;
    private ReferencePhase referencePhase=ReferencePhase.NONE;
    private ReferenceFailure referenceFailure;
    private RuleIndex index;
    private String indexedPackage;
    private long indexedRevision;
    private final Map<Rule,io.github.adkiller.core.GkdTiming.State> timingStates=new IdentityHashMap<>();
    private long timingRevision=Long.MIN_VALUE;
    private io.github.adkiller.core.GkdSharing.Runtime sharedTiming;
    private RuleMemo verifyingMemo;
    private final io.github.adkiller.core.RuleMemoCache memos=new io.github.adkiller.core.RuleMemoCache();
    private io.github.adkiller.core.AdvancedSession advanced,verifyingAdvanced;
    private final Runnable scanTask = this::runPass;
    private AccessibilityNodeInfo verifying;
    private String verifyingPackage;
    private long verifyingRevision;
    private int verificationReads;
    private OutcomeGate outcome;
    private final Runnable verifyTask = this::verifyOutcome;
    private final Runnable expireTask = this::finishWindowScans;

    public NodeEngine(Handler handler, Environment environment) {
        this.handler = handler;
        this.environment = environment;
    }

    public void reset() {
        cancelVerification();
        handler.removeCallbacks(scanTask);
        handler.removeCallbacks(expireTask);

        referencePhase=ReferencePhase.NONE;referenceFailure=null;
        foreground = null; appVersion=-1;appMetadata=AppVersion.UNKNOWN; currentActivity = null; activitySince=-1; startupOpen = false;
        pauseGate.leave(); videoGate.leave();
        gate.reset();
        if(advanced!=null)advanced.stop();advanced=null;
        budget.reset();
        windowGate.reset();activityObservation.clear();prerequisites=null;activeWindow=-1;index=null;memos.clear();timingStates.clear();timingRevision=Long.MIN_VALUE;sharedTiming=null;
        environment.windowEvents();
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
                if(advanced!=null)advanced.stop();
                boolean accepted=environment.back();
                if(accepted && prerequisites!=null)prerequisites.clear();
                return accepted;
            } finally { fresh.recycle(); }
        } finally { root.recycle(); }
    }

    private boolean locked() { return environment.locked(); }
    private AppVersion readVersion(String pkg){
        try{AppVersion version=environment.installedVersion(pkg);return version==null?AppVersion.UNKNOWN:version;}
        catch(RuntimeException unavailable){return AppVersion.UNKNOWN;}
    }


    private boolean contextual(Config config) {
        return config.biliPause && PausePolicy.activity(foreground, currentActivity)
                && Policy.allowedPackage(foreground, OWN_PACKAGE, config.enabledApps, config.whitelist);
    }

    private boolean video(Config c) {
        return c.videoApps.contains(foreground) && Policy.allowedPackage(foreground, OWN_PACKAGE, c.enabledApps, c.whitelist);
    }

    public void event(int type,String pkg,String activity,int windowId,int changes) {
        eventCount++;
        // Gate before reading any tree or querying package versions. Content/animation events never enter.
        if(!WindowGate.relevant(type,changes)){rejectedEvents++;return;}
        Config config=environment.config();
        if(!config.master || !environment.consented() || locked()){rejectedEvents++;reset();return;}
        if(pkg==null || windowId<0){
            AccessibilityNodeInfo root=environment.root();
            if(root==null){rejectedEvents++;return;}
            try {pkg=root.getPackageName()==null?null:root.getPackageName().toString();windowId=root.getWindowId();}
            finally {root.recycle();}
        }
        if(pkg==null){rejectedEvents++;return;}
        long now=SystemClock.elapsedRealtime();
        boolean allowed=Policy.allowedPackage(pkg,OWN_PACKAGE,config.enabledApps,config.whitelist);
        if(!pkg.equals(foreground)){
            // Background window events must not reset the foreground session's one-attempt limit.
            AccessibilityNodeInfo active=environment.root();
            if(active==null){rejectedEvents++;return;}
            try{if(active.getPackageName()==null || !pkg.contentEquals(active.getPackageName()) || active.getWindowId()!=windowId){rejectedEvents++;return;}}
            finally{active.recycle();}
            now=SystemClock.elapsedRealtime(); // The active-window Binder read may have blocked.
            cancelVerification();handler.removeCallbacks(scanTask);handler.removeCallbacks(expireTask);
            foreground=pkg;if(advanced!=null)advanced.stop();advanced=null;prerequisites=null;currentActivity=null;activitySince=-1;startupOpen=allowed;foregroundSince=now;timingStates.clear();sharedTiming=null;timingRevision=Long.MIN_VALUE;
            appVersion=-1;appMetadata=AppVersion.UNKNOWN;
            gate.foreground(pkg,now);budget.reset();pauseGate.leave();videoGate.leave();
            if(allowed)handler.postDelayed(expireTask,SessionGate.WINDOW_MS);
        }
        if(prerequisites!=null && (windowId!=activeWindow || type==WindowGate.STATE && !java.util.Objects.equals(activity,currentActivity)))prerequisites.clear();
        if(type==WindowGate.STATE && activity!=null && (activity.startsWith(pkg+".") || PausePolicy.activity(pkg,activity)) && !activity.equals(currentActivity)){
            currentActivity=activity;activitySince=now;
        }
        activityObservation.observe(pkg,activity,windowId,type==WindowGate.STATE);
        if(prerequisites!=null && activityObservation.get(pkg,windowId)==null)prerequisites.clear();
        if(advanced!=null && !advanced.context(pkg,activityObservation.get(pkg,windowId),windowId,config.localRevision,appMetadata,now))advanced.stop();
        windowGate.foreground(pkg,config.localRevision);
        if(!allowed || (!(startupOpen && gate.canAttempt(pkg,now)) && !contextual(config) && !video(config))){rejectedEvents++;return;}
        if(!windowGate.admit(windowId,currentActivity)){
            // Re-entering an already-admitted window/activity (same windowId) does not reset the
            // pass budget, but it must become the active window again. Otherwise a content-event
            // pause scan compares against a stale windowId after normal in-app navigation.
            if(contextual(config)){pendingPackage=pkg;activeWindow=windowId;}
            rejectedEvents++;return;
        }
        // Re-read installed version once per admitted context, including same-package window replacements.
        appMetadata=readVersion(pkg);appVersion=appMetadata.code;
        if(advanced==null && config.advancedApps.contains(pkg))advanced=new io.github.adkiller.core.AdvancedSession(pkg,activityObservation.get(pkg,windowId),windowId,config.localRevision,appMetadata,foregroundSince);
        // A new window invalidates pending reads/verification; duplicate events do not reset its timers.
        cancelVerification();handler.removeCallbacks(scanTask);
        clearPendingTiming();
        pendingPackage=pkg;activeWindow=windowId;windowStarted=SystemClock.elapsedRealtime();passIndex=0;
        handler.postDelayed(scanTask,WindowGate.delay(0));
        environment.windowEvents();
    }
    /**
     * A text change in the Bilibili player can reveal the later pause-ad affordance without a new
     * window. Only the pause matcher runs here (never a general scan): bounded by PauseGate's
     * 750ms interval and the same attempt/cooldown limits as the window-triggered path.
     */
    public void contentEvent(String pkg) { contentEvent(pkg, null); }

    /**
     * A text change in the Bilibili player can reveal the later pause-ad affordance without a new
     * window. Only the pause matcher runs here (never a general scan): bounded by PauseGate's
     * 750ms interval and the same attempt/cooldown limits as the window-triggered path.
     * When a complete source-local leaf snapshot says MISS we skip the full scan; HIT and every
     * unknown shape fall through to the unchanged full matcher (it never authorizes a click).
     */
    public void contentEvent(String pkg, android.view.accessibility.AccessibilityEvent snapshot) {
        Config config=environment.config();
        if(!config.master || config.privileged || !config.biliPause || !environment.consented() || locked())return;
        if(verifying!=null || pkg==null || !pkg.equals(foreground) || !contextual(config)
                || !Policy.allowedPackage(pkg,OWN_PACKAGE,config.enabledApps,config.whitelist))return;
        long now=SystemClock.elapsedRealtime();
        if(!pauseGate.scan(now))return;
        if(snapshot!=null && activeWindow>=0 && snapshot.getWindowId()==activeWindow && !pauseGate.needsAbsenceObservation()){
            if(BiliPauseSourceHint.inspect(snapshot,currentActivity)==io.github.adkiller.core.PauseSourceHint.Verdict.MISS)return;
        }
        AccessibilityNodeInfo root=environment.root();
        if(root==null)return;
        try {
            if(root.getWindowId()!=activeWindow)return;
            Rect window=new Rect();root.getBoundsInScreen(window);
            tryPause(root,window,pkg,config);
        } finally {root.recycle();}
    }
    private void runPass(){

        if(!(advanced!=null && advancedWindow(environment.config(),SystemClock.elapsedRealtime())) && SystemClock.elapsedRealtime()-windowStarted>WindowGate.delay(WindowGate.passes()-1)+350)return;
        scan(pendingPackage);
        long now=SystemClock.elapsedRealtime();
        Config c=environment.config();
        if(passAttempted || verifying!=null || !c.master || !environment.consented() || locked() || pendingPackage==null
                || !pendingPackage.equals(foreground) || !(startupOpen && (gate.canAttempt(pendingPackage,now) || advancedWindow(c,now)) || contextual(c) || video(c)))return;
        if(++passIndex<WindowGate.passes()){
            handler.postDelayed(scanTask,WindowGate.followupDelay(passIndex,windowStarted,lastScan,now));
        }
    }
    private void finishWindowScans() {
        handler.removeCallbacks(scanTask);handler.removeCallbacks(expireTask);startupOpen=false;
        if(advanced!=null)advanced.stop();
        environment.windowEvents();
    }
    private RuleIndex index(Config c,String pkg){
        if(index==null || indexedRevision!=c.localRevision || !pkg.equals(indexedPackage)){
            index=new RuleIndex(pkg,c.rules);indexedPackage=pkg;indexedRevision=c.localRevision;
        }
        return index;
    }
    private void scan(String pkg) {
        passAttempted=false;
        if(verifying!=null || pkg==null)return;
        Config config=environment.config();lastScan=SystemClock.elapsedRealtime();
        if(!config.master || !environment.consented() || locked() || !pkg.equals(foreground)
                || !Policy.allowedPackage(pkg,OWN_PACKAGE,config.enabledApps,config.whitelist))return;
        boolean startup=startupOpen && (gate.canAttempt(pkg,lastScan) || advancedWindow(config,lastScan));
        boolean continuing=advanced!=null && advanced.hasAttempted();
        boolean scene=!continuing && contextual(config) && pauseGate.scan(lastScan),videoScan=!continuing && video(config) && videoGate.scan(lastScan);
        if(!startup && !scene && !videoScan)return;
        if(startup && !budget.tryScan(lastScan)){finishWindowScans();return;}
        long cpu=android.os.Debug.threadCpuTimeNanos(),wall=SystemClock.elapsedRealtimeNanos();
        passTier=1;passNodes=passQueries=0;passMemoHit=passAttempted=false;
        referencePhase=ReferencePhase.NONE;referenceFailure=null;
        AccessibilityNodeInfo root=null;
        List<AccessibilityNodeInfo> tree=new ArrayList<>();ArrayDeque<AccessibilityNodeInfo> queue=new ArrayDeque<>();
        try {
            RuleIndex scoped=index(config,pkg);
            NodeScanPlan plan=new NodeScanPlan(scoped,startup,config.builtin,scene,videoScan,gate.canAttempt(pkg,lastScan));
            // A disabled/empty plan consumes its scheduled observation, but reads no Android tree.
            if(!plan.needsRoot)return;
            root=environment.root();
            if(root==null || root.getWindowId()!=activeWindow || root.getPackageName()==null || !pkg.contentEquals(root.getPackageName()))return;
            Rect window=new Rect();root.getBoundsInScreen(window);
            // L1 completes before L2: cheap indexed node lookups, then a single bounded tree buffer.
            if(plan.nativeL1 && tryFast(root,window,pkg,config))return;
            if(plan.needsMainTree)queue.add(AccessibilityNodeInfo.obtain(root));
            while(!queue.isEmpty() && tree.size()<300){
                AccessibilityNodeInfo node=queue.removeFirst();
                if(node.isPassword() || node.isEditable() || !node.isVisibleToUser() || node.getPackageName()==null || !pkg.contentEquals(node.getPackageName())){node.recycle();continue;}
                tree.add(node);passNodes++;
                for(int i=0;i<node.getChildCount() && queue.size()+tree.size()<300;i++){
                    AccessibilityNodeInfo child=node.getChild(i);if(child!=null)queue.addLast(child);
                }
            }
            if(plan.nativeL1)for(AccessibilityNodeInfo node:tree)if(tryNode(node,pkg,window,config,false,1))return;
            if(scene && tryPause(root,window,pkg,config))return;
            boolean videoPresent=false;
            if(videoScan)for(AccessibilityNodeInfo node:tree){
                String label=node.getText()==null?"":node.getText().toString().trim();
                if(label.isEmpty() && node.getContentDescription()!=null)label=node.getContentDescription().toString().trim();
                if(VideoPolicy.label(label))videoPresent=true;
                if(tryNode(node,pkg,window,config,true,1))return;
            }
            if(videoScan && queue.isEmpty() && tree.size()<300)videoGate.observed(videoPresent,lastScan);
            if(startup && !index(config,pkg).subscriptionRules.isEmpty()){
                passTier=2;
                if(plan.legacyL2)
                    for(AccessibilityNodeInfo node:tree)if(tryNode(node,pkg,window,config,false,2))return;
                // Never reuse the permissive L1 buffer as evidence of absence or relationship safety.
                if(plan.referenceL2 && tryReferences(pkg,config))return;
                referencePhase=ReferencePhase.NONE;
            }
        }catch(RuntimeException stale){
            if(advanced!=null && advanced.hasAttempted())advanced.stop();
            if(referencePhase!=ReferencePhase.NONE)referenceFailure=new ReferenceFailure(referencePhase,stale);
            clearPendingTiming();
            /* Closed, incomplete or replaced windows never produce coordinate fallback. */
        }
        finally {
            for(AccessibilityNodeInfo node:tree)node.recycle();while(!queue.isEmpty())queue.removeFirst().recycle();if(root!=null)root.recycle();
            try{environment.performance(Math.max(0,android.os.Debug.threadCpuTimeNanos()-cpu),Math.max(0,SystemClock.elapsedRealtimeNanos()-wall),
                    passTier,passNodes,passQueries,eventCount,rejectedEvents,passMemoHit);}catch(RuntimeException ignored){}
            ReferenceFailure refused=referenceFailure;referenceFailure=null;referencePhase=ReferencePhase.NONE;
            if(refused!=null)try{environment.referenceRefused(refused);}catch(RuntimeException ignored){}
        }
    }
    private long timingElapsed(io.github.adkiller.core.GkdTiming timing,long now){
        long origin=timing.inherited && timing.reset==io.github.adkiller.core.GkdTiming.Reset.ACTIVITY?activitySince:foregroundSince;
        return origin<0 || now<origin?-1:now-origin;
    }
    private io.github.adkiller.core.GkdTiming.State timingState(Rule rule,long now){
        if(rule.gkd.timing==null)return null;
        if(rule.gkd.sharing!=null)return sharedTiming==null?null:sharedTiming.state(rule,timingElapsed(rule.gkd.timing,now),now);
        return timingStates.computeIfAbsent(rule,ignored->new io.github.adkiller.core.GkdTiming.State());
    }
    private boolean timingEligible(Rule rule,long now){
        if(rule.gkd.timing==null)return true;
        io.github.adkiller.core.GkdTiming.State state=timingState(rule,now);
        return state!=null && state.eligible(rule.gkd.timing,timingElapsed(rule.gkd.timing,now),now);
    }
    private void clearPendingTiming(){
        if(sharedTiming!=null)sharedTiming.missing();
        for(io.github.adkiller.core.GkdTiming.State state:timingStates.values())state.missing();
    }
    private io.github.adkiller.core.GkdPrerequisites.Runtime prerequisites;
    private boolean advancedWindow(Config c,long now){
        if(advanced==null)return false;
        if(!c.advancedApps.contains(foreground) || !c.master || !startupOpen){advanced.stop();return false;}
        return advanced.context(foreground,activityObservation.get(foreground,activeWindow),activeWindow,c.localRevision,appMetadata,now) && advanced.canScan(now);
    }
    private boolean advancedCandidate(Rule rule,long now){
        return advancedWindow(environment.config(),now) && prerequisiteEligible(rule) && advanced.canAttempt(rule,now);
    }
    private boolean prerequisiteEligible(Rule rule){
        return rule.gkd.prerequisites==null || prerequisites!=null && prerequisites.eligible(rule);
    }
    private void acceptedReference(NodeCheck reference){
        if(reference!=null)reference.accepted();
        else if(prerequisites!=null)prerequisites.clear(); // Unrelated/native/video acceptance invalidates the trigger.
    }
    private String activityFor(io.github.adkiller.core.GkdSpec spec){
        return spec.activityScope==null?currentActivity:activityObservation.get(foreground,activeWindow);
    }
    private boolean tryReferences(String pkg,Config config){
        List<Rule> references=new ArrayList<>();
        RuleIndex ix=index(config,pkg);boolean ordered=ix.orderedSubscriptions;
        for(Rule rule:ix.subscriptionRules)if((rule.gkd.reference || ordered) && (config.fullSemantics || "click".equals(rule.gkd.action)))references.add(rule);
        if(references.isEmpty())return false;
        if(timingRevision!=config.localRevision){timingStates.clear();sharedTiming=new io.github.adkiller.core.GkdSharing.Runtime(config.rules);prerequisites=new io.github.adkiller.core.GkdPrerequisites.Runtime(config.rules);timingRevision=config.localRevision;}
        // Do not pay for an additional complete Binder snapshot when every timed rule is waiting/expired.
        long eligibleAt=SystemClock.elapsedRealtime();
        references.removeIf(rule->advanced!=null && advanced.hasAttempted() && !advancedCandidate(rule,eligibleAt) || !prerequisiteEligible(rule) || !rule.gkd.contextMatches(pkg,activityFor(rule.gkd),appVersion,appMetadata.name,eligibleAt-foregroundSince)
                || !timingEligible(rule,eligibleAt));
        if(references.isEmpty())return false;
        referencePhase=ReferencePhase.CAPTURE;
        long started=SystemClock.elapsedRealtime();int evaluated=0,candidates=0;
        AccessibilityNodeInfo root=environment.root();if(root==null){clearPendingTiming();return false;}
        try{
            if(root.getWindowId()!=activeWindow || root.getPackageName()==null || !pkg.contentEquals(root.getPackageName())){
                clearPendingTiming();return false;
            }
            Rect window=new Rect();root.getBoundsInScreen(window);
            try(GkdTree snapshot=GkdTree.capture(root,pkg,ordered)){
                for(Rule rule:references){
                    if(++evaluated>32 || SystemClock.elapsedRealtime()-started>250)return false;
                    if(!prerequisiteEligible(rule) || !rule.gkd.contextMatches(pkg,activityFor(rule.gkd),appVersion,appMetadata.name,SystemClock.elapsedRealtime()-foregroundSince))continue;
                    long observed=SystemClock.elapsedRealtime();
                    io.github.adkiller.core.GkdTiming.State timing=timingState(rule,observed);
                    if(rule.gkd.timing!=null && timing==null)continue;
                    if(timing!=null && !timing.eligible(rule.gkd.timing,timingElapsed(rule.gkd.timing,observed),observed))continue;
                    referencePhase=ReferencePhase.SELECT;
                    int[] matches=referenceTargets(rule.gkd,snapshot,pkg,ordered);
                    referencePhase=ReferencePhase.TARGET;
                    if(timing!=null){
                        if(matches.length==0){timing.missing();continue;}
                        observed=SystemClock.elapsedRealtime();
                        if(!timing.positive(rule.gkd.timing,timingElapsed(rule.gkd.timing,observed),observed))continue;
                    }
                    for(int target:matches){
                        AccessibilityNodeInfo node=snapshot.nodes.get(target);
                        String label=node.getText()==null || node.getText().toString().trim().isEmpty()
                                ? (node.getContentDescription()==null?null:node.getContentDescription().toString()):node.getText().toString();
                        Rect r=new Rect();node.getBoundsInScreen(r);
                        if(!Policy.builtInMatches(label) || !safe(r,window))continue;
                        if(++candidates>8 || SystemClock.elapsedRealtime()-started>250)return false;
                        boolean[] initial={true};
                        NodeCheck check=new NodeCheck(){
                          @Override public boolean matches(AccessibilityNodeInfo n,Config c){
                            if(c.localRevision!=config.localRevision || !c.rules.contains(rule) || !rule.enabled || !prerequisiteEligible(rule)
                                    || !rule.gkd.contextMatches(pkg,activityFor(rule.gkd),appVersion,appMetadata.name,SystemClock.elapsedRealtime()-foregroundSince))return false;
                            if(initial[0]){initial[0]=false;return n.equals(node);}
                            boolean valid=referenceStillMatches(rule,n,pkg,ordered);
                            if(valid && (rule.gkd.versionName!=null || rule.gkd.versionCode!=null || advanced!=null && rule.gkd.prerequisites!=null)){
                                // Metadata IPC is BEFORE the final lock/config/clock-only gates.
                                // A package update is never allowed to reuse an earlier admission.
                                AppVersion fresh=readVersion(pkg);
                                if(advanced!=null && !appMetadata.same(fresh))advanced.stop();
                                valid=appMetadata.same(fresh) && rule.gkd.contextMatches(pkg,activityFor(rule.gkd),fresh.code,fresh.name,
                                        SystemClock.elapsedRealtime()-foregroundSince);
                            }
                            if(!valid && timing!=null)timing.missing();
                            return valid;
                          }
                          @Override public boolean ready(long now){
                              return prerequisiteEligible(rule) && (timing==null || timing.ready(rule.gkd.timing,timingElapsed(rule.gkd.timing,now),now));
                          }
                          @Override public void attempted(long now){if(timing!=null)timing.attempted(now);}
                          @Override public void accepted(){if(prerequisites!=null)prerequisites.accepted(rule);}
                          @Override public boolean advanced(long now){return advancedCandidate(rule,now);}
                          @Override public String action(){return rule.gkd.action;}
                          @Override public boolean beginAdvanced(long now){return advanced!=null && advanced.attempted(rule,now);}
                        };
                        if(tryNode(node,pkg,window,config,false,2,check))return true;
                    }
                }
            }
        }finally{root.recycle();}
        return false;
    }
    private int[] referenceTargets(io.github.adkiller.core.GkdSpec spec,GkdTree snapshot,String pkg,boolean ordered){
        if(!spec.reference){
            if(!ordered || snapshot.legacy.size()!=snapshot.data.size())throw new IllegalStateException("Incomplete legacy snapshot");
            // Mixed historical single-node rules retain their original predicate and BFS target order;
            // never reinterpret an enabled old rule through a different selector language.
            long started=System.nanoTime(),previous=started;java.util.List<Integer> found=new java.util.ArrayList<>();
            for(int i=0;i<snapshot.legacy.size();i++){
                long now=System.nanoTime();
                if(Thread.currentThread().isInterrupted() || now<previous || now-started<0 || now-started>=10000000L)
                    throw new IllegalStateException("Incomplete ordered legacy evaluation");
                previous=now;
                if(spec.matches(snapshot.legacy.get(i),pkg,currentActivity,appVersion,SystemClock.elapsedRealtime()-foregroundSince))found.add(i);
            }
            long ended=System.nanoTime();
            if(Thread.currentThread().isInterrupted() || ended<previous || ended-started<0 || ended-started>=10000000L)
                throw new IllegalStateException("Incomplete ordered legacy evaluation");
            int[] result=new int[found.size()];for(int i=0;i<result.length;i++)result[i]=found.get(i);return result;
        }
        io.github.adkiller.selector.SnapshotSelectors.SnapshotIndex evaluationIndex=snapshot.evaluationIndex();
        if(!spec.compound && ordered)return io.github.adkiller.selector.SnapshotSelectors.findCompleteCached(spec.expression(),evaluationIndex,10000,10000000L);
        if(!spec.compound)return io.github.adkiller.selector.SnapshotSelectors.findCached(spec.expression(),evaluationIndex,10000,10000000L);
        // v7 matchRoot selects the query START, never root-only matching. Both true and false
        // use this runtime's existing full window-root snapshot; descendants remain queryable.
        // No event-source subtree or live-node fallback is introduced by queryScope metadata.
        // Do not turn incomplete negative queries into empty matches: matchRule must propagate failure.
        int target=io.github.adkiller.selector.SnapshotSelectors.matchRuleCached(spec.positiveMatches,spec.anyMatches,
                spec.excludeMatches,spec.excludeAllMatches,evaluationIndex,10000,10000000L);
        return target<0?new int[0]:new int[]{target};
    }
    private boolean referenceStillMatches(Rule rule,AccessibilityNodeInfo target,String pkg,boolean ordered){
        referencePhase=ReferencePhase.REVALIDATE_CAPTURE;
        AccessibilityNodeInfo root=environment.root();if(root==null)return false;
        try{
            if(root.getWindowId()!=target.getWindowId())return false;
            try(GkdTree fresh=GkdTree.capture(root,pkg,ordered)){
                referencePhase=ReferencePhase.REVALIDATE_SELECT;
                for(int index:referenceTargets(rule.gkd,fresh,pkg,ordered))
                    if(target.equals(fresh.nodes.get(index)))return true;
            }
            return false;
        }finally{root.recycle();}
    }
    private interface NodeCheck {
        boolean matches(AccessibilityNodeInfo node,Config config);
        default boolean ready(long now){return true;}
        default void attempted(long now){}
        default void accepted(){}
        default boolean advanced(long now){return false;}
        default boolean beginAdvanced(long now){return false;}
        /** GKD action of the matched rule; click is the historical behaviour. */
        default String action(){return "click";}
    }

    private boolean tryFast(AccessibilityNodeInfo root,Rect window,String pkg,Config c){
        int[] candidates={0};
        for(RuleMemo memo:memos.hints(pkg,currentActivity,appMetadata,window.left,window.top,window.width(),window.height())){
            if(passQueries>=8)break;
            if(!memo.context(pkg,currentActivity,appMetadata,window.left,window.top,window.width(),window.height()))continue;
            if(query(root,window,pkg,c,memo.viewId,true,memo,candidates)){passMemoHit=true;return true;}
        }
        RuleIndex ix=index(c,pkg);
        for(String id:ix.ids){if(passQueries>=8)break;if(query(root,window,pkg,c,id,true,null,candidates))return true;}
        for(String text:ix.texts){if(passQueries>=8)break;if(query(root,window,pkg,c,text,false,null,candidates))return true;}
        if(c.builtin)for(String text:new String[]{"跳过","Skip"})if(passQueries<10 && query(root,window,pkg,c,text,false,null,candidates))return true;
        return false;
    }
    private boolean query(AccessibilityNodeInfo root,Rect window,String pkg,Config c,String value,boolean id,RuleMemo memo,int[] count){
        passQueries++;
        List<AccessibilityNodeInfo> results=id?root.findAccessibilityNodeInfosByViewId(value):root.findAccessibilityNodeInfosByText(value);
        if(results==null)return false;
        try{
            for(AccessibilityNodeInfo node:results){
                if(count[0]++>=16)break;passNodes++;
                if(!safeLineage(node,root,pkg))continue;
                if(memo!=null){
                    CharSequence memoText=node.getText(),memoDesc=node.getContentDescription();
                    if(!memo.candidate(memoText==null?null:memoText.toString(),memoDesc==null?null:memoDesc.toString(),node.getViewIdResourceName()))continue;
                    Rect r=new Rect();node.getBoundsInScreen(r);
                    if(!memo.geometry(relative(r.left,window.left,window.width()),relative(r.top,window.top,window.height()),
                            relative(r.right,window.left,window.width()),relative(r.bottom,window.top,window.height())))continue;
                }
                if(tryNode(node,pkg,window,c,false,1,null,memo))return true;
            }
            return false;
        }finally{for(AccessibilityNodeInfo node:results)node.recycle();}
    }
    private boolean safeLineage(AccessibilityNodeInfo node,AccessibilityNodeInfo root,String pkg){
        AccessibilityNodeInfo current=AccessibilityNodeInfo.obtain(node);
        try{
            for(int depth=0;depth<32;depth++){
                if(current==null || !current.isVisibleToUser() || current.isPassword() || current.isEditable()
                        || current.getWindowId()!=root.getWindowId() || current.getPackageName()==null || !pkg.contentEquals(current.getPackageName()))return false;
                if(current.equals(root))return true;
                AccessibilityNodeInfo parent=current.getParent();current.recycle();current=parent;
            }
            return false;
        }finally{if(current!=null)current.recycle();}
    }
    private static int relative(int value,int origin,int size){return size<=0?-1:(int)(((long)value-origin)*10000/size);}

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
                    if(advanced!=null)advanced.stop();
                    passAttempted=true;
                    boolean accepted = fresh.target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    if(accepted)acceptedReference(null);
                    beginVerification(fresh.target, pkg, latest, accepted);
                    return true;
                }
            } finally { current.recycle(); }
        }
    }

    private boolean tryNode(AccessibilityNodeInfo node, String pkg, Rect window, Config config, boolean videoMode,int tier) {
        return tryNode(node,pkg,window,config,videoMode,tier,null);
    }
    private boolean tryNode(AccessibilityNodeInfo node, String pkg, Rect window, Config config, boolean videoMode,int tier,NodeCheck reference) {
        return tryNode(node,pkg,window,config,videoMode,tier,reference,null);
    }
    private boolean tryNode(AccessibilityNodeInfo node, String pkg, Rect window, Config config, boolean videoMode,int tier,NodeCheck reference,RuleMemo hint) {
        String action = reference == null ? "click" : reference.action();
        if (!config.fullSemantics && !"click".equals(action)) return false;
        if (!node.isVisibleToUser() || !node.isEnabled() || node.isPassword() || node.isEditable()
                || node.isCheckable() || node.isScrollable() || node.getPackageName() == null
                || !pkg.contentEquals(node.getPackageName())) return false;
        String text = node.getText() == null ? "" : node.getText().toString().trim();
        if (text.isEmpty() && node.getContentDescription() != null) text = node.getContentDescription().toString().trim();
        if (videoMode ? !VideoPolicy.label(text) || !videoGate.mayAttempt("video", lastScan)
                : reference==null ? nodeRule(node, pkg, config,tier)==null : !Policy.builtInMatches(text) || !reference.matches(node,config)) return false;
        // Only the built-in explicit-ad-close rule may use the additional lower-centre region.
        // Imported/custom/video/reference rules retain their previous geometry and labels.
        boolean adClose=!videoMode && reference==null && tier==1 && config.builtin
                && "builtin.ad_close".equals(nodeRule(node,pkg,config,tier));
        boolean countdownSkip=!videoMode && reference==null && tier==1 && config.builtin
                && "builtin.skip".equals(nodeRule(node,pkg,config,tier)) && Policy.countdownSkip(text);
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        if (!safeNode(node,pkg,bounds,window,videoMode,adClose,countdownSkip)) return false;
        // No ancestor/coordinate fallback: clicking a container can open the ad itself.
        if (!actionable(action, node, config.fullSemantics)) return false;
        // A node can become stale while an app changes screens. Refresh and verify the active window.
        if (!node.refresh() || !node.isVisibleToUser() || !node.isEnabled()
                || node.isPassword() || node.isEditable() || node.isCheckable() || node.isScrollable()
                || node.getPackageName() == null || !pkg.contentEquals(node.getPackageName())) return false;
        if (!actionable(action, node, config.fullSemantics)) return false;
        AccessibilityNodeInfo current = environment.root();
        if (current == null) return false;
        Rect currentWindow = new Rect();
        try {
            if (current.getWindowId() != node.getWindowId() || current.getPackageName() == null
                    || !pkg.contentEquals(current.getPackageName())) return false;
            current.getBoundsInScreen(currentWindow);
            node.getBoundsInScreen(bounds);
            if (!safeNode(node,pkg,bounds,currentWindow,videoMode,adClose,countdownSkip)) return false;
        } finally { current.recycle(); }
        text = node.getText() == null ? "" : node.getText().toString().trim();
        boolean fromNodeText=!text.isEmpty();
        if (text.isEmpty() && node.getContentDescription() != null) text = node.getContentDescription().toString().trim();
        // Relation revalidation may perform bounded IPC; do it BEFORE the final lock/config/time gates.
        if(reference!=null && !reference.matches(node,environment.config()))return false;
        if(reference!=null)referencePhase=ReferencePhase.TARGET;
        if(hint!=null && (!hint.resolvedCandidate(text,fromNodeText?RuleMemo.Source.TEXT:RuleMemo.Source.DESCRIPTION,node.getViewIdResourceName())
                || !hint.context(pkg,currentActivity,appMetadata,currentWindow.left,currentWindow.top,currentWindow.width(),currentWindow.height())
                || !hint.geometry(relative(bounds.left,currentWindow.left,currentWindow.width()),relative(bounds.top,currentWindow.top,currentWindow.height()),
                        relative(bounds.right,currentWindow.left,currentWindow.width()),relative(bounds.bottom,currentWindow.top,currentWindow.height()))))return false;
        RuleMemo memo=null;
        if(tier==1 && !videoMode && !adClose)try{
            memo=new RuleMemo(pkg,currentActivity,appVersion,node.getViewIdResourceName(),text,currentWindow.width(),currentWindow.height(),
                    relative(bounds.left,currentWindow.left,currentWindow.width()),relative(bounds.top,currentWindow.top,currentWindow.height()),
                    relative(bounds.right,currentWindow.left,currentWindow.width()),relative(bounds.bottom,currentWindow.top,currentWindow.height()),
                    new RuleMemo.Scope(appMetadata.name,currentWindow.left,currentWindow.top,
                            fromNodeText?RuleMemo.Source.TEXT:RuleMemo.Source.DESCRIPTION));
        }catch(IllegalArgumentException invalid){ /* Unknown activity/version/ID is not memorized. */ }
        // Revalidate latest configuration immediately before any side effect.
        Config latest = environment.config();
        long now = SystemClock.elapsedRealtime();
        if (!latest.master || !environment.consented() || locked() || (videoMode ? !video(latest) || !videoGate.mayAttempt("video", now) : !gate.canAttempt(pkg, now) && !(reference!=null && reference.advanced(now)))
                || !Policy.allowedPackage(pkg, OWN_PACKAGE, latest.enabledApps, latest.whitelist)
                || (videoMode ? !VideoPolicy.label(text) : reference==null ? nodeRule(node, pkg, latest,tier)==null : !Policy.builtInMatches(text) || latest.localRevision!=config.localRevision)
                || adClose && (!latest.builtin || !"builtin.ad_close".equals(nodeRule(node,pkg,latest,tier)))
                || countdownSkip && (!latest.builtin || !"builtin.skip".equals(nodeRule(node,pkg,latest,tier)) || !Policy.countdownSkip(text))
                || !"click".equals(action) && !latest.fullSemantics
                || now - lastAction < 1500 || !environment.mayClick(pkg, latest)) return false;
        // Clock-only timing check after authorization/IPC: delay expiry never queues an old node.
        now=SystemClock.elapsedRealtime();
        if(reference!=null && !reference.ready(now))return false;
        io.github.adkiller.core.AdvancedSession dispatch=reference!=null && reference.advanced(now)?advanced:null;
        if(!videoMode && !gate.canAttempt(pkg,now) && dispatch==null)return false;
        if(dispatch!=null && !reference.beginAdvanced(now))return false;
        if(dispatch==null && advanced!=null)advanced.stop();
        lastAction = now;
        if (videoMode) videoGate.attempt("video", now);
        else gate.recordAttempt(now); // Even a failed action consumes the session budget.
        passAttempted=true;
        if(reference!=null)reference.attempted(now);
        boolean success = perform(action, node, bounds, latest.fullSemantics);
        if(success)acceptedReference(reference);
        beginVerification(node, pkg, latest, success);verifyingMemo=success?memo:null;
        if(dispatch!=null){
            if(success && verifying!=null)verifyingAdvanced=dispatch;else dispatch.stop();
        }
        if(dispatch==null || !success)finishWindowScans();
        return true;
    }

    /** Node-level preconditions per action. Centre fallbacks exist only in the opt-in mode. */
    private static boolean actionable(String action, AccessibilityNodeInfo node, boolean full) {
        switch (action) {
            case "click": return full || node.isClickable() && node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
            case "clickNode": return node.isClickable() && node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
            case "longClickNode": return node.isLongClickable() && node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_LONG_CLICK);
            case "longClick": case "clickCenter": case "longClickCenter": case "back": case "none": return true;
            default: return false; // swipe and unknown actions are never executed
        }
    }
    private boolean perform(String action, AccessibilityNodeInfo node, Rect bounds, boolean full) {
        switch (action) {
            case "click":
                if (!full) return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                if (node.isClickable() && node.getActionList().contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
                        && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                return environment.tapCenter(bounds, false);
            case "clickNode": return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            case "clickCenter": return environment.tapCenter(bounds, false);
            case "longClickNode": return node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK);
            case "longClick":
                if (node.isLongClickable() && node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true;
                return environment.tapCenter(bounds, true);
            case "longClickCenter": return environment.tapCenter(bounds, true);
            case "back": return environment.back();
            case "none": return true;
            default: return false;
        }
    }
    private void beginVerification(AccessibilityNodeInfo node,String pkg,Config config,boolean accepted) {
        if(!accepted){environment.onAttempt(pkg,false);return;}
        cancelVerification(); verifying=AccessibilityNodeInfo.obtain(node);verifyingPackage=pkg;verifyingRevision=config.localRevision;
        outcome=new OutcomeGate();verificationReads=0;handler.postDelayed(verifyTask,180);
    }
    private void cancelVerification() {
        if(verifyingAdvanced!=null)verifyingAdvanced.stop();verifyingAdvanced=null;
        handler.removeCallbacks(verifyTask);
        if(verifying!=null)verifying.recycle();verifying=null;verifyingPackage=null;outcome=null;verifyingMemo=null;
    }
    private void verifyOutcome() {
        if(verifying==null)return;
        Config c=environment.config();String pkg=verifyingPackage;
        if(!c.master || !environment.consented() || locked() || c.localRevision!=verifyingRevision
                || !Policy.allowedPackage(pkg,OWN_PACKAGE,c.enabledApps,c.whitelist)) {cancelVerification();return;}
        AccessibilityNodeInfo root=environment.root();boolean valid=false,present=true;Rect verifiedWindow=null;
        try {
            valid=root!=null && root.getPackageName()!=null && pkg.contentEquals(root.getPackageName());
            if(valid && verifyingAdvanced!=null)valid=root.getWindowId()==activeWindow
                    && c.advancedApps.contains(pkg) && verifyingAdvanced.context(pkg,activityObservation.get(pkg,activeWindow),activeWindow,c.localRevision,appMetadata,SystemClock.elapsedRealtime());
            if(valid){
                present=verifying.refresh() && verifying.isVisibleToUser();
                if(verifyingMemo!=null){verifiedWindow=new Rect();root.getBoundsInScreen(verifiedWindow);}
            }
        }catch(RuntimeException stale){valid=false;}
        finally {if(root!=null)root.recycle();}
        boolean confirmed=outcome.observe(valid,present);
        if(confirmed || ++verificationReads>=3) {
            RuleMemo memo=verifyingMemo;long revision=verifyingRevision,memoGeneration=memos.generation();
            io.github.adkiller.core.AdvancedSession finished=verifyingAdvanced;verifyingAdvanced=null;
            cancelVerification();environment.onAttempt(pkg,confirmed);
            // Hint publication is not action authorization. Read package metadata only after confirmed
            // disappearance, outside scan clocks, then recheck reset/config/policy before retaining it.
            if(confirmed && memo!=null && verifiedWindow!=null){
                AppVersion fresh=readVersion(pkg);Config latest=environment.config();
                if(revision==latest.localRevision && latest.master && environment.consented() && !locked()
                        && pkg.equals(foreground) && Policy.allowedPackage(pkg,OWN_PACKAGE,latest.enabledApps,latest.whitelist)
                        && memo.context(pkg,currentActivity,fresh,verifiedWindow.left,verifiedWindow.top,verifiedWindow.width(),verifiedWindow.height()))
                    memos.remember(memo,memoGeneration);
            }
            if(finished!=null && advanced==finished){
                long now=SystemClock.elapsedRealtime();finished.completed(confirmed,now);
                if(advancedWindow(environment.config(),now)){
                    long delay=finished.continuationDelay(now);
                    if(delay>=0){passIndex=WindowGate.passes();handler.removeCallbacks(scanTask);
                        handler.postDelayed(scanTask,Math.max(delay,Math.max(1,lastScan+ScanBudget.INTERVAL_MS-now)));}
                }
            }
        } else handler.postDelayed(verifyTask,200);
    }

    private String nodeRule(AccessibilityNodeInfo node, String pkg, Config c,int tier) {
        String text = node.getText() == null ? null : node.getText().toString();
        String desc = node.getContentDescription() == null ? null : node.getContentDescription().toString();
        String label = text == null || text.trim().isEmpty() ? desc : text;
        RuleIndex ix=index(c,pkg);
        if(tier==1)return ix.local(pkg,text,desc,node.getViewIdResourceName(),c.builtin);
        // Added invariant for imported selectors: even ID/class conditions cannot click an arbitrary close/reward control.
        if (Policy.builtInMatches(label)) {
            NodeSelector.Node data = new NodeSelector.Node();
            data.text=text; data.desc=desc; data.id=node.getViewIdResourceName();
            data.name=node.getClassName()==null?null:node.getClassName().toString();
            data.clickable=node.isClickable(); data.visible=node.isVisibleToUser(); data.childCount=node.getChildCount();
            Rect r=new Rect(); node.getBoundsInScreen(r); data.width=r.width(); data.height=r.height();
            for(Rule rule:ix.subscriptionRules) if(rule.gkd!=null
                    && rule.gkd.matches(data,pkg,currentActivity,appVersion,SystemClock.elapsedRealtime()-foregroundSince)) return rule.id;
        }
        return null;
    }

    private boolean safeNode(AccessibilityNodeInfo node,String pkg,Rect bounds,Rect window,boolean videoMode,boolean adClose,boolean countdownSkip) {
        if(adClose)return io.github.adkiller.core.AdClosePolicy.label(
                node.getText()==null?null:node.getText().toString(),
                node.getContentDescription()==null?null:node.getContentDescription().toString())
                && io.github.adkiller.core.AdClosePolicy.bounds(bounds.left,bounds.top,bounds.right,bounds.bottom,
                        window.left,window.top,window.right,window.bottom);
        if(safe(bounds,window))return true;
        if(countdownSkip && Policy.countdownSkipBounds(bounds.left,bounds.top,bounds.right,bounds.bottom,
                window.left,window.top,window.right,window.bottom))return true;
        // Image-based skip controls carry no text; an explicit "跳过/Skip" description in the bounded
        // lower-centre band is a legitimate dismiss target, not a coordinate or icon guess. Text skip
        // controls keep the strict upper-right region above. Bounded area/width/height, no fallback.
        if(!videoMode && !adClose) {
            String nodeText=node.getText()==null?"":node.getText().toString().trim();
            if(nodeText.isEmpty() && node.getContentDescription()!=null
                    && io.github.adkiller.core.Policy.builtInMatches(node.getContentDescription().toString().trim())
                    && io.github.adkiller.core.AdClosePolicy.bounds(bounds.left,bounds.top,bounds.right,bounds.bottom,
                            window.left,window.top,window.right,window.bottom))return true;
        }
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
