#!/usr/bin/env python3
"""Source guardrails only. JVM and real-tree instrumentation remain required."""
from pathlib import Path
base = Path('app/src/main/java/io/github/adkiller')
bridge = Path('selector/src/main/kotlin/io/github/adkiller/selector/SnapshotSelectors.kt').read_text()
tree = (base / 'service/GkdTree.java').read_text()
engine = (base / 'service/NodeEngine.java').read_text()
for source in (tree, bridge):
    for forbidden in ('HttpURLConnection', 'Socket(', 'FileOutputStream', 'dispatchGesture', 'takeScreenshot', 'Class.forName', 'ScriptEngine'):
        assert forbidden not in source, forbidden
assert 'getTypeErrors(createDefaultSelectorTypeModel())' in bridge
assert 'size > 64' in bridge and 'catch (exhausted: Limit) { intArrayOf() }' in bridge
assert 'node.refresh()' in tree and 'node.isEditable()' in tree and 'node.isPassword()' in tree
assert '!seen.add(node)' in tree
assert 'Missing child' in tree and 'p.depth>32' in tree and 'tree.nodes.size()>300' in tree
assert 'referenceStillMatches(rule,n,pkg,ordered)' in engine
assert engine.index('if(reference!=null && !reference.matches(node,environment.config()))') < engine.index('// Revalidate latest configuration immediately before any side effect.')
assert 'latest.localRevision!=config.localRevision' in engine
assert '!Policy.builtInMatches(text)' in engine
assert 'selector=reference?null:new NodeSelector(expression)' in (base / 'core/GkdSpec.java').read_text()
assert 'return !reference && contextMatches' in (base / 'core/GkdSpec.java').read_text()
assert 'SnapshotSelectors.matchRule' in engine and 'spec.excludeMatches,spec.excludeAllMatches' in engine
assert 'fun matchRule(' in bridge and 'evaluation.checkComplete()' in bridge
assert 'throw Limit(LimitReason.OPERATIONS, operations, -1)' in bridge
assert 'throw Limit(LimitReason.TIME, operations, elapsed)' in bridge
assert 'input, maxOperations, timeoutNanos, System::nanoTime)' in bridge
assert 'reference.ready(now)' in engine and engine.index('!reference.ready(now)') > engine.index('// Revalidate latest configuration immediately before any side effect.')
assert engine.index('reference.attempted(now)') < engine.index('boolean success = node.performAction')
assert 'timingStates.clear()' in engine
timing = (base / 'core/GkdTiming.java').read_text()
spec = (base / 'core/GkdSpec.java').read_text()
assert '"gkd-reference-v4".equals(engine)' in spec
assert 'data.length()!=3 || data.getJSONObject(0).length()!=0' in timing
assert 'rule.has(key)?rule:group' in timing and 'origin<clockOrigin' in timing
assert 'timing.reset==io.github.adkiller.core.GkdTiming.Reset.ACTIVITY?activitySince:foregroundSince' in engine
assert '!activity.equals(currentActivity)' in engine
assert 'timingEligible(rule,eligibleAt)' in engine
for call in ('observed', 'now'):
    assert 'timingElapsed(rule.gkd.timing,'+call+')' in engine
sharing = (base / 'core/GkdSharing.java').read_text()
assert '"gkd-reference-v5".equals(engine)' in spec
assert 'new io.github.adkiller.core.GkdSharing.Runtime(config.rules)' in engine
assert 'if(rule.gkd.timing!=null && timing==null)continue' in engine
assert 'sharedTiming.missing()' in engine and 'sharedTiming=null' in engine
assert 'found.equals(first.members.keySet())' in sharing
assert 'for(GkdTiming.Count count:counts.values())count.clear()' in sharing
assert 'for(GkdTiming.Cooldown cd:cooldowns.values())cd.clear()' in sharing
assert 'IdentityHashMap' in sharing and 'rule.packageName+":"+rule.gkd.sharing.scope' in sharing
for source in (sharing, timing):
    for forbidden in ('HttpURLConnection', 'Socket(', 'FileOutputStream', 'dispatchGesture', 'takeScreenshot', 'Class.forName', 'ScriptEngine'):
        assert forbidden not in source, forbidden
