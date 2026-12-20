#!/usr/bin/env python3
"""Source invariants, not a substitute for the real-tree instrumentation probe."""
from pathlib import Path
from xml.etree import ElementTree as ET
base = Path('app/src/main/java/io/github/adkiller')
ns = '{http://schemas.android.com/apk/res/android}'
xml = ET.parse('app/src/main/res/xml/accessibility_service.xml').getroot()
assert set(xml.get(ns+'accessibilityEventTypes').split('|')) == {'typeWindowStateChanged', 'typeWindowsChanged'}
assert xml.get(ns+'notificationTimeout') == '150'
privileged_source = (base / 'privileged/PrivilegedEngineService.java').read_text()
assert 'TYPE_WINDOW_CONTENT_CHANGED' not in privileged_source
service_source = (base / 'service/AdAccessibilityService.java').read_text()
# Ordinary mode listens to content changes ONLY for the explicitly armed Bilibili pause
# scenario. The subscription is conditional on biliPause; a snapshot of the changed event
# supports a read-only source-local prefilter (HIT/UNKNOWN continue, MISS may skip the full
# tree scan) before NodeEngine.contentEvent reruns only the bounded pause matcher.
assert service_source.count('TYPE_WINDOW_CONTENT_CHANGED') == 2
assert 'config.master && !config.privileged && config.biliPause ? AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED' in service_source
assert 'alive && config.master && !config.privileged && config.biliPause' in service_source
assert 'engine.contentEvent(pkg, snapshot)' in service_source
assert 'AccessibilityEvent.obtain(event)' in service_source and 'snapshot.recycle()' in service_source
node_engine = (base / 'service/NodeEngine.java').read_text()
assert 'public void contentEvent(String pkg)' in node_engine
assert '!config.biliPause' in node_engine.split('public void contentEvent(String pkg)',1)[1].split('private void runPass(){',1)[0]
assert 'BiliPauseSourceHint.inspect(snapshot,currentActivity)' in node_engine
assert 'pauseGate.needsAbsenceObservation()' in node_engine
hint_core = (base / 'core/PauseSourceHint.java').read_text()
assert 'public static Verdict classify(' in hint_core and 'PausePolicy.countdownNotice' in hint_core
assert 'performAction' not in hint_core
hint_service = (base / 'service/BiliPauseSourceHint.java').read_text()
assert 'getSource()' in hint_service and 'performAction' not in hint_service
assert 'needsAbsenceObservation' in (base / 'core/PauseGate.java').read_text()
for relative in ['service/AdAccessibilityService.java', 'privileged/PrivilegedEngineService.java']:
    source = (base / relative).read_text()
    assert 'TYPE_WINDOWS_CHANGED' in source and 'FLAG_RETRIEVE_INTERACTIVE_WINDOWS' in source, relative
    assert 'FLAG_INCLUDE_NOT_IMPORTANT_VIEWS' not in source, relative
    assert 'SDK_INT>=28 ? event.getWindowChanges()' in source, relative
    assert 'getWindowId()' in source and 'getWindowChanges()' in source, relative
engine = (base / 'service/NodeEngine.java').read_text()
for forbidden in ['dispatchGesture(', 'takeScreenshot(', 'FileOutputStream', 'HttpURLConnection']:
    assert forbidden not in engine, forbidden
assert 'findAccessibilityNodeInfosByViewId' in engine and 'findAccessibilityNodeInfosByText' in engine
assert 'safeLineage(node,root,pkg)' in engine
assert 'memos.remember(memo,memoGeneration)' in engine and 'confirmed && memo!=null' in engine
assert 'nodeRule(node, pkg, latest,tier)' in engine and 'environment.mayClick(pkg, latest)' in engine
print('PASS: window subscriptions plus biliPause-only text-hint content events, 150ms debounce, bounded node-query cascade, no coordinate/screenshot fallback (source checks only)')

