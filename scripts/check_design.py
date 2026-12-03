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
tile = next(s for s in app.findall('service') if s.get(A + 'name') == '.service.PauseTileService')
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
