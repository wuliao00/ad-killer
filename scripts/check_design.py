#!/usr/bin/env python3
"""Source-level design/resource regression checks. Does not replace emulator or human review."""
import re
import xml.etree.ElementTree as ET
from pathlib import Path
A = '{http://schemas.android.com/apk/res/android}'
root = ET.parse('app/src/main/AndroidManifest.xml').getroot()
app = root.find('application')
assert app.get(A + 'icon') == '@mipmap/ic_launcher'
assert app.get(A + 'roundIcon') == '@mipmap/ic_launcher_round'
tile = next(s for s in app.findall('service') if s.get(A + 'name') == '.service.JingqiTileService')
assert tile.get(A + 'icon') == '@drawable/ic_shield'
assert tile.get(A + 'roundIcon') is None
for name in ('ic_launcher', 'ic_launcher_round'):
    assert ET.parse(f'app/src/main/res/mipmap-anydpi/{name}.xml').getroot().tag == 'vector'
    assert ET.parse(f'app/src/main/res/mipmap-anydpi-v26/{name}.xml').getroot().tag == 'adaptive-icon'
    assert ET.parse(f'app/src/main/res/mipmap-anydpi-v33/{name}.xml').getroot().find('monochrome') is not None
for name in ('home', 'apps', 'rules', 'settings'):
    assert ET.parse(f'app/src/main/res/drawable/ic_{name}.xml').getroot().tag == 'vector'
src = Path('app/src/main/java/io/github/adkiller/ui/MainActivity.java').read_text()
assert src.count('setContentView(') == 1, 'Do not rebuild the Activity tree on status changes'
assert 'new String[]{"◈"' not in src

def lum(rgb):
    channels = [int(rgb[i:i+2], 16)/255 for i in (0, 2, 4)]
    v = [c/12.92 if c <= .04045 else ((c+.055)/1.055)**2.4 for c in channels]
    return .2126*v[0] + .7152*v[1] + .0722*v[2]
def contrast(a, b):
    x,y = sorted((lum(a), lum(b)))
    return (y+.05)/(x+.05)
for fg in ('17221E', '52645D', '176D59'):
    for bg in ('FFFFFF', 'F6F7F9'):
        assert contrast(fg,bg) >= 4.5, f'Insufficient normal text contrast {fg}/{bg}'
print('PASS: adaptive/round/monochrome icons, stable Activity tree, text contrast >= 4.5:1')

# One dominant home action; planning is not allowed to bypass the existing execution gates.
home=src.split('    private void home() {',1)[1].split('    private int effectiveCount',1)[0]
assert 'new android.widget.Button(this)' in home and 'start.setMinHeight(dp(60))' in home
assert 'new Switch(this)' not in home and 'R.id.home_next_step' in home
assert 'start.setOnClickListener(view->startFromHome())' in home
start=home.split('    private void startSelectedFromHome(){',1)[1].split('    private AlertDialog bulkAppsDialog',1)[0]
assert start.index('if(config.master)') < start.index('if(effectiveCount(config)==0)') < start.index('if(!hasEnabledRules(config))') < start.index('enableMaster();')
for forbidden in ('enabledApps.add(', 'whitelist.clear(', 'advancedApps.', 'config.builtin=', 'new Rule(', 'EngineHostService.start('):
    assert forbidden not in start,forbidden
assert 'hasEnabledRules' in home and 'rule.enabled' in home
assert 'QuickStartProbe.run(test,main)' in Path('app/src/androidTest/java/io/github/adkiller/LocaleProbe.java').read_text()
assert 'View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR' in src and 'Typeface.DEFAULT' in src
print('PASS: single 60dp primary home action, explicit next-step hierarchy, navigation before fresh original authorization checks; no automatic scope/rule/advanced grant mutation (source checks only)')

# Bulk scope is an explicit revision-checked snapshot, not a runtime all-package bypass.
bulk=home.split('    private AlertDialog bulkAppsDialog',1)[1]
assert 'latest.localRevision!=before.localRevision' in bulk
assert 'BulkAppSelection.apply(visible,getPackageName(),latest)' in bulk
assert 'if(!appsLoaded || !appsComplete)' in bulk
assert 'if(!config.bulkScopeConfirmed){bulkAppsDialog(true);return;}' in home
assert 'setNegativeButton(getString(R.string.common_cancel),null)' in bulk
assert 'if(startAfter)enableMaster()' in bulk
policy=Path('app/src/main/java/io/github/adkiller/core/BulkAppSelection.java').read_text()
assert 'Policy.allowedPackage' in policy and 'config.master=false' in policy
for folder in ('service','privileged'):
    for file in Path('app/src/main/java/io/github/adkiller',folder).glob('*.java'):
        assert 'bulkScopeConfirmed' not in file.read_text() and 'BulkAppSelection' not in file.read_text(),file
print('PASS: explicit bulk confirmation/current whitelist/system filtering/capacity/stale-revision gates, no engine-wide scope bypass (source checks only)')
config=Path('app/src/main/java/io/github/adkiller/data/Config.java').read_text()
assert 'config.bulkScopeConfirmed = false;' in config.split('public static Config fromImport',1)[1]
assert 'BulkStartProbe.run(test,main)' in Path('app/src/androidTest/java/io/github/adkiller/LocaleProbe.java').read_text()
assert 'complete=true;' in src and 'appsComplete=catalogComplete' in src