plan=(base/'core/NodeScanPlan.java').read_text()
assert 'NodeScanPlan plan=new NodeScanPlan(scoped,startup,config.builtin,scene,videoScan,gate.canAttempt(pkg,lastScan))' in engine
scan=engine.split('private void scan(String pkg)',1)[1].split('private long timingElapsed',1)[0]
assert scan.index('if(!plan.needsRoot)return') < scan.index('root=environment.root()')
assert 'if(plan.nativeL1 && tryFast(' in scan
assert 'if(plan.needsMainTree)queue.add' in scan
assert 'if(plan.nativeL1)for' in scan and 'if(plan.legacyL2)' in scan
assert 'if(plan.referenceL2 && tryReferences(pkg,config))' in scan
assert scan.index('if(plan.nativeL1)for') < scan.index('if(plan.referenceL2 && tryReferences')
for literal in ('nativeL1=startup && nodeActions && (builtin || !index.nativeRules.isEmpty())',
                'legacyL2=startup && nodeActions && !index.orderedSubscriptions',
                'rule->!rule.gkd.reference', 'rule->rule.gkd.reference || index.orderedSubscriptions',
                'needsMainTree=nativeL1 || legacyL2 || video',
                'needsRoot=needsMainTree || scene || referenceL2'):
    assert literal in plan, literal
for forbidden in ('android.', 'performAction', 'mayClick', 'SystemClock', 'System.nanoTime', 'FileOutputStream', 'SnapshotSelectors'):
    assert forbidden not in plan, forbidden
probe=Path('app/src/androidTest/java/io/github/adkiller/CascadeProbe.java').read_text()
assert 'rootReads.get()==1' in probe
assert 'assertNoMainBuffer(stats,"reference-only hit")' in probe
assert 'if(scenario!=5)assertNoMainBuffer' in probe
print('PASS: scoped work-elision plan retains L1/legacy/video buffers, scene root and independent complete reference path (source checks only)')

assert 'memos.hints(pkg,currentActivity,appMetadata,window.left,window.top,window.width(),window.height())' in engine
assert 'memo.candidate(' in engine and 'new RuleMemo.Scope(appMetadata.name,currentWindow.left,currentWindow.top,' in engine
assert 'AppVersion fresh=readVersion(pkg);Config latest=environment.config();' in engine
assert engine.index('AppVersion fresh=readVersion(pkg);Config latest=environment.config();') > engine.index('cancelVerification();environment.onAttempt(pkg,confirmed);')
cache=(base/'core/RuleMemoCache.java').read_text()
assert 'expectedGeneration!=generation' in cache and 'hints.clear();generation++' in cache
memo=(base/'core/RuleMemo.java').read_text()
assert 'scope==null && baseContext' in memo and 'scope.versionName.equals(version.name)' in memo
assert 'resolvedCandidate(selected.trim(),fromText?Source.TEXT:Source.DESCRIPTION,id)' in memo
assert 'scope==null?1:2' in memo
for forbidden in ('android.', 'FileOutputStream', 'HttpURLConnection','performAction','SystemClock','System.nanoTime'):
    assert forbidden not in memo and forbidden not in cache
memo_probe=Path('app/src/androidTest/java/io/github/adkiller/MemoProbe.java').read_text()
assert 'scenario<13' in memo_probe and 'confirmed.get()==confirmedBefore+' in memo_probe
assert 'MemoProbe.run(this)' in Path('app/src/androidTest/java/io/github/adkiller/UiSmokeInstrumentation.java').read_text()
print('PASS: scoped L1 query hints bind known version code/name, exact label/source, window origin/size; confirmed metadata refresh and reset-safe retention, no action authority (source checks only)')

assert engine.index('new RuleMemo.Scope(') < engine.index('// Revalidate latest configuration immediately before any side effect.',engine.index('new RuleMemo.Scope('))
assert 'hint.resolvedCandidate(' in engine and 'hint.geometry(' in engine

runner=Path('app/src/androidTest/java/io/github/adkiller/UiSmokeInstrumentation.java').read_text()
assert 'CascadeProbe.run(this);MemoProbe.run(this)' not in runner
assert 'if("memo".equals(scenario))' in runner

