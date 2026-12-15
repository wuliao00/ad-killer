#!/usr/bin/env python3
"""Offline menu/package/artifact guards. Not physical Shizuku/OEM or real-ad acceptance."""
import hashlib
import json
import os
from pathlib import Path
import tempfile
import textwrap
from unittest.mock import patch
from xml.etree import ElementTree as ET

root=Path(__file__).resolve().parents[1]
fixture=root/'fixture/src/main'
android='{http://schemas.android.com/apk/res/android}'
manifest=ET.parse(fixture/'AndroidManifest.xml').getroot()
assert not manifest.findall('uses-permission') and not manifest.findall('uses-permission-sdk-23')
application=manifest.find('application');assert application.get(android+'allowBackup')=='false'
activities=application.findall('activity')
launchers=[a.get(android+'name') for a in activities if any(
    c.get(android+'name')=='android.intent.category.LAUNCHER' for c in a.findall('intent-filter/category'))]
assert launchers==['.ManualTestActivity']
assert {a.get(android+'name') for a in activities}=={'.ManualTestActivity','.FixtureActivity','.AlternateFixtureActivity','.DismissFixtureActivity'}
menu=(fixture/'java/io/github/adkiller/fixture/ManualTestActivity.java').read_text()
for forbidden in ('getIntent(', 'getExtras(', 'getData(', 'Shizuku', 'getSharedPreferences(', 'new Store(',
                  'startService(', 'requestPermission(', 'performAction(', 'dispatchGesture(', 'takeScreenshot(',
                  'FileOutputStream', 'HttpURLConnection', 'CookieManager', 'ClipboardManager',
                  'System.out', 'android.util.Log', 'executeShellCommand(', 'Runtime.getRuntime('):
    # The class comment discloses the absence of a Shizuku connection, not a dependency.
    if forbidden=='Shizuku':assert 'import rikka.' not in menu;continue
    assert forbidden not in menu,forbidden
assert 'new Intent(this,FixtureActivity.class)' in menu
assert 'putExtra("advancedChain",true)' in menu and 'putExtra("advancedKeepTarget",true)' in menu
for flag in ('memoHideOnClick','advancedChain','editable','secure'):
    assert 'launch("'+flag+'")' in menu,flag
resources=[]
for folder in ('values','values-en','values-ja'):
    values={node.get('name'):node.text for node in ET.parse(fixture/f'res/{folder}/strings.xml').getroot()}
    resources.append(values)
assert resources[0].keys()==resources[1].keys()==resources[2].keys()
for values in resources:
    assert 'io.github.adkiller.fixture' in values['manual_notice']
    assert 'Shizuku' in values['manual_notice'] and 'fixture-*-count' in values['manual_footer']
    assert len(values['manual_notice'])>60 and len(values['manual_footer'])>130
pack=json.loads((root/'docs/manual-fixture-rules.json').read_text())
assert len(pack['apps'])==1 and pack['apps'][0]['id']=='io.github.adkiller.fixture'
groups=pack['apps'][0]['groups'];assert len(groups)==1
rules=groups[0]['rules'];assert len(rules)==3
for i,target in enumerate(('skip','skip_second','skip_third')):
    assert rules[i]=={'key':i,'matches':f"[vid='{target}']",**({'preKeys':[i-1]} if i else {})}
probe=(root/'app/src/androidTest/java/io/github/adkiller/ManualFixtureProbe.java').read_text()
assert 'ManualFixtureProbe.run(this)' in (root/'app/src/androidTest/java/io/github/adkiller/UiSmokeInstrumentation.java').read_text()
for token in ('getLaunchIntentForPackage','manual_single','manual_persistent','manual_chain','before.equals(prefs.getAll())','DNS journal'):
    assert token in probe,token
workflow=(root/'.github/workflows/android.yml').read_text()
step=workflow.split('      - name: Prepare optional manual-device fixture (identity only, not acceptance)\n',1)[1].split('      - name: Publish current-attempt build diagnostics',1)[0]
assert 'name: manual-device-fixture' in step and 'docs/manual-fixture-rules.json' in step
assert 'apksigner" verify --verbose --print-certs' in step
assert 'python3 scripts/check_manual_fixture.py' in workflow
builder=textwrap.dedent(step.split("          python3 - <<'PY'\n",1)[1].split('\n          PY\n',1)[0])
# Execute the actual workflow identity builder on synthetic bytes, without claiming they are APKs.
with tempfile.TemporaryDirectory() as directory:
    old=Path.cwd()
    try:
        os.chdir(directory)
        app=Path('app/build/outputs/apk/debug/app-debug.apk');app.parent.mkdir(parents=True);app.write_bytes(b'own-app-byte-fixture-not-apk')
        window=Path('fixture/build/outputs/apk/debug/fixture-debug.apk');window.parent.mkdir(parents=True);window.write_bytes(b'own-window-byte-fixture-not-apk')
        rules=Path('docs/manual-fixture-rules.json');rules.parent.mkdir();rules.write_bytes((root/rules).read_bytes())
        Path('build/manual-device-fixture').mkdir(parents=True)
        env={'GITHUB_SHA':'a'*40,'GITHUB_RUN_ID':'123','GITHUB_RUN_ATTEMPT':'2'}
        def run():
            with patch.dict(os.environ,env):exec(compile(builder,'android.yml fixture identity','exec'),{})
            return json.loads(Path('build/manual-device-fixture/build-identity.json').read_text())
        identity=run()
        assert identity['sourceCommit']=='a'*40 and identity['workflowRun']=='123' and identity['attempt']=='2'
        assert identity['status']=='build-identity-only-not-test-acceptance' and identity['appArtifact']=='jingqi-debug-apk'
        for key,path in (('app',app),('fixture',window),('rules',rules)):
            assert identity[key]=={'file':path.name,'bytes':len(path.read_bytes()),'sha256':hashlib.sha256(path.read_bytes()).hexdigest()}
        app.write_bytes(app.read_bytes()+b'changed');changed=run()
        assert identity['app']['sha256']!=changed['app']['sha256'] and identity['fixture']==changed['fixture']
        window.unlink()
        try:run()
        except FileNotFoundError:pass
        else:raise AssertionError('Missing fixture accepted as bundle identity')
    finally:os.chdir(old)
print('PASS: optional manual fixture launcher/resources/scope, actual workflow identity builder and changed/missing input guards; no physical-device or APK-signature acceptance')