print('PASS: typed immutable bounded reference matching, complete sensitive-free trees and pre-action revalidation (source checks only)')

order=(base/'core/GkdOrder.java').read_text()
index=(base/'core/RuleIndex.java').read_text()
assert '"gkd-reference-v6".equals' in spec and 'Arrays.asList("gkd-reference-v1"' in spec
assert 'new JSONObject(wire.toString())' in spec
assert 'Integer.MIN_VALUE' in order and 'Integer.MAX_VALUE' in order
assert 'rule.has("order")?integer' in order
assert 'remote.sort(Comparator.comparingInt' in index
assert 'if(plan.legacyL2)' in engine
assert '!index.orderedSubscriptions' in (base/'core/NodeScanPlan.java').read_text()
assert 'rule.gkd.reference || ordered' in engine
assert 'SnapshotSelectors.findComplete' in engine and 'spec.matches(snapshot.legacy.get(i)' in engine
assert 'fun findComplete(' in bridge
assert 'tree.legacy.add(old)' in tree and 'legacy.clear()' in tree
print('PASS: versioned static L2 order, stable signed sort, mixed legacy predicates retained, strict incomplete-abort path (source checks only)')

scope=(base/'core/GkdQueryScope.java').read_text()
importer=(base/'core/RuleImport.java').read_text()
assert '"gkd-reference-v7".equals' in spec and 'if(!knownBase(payload,true))' in spec
assert 'if(!knownBase(data,false))' in spec
assert 'instanceof Boolean' in scope and 'rule.has("matchRoot")?rule.getBoolean' in scope
assert 'queryScoped(ordered(compiled,group,rule),group,rule)' in importer
assert 'compiled=new GkdSpec(spec)' in importer
assert 'compiled=activityScoped(versionCoded(versionNamed(queryScoped(ordered(compiled,group,rule)' in importer
assert 'group.has("matchRoot") || rule.has("matchRoot")' in importer
assert "existing full window-root snapshot" in engine
assert '"matchRoot"' not in bridge  # No incorrect root-only filtering added to selector evaluation.
print('PASS: lossless strict v7 query-start metadata, canonical v7/v6/base order, root snapshot including descendants unchanged (source checks only)')

# v8 copies current state-cell identities in source declaration order, never transitive union.
assert 'boolean sourceOrderedSharing="gkd-reference-v8".equals(engine)' in spec
assert 'new GkdSharing(data.getJSONObject("sharing"),sourceOrderedSharing)' in spec
assert '"gkd-reference-v5","gkd-reference-v8").contains(base)' in spec
assert 'bindingOrder=Collections.unmodifiableList(new ArrayList<>(raw.keySet()))' in sharing
assert 'if(sourceOrdered)canonical.append("source-order:").append(bindingOrder)' in sharing
assert 'for(int key:order)cells.put(key,cells.get(links.get(key)))' in sharing
assert 'counts.get(member.countCell),cooldowns.get(member.cdCell)' in sharing
assert 's.sourceOrdered && !rule.enabled' in sharing
assert 'new GkdSharing(graph,true)' in importer and 'sharing.sourceOrdered?"gkd-reference-v8":"gkd-reference-v5"' in importer
assert 'list.length()>32' in sharing and 'reset!=t.reset' in sharing
assert '!"source-order-v1".equals(data.get("binding"))' in sharing
assert 'graph.put("binding","source-order-v1")' in importer
assert 'if(n<0 || n>Integer.MAX_VALUE' in sharing  # v5 key validation is not silently widened.
main=(base/'ui/MainActivity.java').read_text()
assert 'getString(R.string.rules_sharing_source_hint)' in main and 'getString(R.string.rules_sharing_source_mode)' in main
probe=Path('app/src/androidTest/java/io/github/adkiller/CascadeProbe.java').read_text()
assert 'sourceSharedRules()' in probe and 'scenario==0 && i==1' in probe and 'scenario==3' in probe
assert 'Source-order sharing changed bounded scan counts' in probe
assert 'exerciseSourceSharingDetails(test,main)' in Path('app/src/androidTest/java/io/github/adkiller/LocaleProbe.java').read_text()
print('PASS: versioned source-order same-group count/CD copies, signed keys, old v5 retained, all-enabled complete graph required, no scheduler/action expansion (source checks only)')

