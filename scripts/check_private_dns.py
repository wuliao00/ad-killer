#!/usr/bin/env python3
"""Source/privacy boundaries only; pure fault injection and real provider instrumentation are separate."""
from pathlib import Path
from xml.etree import ElementTree as ET
base=Path('app/src/main/java/io/github/adkiller')
core=[base/'core'/name for name in ('PrivateDnsState.java','PrivateDnsTransaction.java','PrivateDnsRecovery.java')]
service=(base/'privileged/PrivateDnsService.java').read_text()
backend=(base/'privileged/AndroidPrivateDnsStore.java').read_text()
client=(base/'privileged/PrivateDnsConnection.java').read_text()
ui=(base/'ui/PrivateDnsActivity.java').read_text()
journal=(base/'data/PrivateDnsJournal.java').read_text()
for source in [p.read_text() for p in core]+[service,backend,client,ui]:
    for forbidden in ('Runtime.getRuntime', 'ProcessBuilder', 'executeShellCommand', 'HttpURLConnection', 'Socket(', 'WebView', 'UiAutomation', 'setComponentEnabledSetting', 'getByName('):
        # Comment-only references do not grant a capability.
        assert forbidden not in '\n'.join(line for line in source.splitlines() if not line.strip().startswith(('*','//','/**'))),forbidden
assert 'Binder.getCallingUid()!=owner' in service and 'Process.myUid()!=2000' in service
assert 'getCurrentUser' in service and 'Binder.clearCallingIdentity()' in service
assert 'private_dns_mode' in backend and 'private_dns_specifier' in backend
assert 'WRITE_SECURE_SETTINGS' not in Path('app/src/main/AndroidManifest.xml').read_text()
assert 'journal.write(record.encode())' in core[2].read_text()
assert core[2].read_text().index('journal.write(record.encode())') < core[2].read_text().index('remote.change(current,target)')
assert 'commit()' in journal and 'private_dns_recovery' in journal
assert 'checkSelfPermission()' in client and 'foreground.getAsBoolean()' in client
assert 'FLAG_SECURE' in ui and 'setFilterTouchesWhenObscured(true)' in ui
assert 'setPositiveButton(R.string.dns_confirm' in ui
assert '.getData(' not in ui and '.getIntent(' not in ui
ns='{http://schemas.android.com/apk/res/android}'
manifest=ET.parse('app/src/main/AndroidManifest.xml').getroot()
activity=next(a for a in manifest.find('application').findall('activity') if a.get(ns+'name','').endswith('PrivateDnsActivity'))
assert activity.get(ns+'exported')=='false'
sets=[]
for locale in ('values','values-en','values-ja'):
    resources=ET.parse(f'app/src/main/res/{locale}/private_dns.xml').getroot()
    sets.append({node.get('name') for node in resources})
assert sets[0]==sets[1]==sets[2]
workflow=Path('.github/workflows/android.yml').read_text()
assert 'python3 scripts/ui_diagnostics.py' in workflow
reporter=Path('scripts/ui_diagnostics.py').read_text()
assert "'cascade.txt', 'private-dns.txt'" in reporter
assert 'ok = dns_ok and cascade_ok' in reporter
assert 'len(logs) == 7' in reporter
print('PASS: optional private DNS narrow UID-gated IPC, durable recovery before write, no shell/network/component disabling; source checks only')
