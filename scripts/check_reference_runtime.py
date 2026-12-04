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
assert 'throw Limit()' in bridge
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
assert 'if(!index(config,pkg).orderedSubscriptions)' in engine
assert 'rule.gkd.reference || ordered' in engine
assert 'SnapshotSelectors.findComplete' in engine and 'spec.matches(snapshot.legacy.get(i)' in engine
assert 'fun findComplete(' in bridge
assert 'tree.legacy.add(old)' in tree and 'legacy.clear()' in tree
print('PASS: versioned static L2 order, stable signed sort, mixed legacy predicates retained, strict incomplete-abort path (source checks only)')