# Fixture diagnostics must not relax the existing strict ordered-first-pass invariant.
assert 'if(stats.json().getInt("samples")!=1)' in probe
assert 'fixturePassLedger=' in probe and 'orderedTrace.size()==8' in probe
assert 'authorizationChecks=' in probe and 'outcomeCallbacks=' in probe

version=(base/'core/GkdVersionName.java').read_text()
version_stamp=(base/'core/AppVersion.java').read_text()
for token in ('"versionName","versionNames","excludeVersionNames"','modern && legacy','"include","exclude"','values.length()>100','((String)item).length()>256','if(!present)', 'exclude.contains(name)', 'include.contains(name)'):
    assert token in version,token
for forbidden in ('java.util.regex', 'android.', 'FileOutputStream', 'SystemClock', 'performAction', 'HttpURLConnection'):
    assert forbidden not in version,forbidden
assert 'name.length()>256?null:name' in version_stamp and 'code<0 || name==null' in version_stamp
spec=(base/'core/GkdSpec.java').read_text()
assert '"gkd-reference-v9".equals(payload.opt("engine"))' in spec
assert 'versionName!=null && !versionName.matches(installedName)' in spec
assert 'return contextMatches(pkg,activity,version,null,elapsed)' in spec
assert 'versionNamed(queryScoped(ordered(' in importer
assert '共享组版本名称条件必须一致' in importer and '!Objects.equals(versionSignature,versionSignature(rule))' in sharing
engine=(base/'service/NodeEngine.java').read_text()
assert 'appMetadata=readVersion(pkg);appVersion=appMetadata.code' in engine
assert 'appMetadata.same(fresh)' in engine and 'fresh.code,fresh.name' in engine
assert 'version==null?AppVersion.UNKNOWN:version' in engine
for name in ('service/AdAccessibilityService.java','privileged/PrivilegedEngineService.java'):
    service=(base/name).read_text()
    assert 'AppVersion installedVersion(String pkg)' in service and 'AppVersion(code,info.versionName)' in service
    assert service.count('getPackageInfo(pkg, 0)')==1,name
for token in ('versionCase<7','Installed fixture version name unavailable','Duplicate event re-read versions or rearmed action', 'scenario==5 || hit'):
    assert token in probe,token
assert 'rules_version_name_hint' in main
print('PASS: explicit bounded exact-name v9, whole-matcher override, unknown/update refusal before final gates, uniform shared graph conditions, no regex or scheduler expansion (source checks only)')

# Refusal diagnostics do not retain or log raw selectors, trees, exceptions or package identity.
assert engine.index('environment.referenceRefused(refused)') > engine.index('environment.performance(Math.max')
assert 'referencePhase=ReferencePhase.NONE;referenceFailure=null;' in engine
assert 'referenceFailure=new ReferenceFailure(referencePhase,stale)' in engine
assert 'refused '+ '"+failure' in Path('app/src/androidTest/java/io/github/adkiller/CascadeProbe.java').read_text()
print('PASS: original operation-first selector checkpoint and post-clock anonymous phase-only refusal callback (source checks only)')

code=(base/'core/GkdVersionCode.java').read_text()
for token in ('input.length()!=2','"versionCode"','"minimum","maximum","include","exclude"','GkdOrder.integer(value)',
              'code<0','values.length()>100','code<=Integer.MAX_VALUE','exclude.contains((int)code)','include.contains((int)code)',
              'code>=minimum','code<=maximum','if(!present)'):
    assert token in code,token
for forbidden in ('android.', 'SystemClock', 'performAction', 'FileOutputStream', 'HttpURLConnection', 'java.util.regex'):
    assert forbidden not in code,forbidden
assert '"gkd-reference-v10".equals(payload.opt("engine"))' in spec
assert 'versionCode!=null && !versionCode.matches(version)' in spec
assert 'layer.has("versionCodes") || layer.has("excludeVersionCodes")' in spec
assert 'versionCoded(versionNamed(queryScoped(ordered(' in importer
assert '共享组版本代码条件必须一致' in importer and '!Objects.equals(codeSignature(group.get(0)),codeSignature(rule))' in sharing
assert 'if(valid && (rule.gkd.versionName!=null || rule.gkd.versionCode!=null || advanced!=null && rule.gkd.prerequisites!=null))' in engine
for token in ('codeCase<9','Modern code was not re-read before action authorization',
              'Modern code duplicate event re-read metadata or rearmed action','Modern code changed first-hit/three-pass cap'):
    assert token in probe,token
