#!/usr/bin/env python3
"""Supplemental architecture guards. JVM and actual-node instrumentation supply behavior evidence."""
from pathlib import Path
base=Path('app/src/main/java/io/github/adkiller')
session=(base/'core/AdvancedSession.java').read_text()
engine=(base/'service/NodeEngine.java').read_text()
config=(base/'data/Config.java').read_text()
ui=(base/'ui/MainActivity.java').read_text()
assert 'MAX_ATTEMPTS=3' in session and 'WINDOW_MS=10000,INTERVAL_MS=1500' in session
for invariant in ('now<lastSeen', 'now-started>=WINDOW_MS', '!this.version.same(version)',
                  'previous.signature.equals(p.signature)', 'attempted.contains(p.key)',
                  'p.members.get(p.key).contains(previous.key)', '!waiting || !confirmed'):
    assert invariant in session,invariant
assert 'public final Set<String> advancedApps = new HashSet<>()' in config
assert 'config.advancedApps.clear()' in config.split('public static Config fromImport')[1]
assert 'snapshot.advancedApps.clear()' in ui
assert 'String[] packages=labels.clone();boolean[] choices=selected.clone()' in ui
assert 'latest.master=false;store.save(latest)' in ui
assert 'if(which!=1)latest.advancedApps.remove(pkg)' in ui
assert 'confirmAdvancedApps(labels,selected)' in ui
assert 'latest.master=false;latest.advancedApps.clear()' in ui.split('private AlertDialog confirmExternalImport')[1]
assert 'config.localRevision,appMetadata,foregroundSince)' in engine
for invariant in ('if(verifyingAdvanced!=null)verifyingAdvanced.stop()', 'finished.completed(confirmed,now)',
                  'if(advanced==null && config.advancedApps.contains(pkg))',
                  'if(dispatch==null && advanced!=null)advanced.stop()',
                  'gate.canAttempt(pkg,lastScan)', 'referenceStillMatches(rule,n,pkg,ordered)'):
    assert invariant in engine,invariant
assert 'MAX_ATTEMPTS' not in (base/'core/SessionGate.java').read_text() # Default gate is not the advanced session.
probe=Path('app/src/androidTest/java/io/github/adkiller/AdvancedProbe.java').read_text()
assert 'scene<12' in probe and 'assertThird' in probe and 'advancedKeepTarget' in Path('fixture/src/main/java/io/github/adkiller/fixture/FixtureActivity.java').read_text()
assert 'exerciseAdvancedConsent(test,main,store)' in Path('app/src/androidTest/java/io/github/adkiller/LocaleProbe.java').read_text()
for folder in ('values','values-en','values-ja'):
    text=Path('app/src/main/res',folder,'advanced.xml').read_text()
    assert '1500ms' in text and 'preKeys' in text
print('PASS: separate advanced authorization/confirmation/revocation, default gate isolation, bounded successor architecture (source checks only)')
