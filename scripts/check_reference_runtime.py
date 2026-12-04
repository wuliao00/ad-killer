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
assert 'referenceStillMatches(rule,n,pkg)' in engine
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
for call in ('eligibleAt', 'observed', 'now'):
    assert 'timingElapsed(rule.gkd.timing,'+call+')' in engine
print('PASS: typed immutable bounded reference matching, complete sensitive-free trees and pre-action revalidation (source checks only)')