print('PASS: explicit v10 modern integer-code bounds, no legacy mixing/migration, complete shared applicability and pre-action metadata refresh (source checks only)')

capture_failure=(base/'core/ReferenceCaptureFailure.java').read_text()
for token in ('final class ReferenceCaptureFailure extends IllegalArgumentException','enum Reason { TIME, INPUT }',
              'public final Reason reason','public final long elapsedNs','observedElapsedMs>Long.MAX_VALUE/1000000L',
              'new ReferenceCaptureFailure(Reason.INPUT,-1)'):
    assert token in capture_failure,token
for forbidden in ('SystemClock','System.nanoTime','AccessibilityNodeInfo','FileOutputStream','HttpURLConnection','Handler','Clock '):
    assert forbidden not in capture_failure,forbidden
assert tree.count('SystemClock.elapsedRealtime()')==3,'Capture clock sampling must not expand'
assert tree.count('if(elapsed>120)throw ReferenceCaptureFailure.time(elapsed)')==2
assert tree.index('tree.nodes.size()>300 || p.depth>32') < tree.index('long elapsed=SystemClock.elapsedRealtime()-started') < tree.index('!node.refresh()')
assert 'if(node.isEditable() || node.isPassword() || node.getInputType()!=0)throw ReferenceCaptureFailure.input()' in tree
assert 'TREE_TIME, TREE_INPUT' in engine and 'operations=-1;elapsedNs=capture.elapsedNs' in engine
assert probe.count('beginTrace(orderedTrace,authorizationChecks,traceEpoch)')==4
assert probe.count('fixturePassLedger=')==7 and 'metadataReads=' in probe
assert 'refusal.reason==NodeEngine.ReferenceReason.TREE_INPUT' in probe
print('PASS: typed original capture TIME/INPUT checkpoints, unchanged clock-read/short-circuit budgets, v9/v10/v11 fixture ledgers without assertion relaxation (source checks only)')

observer=Path('selector/src/main/kotlin/li/gkd/selector/SelectorObserver.kt').read_text()
assert 'public val checkpointOnly: Boolean get() = false' in observer
assert 'public inline fun <T : Any> SelectorObserver<T>.recordOrCheckpoint' in observer
assert 'if (checkpointOnly) checkpoint() else record(event())' in observer
assert 'override val checkpointOnly = true' in bridge and 'override fun checkpoint() { tick() }' in bridge
record_sites=0
for name in ('NodeAdapter.kt','engine/CompiledUnitSelector.kt','engine/SelectorProgram.kt','property/PropertySelector.kt'):
    source=Path('selector/src/main/kotlin/li/gkd/selector',name).read_text()
    assert 'observer.record(' not in source
    record_sites+=source.count('observer.recordOrCheckpoint {')
assert record_sites==10,'Do not drop original observer budget checkpoints'
print('PASS: checkpoint-only observer avoids discarded event/text construction at all ten original guarded charge sites; detailed behavior remains default (source checks only)')

assert 'com.google.re2j.Pattern' in version and 'java.util.regex' not in version
assert 'patternSchema?GkdSpec.keys(matcher,"include","exclude","pattern")' in version
assert 'expression.length()>256' in version and "expression.indexOf('{')>=0 || expression.indexOf('}')>=0" in version
assert 'pattern.matcher(name).matches()' in version and 'pattern.matcher(name).find()' not in version
assert 'compiled=compile(expression)' in version and 'patternPresent' in version
assert 'pattern?"gkd-reference-v11":"gkd-reference-v9"' in importer
assert 'boolean patternName="gkd-reference-v11"' in spec
assert 'new GkdVersionName(payload.getJSONArray("versionName"),patternName)' in spec
assert 'versionCase<8' in probe and 'Version-pattern changed first-hit/three-pass cap' in probe
assert 'RE2J_JAR' in Path('scripts/check_core.sh').read_text()
print('PASS: explicit bounded v11 full-name RE2/J patterns, legacy exact schema retained, invalid shadowed conditions refuse, original version/action gates reused (source checks only)')

