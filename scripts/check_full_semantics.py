#!/usr/bin/env python3
"""Source checks for the opt-in full GKD semantics gate (non-click actions, centre gestures).

These are structural checks only; behaviour is covered by JVM tests and hosted emulator runs.
"""
import re
from pathlib import Path
import xml.etree.ElementTree as ET

base = Path('app/src/main/java/io/github/adkiller')
ANDROID = '{http://schemas.android.com/apk/res/android}'

# 1. The gesture capability is declared, but only as a declaration.
xml = ET.parse('app/src/main/res/xml/accessibility_service.xml').getroot()
assert xml.get(ANDROID + 'canPerformGestures') == 'true'

# 2. dispatchGesture exists in exactly one file, inside the opt-in hook.
hits = []
for file in base.rglob('*.java'):
    text = file.read_text(encoding='utf-8')
    if 'dispatchGesture(' in text:
        hits.append(file.relative_to(base).as_posix())
assert hits == ['service/AdAccessibilityService.java'], hits
service = (base / 'service/AdAccessibilityService.java').read_text(encoding='utf-8')
hook = service[service.index('public boolean tapCenter('):]
hook = hook[:hook.index('dispatchGesture(')]
assert '!config.fullSemantics' in hook and 'bounds.isEmpty()' in hook, 'centre gesture must check opt-in and bounds'

# 3. NodeEngine never dispatches gestures itself; it asks the environment and checks the opt-in first.
engine = (base / 'service/NodeEngine.java').read_text(encoding='utf-8')
assert 'dispatchGesture' not in engine
assert 'environment.tapCenter(' in engine
assert 'if (!config.fullSemantics && !"click".equals(action)) return false;' in engine
assert '|| !"click".equals(action) && !latest.fullSemantics' in engine, 'final gate must re-check the opt-in'
assert 'default boolean tapCenter(Rect bounds, boolean longPress) { return false; }' in engine

# 4. Import refuses non-click actions unless the explicit opt-in is set; swipe is never accepted.
rules = (base / 'core/RuleImport.java').read_text(encoding='utf-8')
assert 'r.fullSemantics && GkdSpec.ACTIONS.contains(action)' in rules
assert 'fullSemantics=fullSemantics' in rules or 'r.fullSemantics=fullSemantics' in rules
spec = (base / 'core/GkdSpec.java').read_text(encoding='utf-8')
actions = re.search(r'ACTIONS=.*?Arrays\.asList\((.*?)\)\)\);', spec, re.S).group(1)
assert '"swipe"' not in actions and '"click"' in actions

# 5. External files can never switch the opt-in on.
config = (base / 'data/Config.java').read_text(encoding='utf-8')
assert 'config.fullSemantics = false;' in config

# 6. Opt-in UI exists and every locale defines the same strings.
main = (base / 'ui/MainActivity.java').read_text(encoding='utf-8')
assert 'fullSemanticsDialog' in main and 'store.load().fullSemantics' in main
keys = None
for folder, file in [('values','full_semantics.xml'), ('values-en','full_semantics.xml'), ('values-ja','full_semantics.xml'), ('values-b+zh+Hans','strings.xml')]:
    names = set(re.findall(r'name="(full_semantics_[a-z_]+)"', Path('app/src/main/res', folder, file).read_text(encoding='utf-8')))
    assert keys is None or names == keys, folder
    keys = names
print('PASS: opt-in full GKD semantics gate: declared gesture capability, single gated dispatchGesture call site, click-only default, swipe excluded, external imports cannot enable (source checks only)')