# Explicit ad dismissal cannot grant lower-screen geometry to custom/reference/video rules.
close=(base/'core/AdClosePolicy.java').read_text()
assert 'boolean adClose=!videoMode && reference==null && tier==1 && config.builtin' in engine
assert '\"builtin.ad_close\".equals(nodeRule(node,pkg,config,tier))' in engine
assert 'adClose && (!latest.builtin || !\"builtin.ad_close\".equals(nodeRule(node,pkg,latest,tier)))' in engine
assert 'if(tier==1 && !videoMode && !adClose)try{' in engine
assert 'safeNode(node,pkg,bounds,currentWindow,videoMode,adClose,countdownSkip)' in engine
assert 'if(adClose)return io.github.adkiller.core.AdClosePolicy.label(' in engine
# Bold rule change: only a tier-1 builtin countdown-number skip label may use the small
# bottom-right band. Bare 跳过/Skip, custom, GKD and reference rules keep upper-right geometry.
assert 'boolean countdownSkip=!videoMode && reference==null && tier==1 && config.builtin' in engine
assert '\"builtin.skip\".equals(nodeRule(node,pkg,config,tier))' in engine
assert 'Policy.countdownSkip(text)' in engine
assert 'if(countdownSkip && Policy.countdownSkipBounds(' in engine
assert 'countdownSkip && (!latest.builtin' in engine
assert 'public static boolean countdownSkipBounds(' in (base/'core/Policy.java').read_text()
assert 'left >= wLeft + width * 0.55 && top >= wTop + height * 0.65' in (base/'core/Policy.java').read_text()
assert 'countdownSkipBounds' not in (base/'core/AdClosePolicy.java').read_text()
# Re-entering an already-admitted window/activity must refresh activeWindow (content-event
# pause scans otherwise compare the root window to a stale windowId after in-app navigation).
assert 'if(!windowGate.admit(windowId,currentActivity)){' in engine
assert 'if(contextual(config)){pendingPackage=pkg;activeWindow=windowId;}' in engine
assert '(!hasText || explicit(text)) && (!hasDescription || explicit(description))' in close
assert 'top>=wt+h*.55 && bottom<=wt+h*.92' in close
store=(base/'data/Store.java').read_text()
assert 'Boolean.TRUE.equals(prefs.getAll().get(\"consent_v4\"))' in store
assert 'putBoolean(\"consent_v4\", true)' in store
assert '\"consent_v4\".equals(key)' in (base/'learning/LearningReference.java').read_text()
assert 'AdDismissProbe.run(this)' in runner
probe=Path('app/src/androidTest/java/io/github/adkiller/AdDismissProbe.java').read_text()
for token in ('scenario<18', 'scene==12', 'scene!=16', 'scene!=8', 'scene==7', 'scene==9 || scene==17', 'confirmed.get()==(hit?1:0)'):
    assert token in probe,token
for folder in ('values','values-en','values-ja','values-b+zh+Hans'):
    nodes={n.get('name'):n.text for file in Path('app/src/main/res',folder).glob('*.xml') for n in ET.parse(file).getroot() if n.tag=='string'}
    assert 'v4' in nodes['consent_body'] and 'educational_notice' in nodes
    for token in ('Shizuku','QUERY_ALL_PACKAGES','Private DNS','OCR'):
        assert token in nodes['privacy_body']
main_java = (base/'ui/MainActivity.java').read_text()
recents = (base/'ui/RecentsVisibility.java').read_text()
assert 'setExcludeFromRecents' in recents and 'getAppTasks()' in recents
assert 'hideFromRecents' not in (base/'data/Config.java').read_text()
assert 'RecentsVisibility.apply(this, RecentsVisibility.enabled(this));' in main_java
assert main_java.count('RecentsVisibility.apply(this, RecentsVisibility.enabled(this));') == 2
assert 'R.id.settings_hide_recents_switch' in main_java and 'R.id.home_battery_action' in main_java
assert 'R.id.home_keepalive_card' in main_java
ka = service_source.split('public static void requestKeepAlive', 1)[1].split('private Store store;', 1)[0]
assert 'service == null || !service.alive' not in ka and 'activity.startActivityForResult' in ka
assert 'ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS' in ka
assert 'consent_v5' not in (base/'data/Store.java').read_text()
for token in ('home_battery_unoptimized', 'home_battery_optimized', 'home_battery_action', 'settings_hide_recents'):
    assert token in main_java, token
selector_source = Path('selector/src/main/kotlin/io/github/adkiller/selector/SnapshotSelectors.kt').read_text()
assert 'class SnapshotIndex' in selector_source and '@JvmStatic fun matchRuleCached' in selector_source
assert '@JvmStatic fun findCached' in selector_source and '@JvmStatic fun findCompleteCached' in selector_source
assert 'Evaluation(index, maxOperations, timeoutNanos)' in selector_source
assert 'snapshot.evaluationIndex()' in node_engine and 'SnapshotIndex.of(data)' in (base/'service/GkdTree.java').read_text()
print('PASS: explicit-ad-close-only geometry, fresh semantic/builtin checks, no hint/import expansion, v4 reconsent and 18 real-tree scenes wired (source checks only)')