assert probe.count('PackageInfo installed=')==1 and probe.count('AppVersion fixtureVersion=')==1

activity=(base/'core/GkdActivityScope.java').read_text()
for token in ('input.length()!=2','values.length()>100','((String)item).length()>250',
              'include=inc;exclude=exc','activity.startsWith(fix(pkg,prefix))','if(!known(pkg,activity))return false',
              'state && known(pkg,activity)?activity:null','window==this.window && Objects.equals(pkg,this.pkg)',
              'new JSONArray(data.toString())'):
    assert token in activity,token
assert '"gkd-reference-v12".equals(payload.opt("engine"))' in spec
assert 'activityScope!=null && !activityScope.matches(pkg,activity)' in spec
assert 'activityScope!=null && (layer.has("activityIds")' in spec
assert 'activityScoped(versionCoded(versionNamed(queryScoped(ordered(' in importer
assert '共享组 Activity 条件必须一致' in importer
assert '!Objects.equals(activitySignature(group.get(0)),activitySignature(rule))' in sharing
assert engine.index('activityObservation.observe(')<engine.index('windowGate.foreground(pkg,config.localRevision)')
assert 'activityObservation.clear()' in engine
assert 'spec.activityScope==null?currentActivity:activityObservation.get(foreground,activeWindow)' in engine
assert engine.count('contextMatches(pkg,activityFor(rule.gkd)')==4
activity_probe=Path('app/src/androidTest/java/io/github/adkiller/ActivityScopeProbe.java').read_text()
assert 'scene<10' in activity_probe and 'current==4' in activity_probe and 'current==6?WindowGate.WINDOWS' in activity_probe
assert 'CascadeProbe.assertClicks(automation,hit?1:0)' in activity_probe
for forbidden in ('HttpURLConnection','Socket(', 'FileOutputStream','dispatchGesture','takeScreenshot','Class.forName','ScriptEngine'):
    assert forbidden not in activity,forbidden
print('PASS: explicit v12 prefix scope, independent include/exclude override, bounded raw layers, old exact rules unchanged, unknown-state/window revocation before dedup and all four reference context gates (source checks only)')

prerequisites=(base/'core/GkdPrerequisites.java').read_text()
for token in ('values.length()>32','GkdOrder.integer','parsed.keySet().containsAll(entry.getValue())',
              'new IdentityHashMap<>()','!rule.enabled','first.signature.equals(p.signature)',
              'found.equals(first.members.keySet())','previous.group==current.group','bindings.get(last)',
              'public void accepted(Rule rule)','public void clear(){last=null;}'):
    assert token in prerequisites,token
assert '"gkd-reference-v13".equals(payload.opt("engine"))' in spec
assert 'hasSharing(group,rules) || hasPrerequisites(rules)' in importer
assert 'GkdPrerequisites.keys(preKeys)' in importer
assert engine.count('!prerequisiteEligible(rule)')==3
assert 'return prerequisiteEligible(rule) && (timing==null || timing.ready' in engine
assert 'prerequisites=new io.github.adkiller.core.GkdPrerequisites.Runtime(config.rules)' in engine
assert 'if(success)acceptedReference(reference)' in engine
assert engine.index('boolean success = node.performAction') < engine.index('if(success)acceptedReference(reference)')
assert 'if(accepted)acceptedReference(null)' in engine
assert 'activityObservation.get(pkg,windowId)==null)prerequisites.clear()' in engine
assert 'gate.recordAttempt(now); // Even a failed action consumes the session budget.' in engine
pre_probe=Path('app/src/androidTest/java/io/github/adkiller/PrerequisitesProbe.java').read_text()
assert 'scene<8' in pre_probe and 'Prerequisite rearmed one-attempt gate' in pre_probe
for forbidden in ('android.', 'SystemClock','performAction','FileOutputStream','HttpURLConnection','Socket('):
    assert forbidden not in prerequisites,forbidden
print('PASS: explicit v13 complete enabled bounded same-group last-trigger OR graph; no historical-hit union, dangling fallback or multi-click budget bypass; acceptance after dispatch only (source checks only)')
