#!/usr/bin/env python3
"""Fault-inject the REAL suite runner/reporter without ADB, device, network or GitHub writes."""
import contextlib
import copy
import importlib.util
import io
import json
import os
from pathlib import Path
import subprocess
import tempfile
from unittest.mock import patch

ROOT = Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location('emulator_suite', ROOT / 'scripts/emulator_suite.py')
suite = importlib.util.module_from_spec(spec)
spec.loader.exec_module(suite)
STAGES = ('learning-capture', 'cascade', 'memo', 'activity-scope', 'prerequisites', 'advanced', 'private-dns', 'locales', *suite.LAYOUTS)
count = 0


def check(value):
    global count
    assert value
    count += 1


class Device:
    def __init__(self, root, api=35, failure=None, mode='marker', control_failure=None, images=77):
        self.root, self.api, self.failure, self.mode = root, api, failure, mode
        self.control_failure, self.images = control_failure, images
        self.stages, self.calls = [], []

    def __call__(self, args, timeout):
        self.calls.append((args, timeout))
        if args == ['shell', 'getprop', 'ro.kernel.qemu']:
            return 0, '1\n', False
        if args[:3] == ['logcat', '-d', '-t']:
            return 0, 'Synthetic fixture runtime diagnostic sentinel\n', False
        if args == ['shell', 'getprop', 'ro.build.version.sdk']:
            return 0, str(self.api) + '\r\n', False
        if 'instrument' in args:
            scenario = args[args.index('scenario') + 1]
            name = 'learning-capture' if scenario == 'capture' else scenario
            self.stages.append(name)
            marker = {'capture': 'PASS: real window screenshot' if self.api >= 34 else 'PASS: legacy ordinary service connects',
                      'cascade': 'PASS: bounded cascade', 'memo': 'PASS: scoped confirmed node hints', 'activity-scope': 'PASS: bounded Activity prefix scope', 'prerequisites': 'PASS: bounded same-group prerequisites', 'advanced': 'PASS: separately authorized advanced chains',
                      'private-dns': 'PASS: private DNS UID guard', 'locales': 'PASS: actual app locales'}.get(scenario, 'PASS: launcher/icon')
            if name == self.failure:
                if self.mode == 'transport':
                    return 9, marker + '\n', False
                if self.mode == 'timeout':
                    return None, marker + '\n', True
                if self.mode == 'missing-marker':
                    return 0, 'No completion\n', False
                return 0, marker + '\nFAIL: original synthetic refusal sentinel\n', False
            return 0, marker + '\n', False
        if args[0] == 'pull':
            target = self.root / 'screenshots'
            target.mkdir(exist_ok=True)
            for i in range(self.images):
                (target / (str(i) + '.png')).write_bytes(b'')
        if args == self.control_failure:
            return 1, 'Synthetic configuration failure\n', False
        return 0, '', False


def report(root, api):
    script = (ROOT / 'scripts/ui_diagnostics.py').read_text().replace("pathlib.Path('/tmp/ui-check.json')", f'pathlib.Path({str(root / "check.json")!r})')
    with patch.dict(os.environ, {'REPORT_DIRECTORY': str(root), 'API_LEVEL': str(api), 'GITHUB_SHA': 'fixture-sha'}):
        exec(compile(script, 'ui_diagnostics.py', 'exec'), {})
    return json.loads((root / 'check.json').read_text())


def run(device):
    with contextlib.redirect_stdout(io.StringIO()):
        return suite.run_suite(device.root, execute=device)


with tempfile.TemporaryDirectory() as directory:
    root = Path(directory)
    for api in (26, 34, 35, 36):
        device = Device(root, api)
        check(run(device) == 0)
        check(device.stages == list(STAGES))
        check(report(root, api)['conclusion'] == 'success')
        # Separate instrumentation invocation: memo never depends on CascadeProbe returning.
        memo = [args for args, _ in device.calls if 'instrument' in args and 'memo' in args]
        check(len(memo) == 1)
    for name in STAGES:
        for mode in ('marker', 'transport', 'timeout', 'missing-marker'):
            device = Device(root, failure=name, mode=mode)
            check(run(device) == 1)
            check(device.stages == list(STAGES))  # Every later stage still executes exactly once.
            manifest = json.loads((root / 'suite-status.json').read_text())
            check(manifest['complete'] is True and manifest['passed'] is False)
            check([s['name'] for s in manifest['stages'] if not s['passed']] == [name])
            payload = report(root, 35)
            check(payload['conclusion'] == 'failure')
            check(name in payload['output']['summary'])
            if mode == 'marker':
                check('original synthetic refusal sentinel' in payload['output']['summary'])
    for command in (['shell','settings','put','system','font_scale','1.6'],
                    ['shell','wm','size','reset'], ['pull','/sdcard/Android/data/io.github.adkiller/files/screenshots',str(root)+'/']):
        device = Device(root, control_failure=command)
        check(run(device) == 1)
        check(device.stages == list(STAGES))
        check(report(root, 35)['conclusion'] == 'failure')
    for images in (0, 76, 78):
        check(run(Device(root, images=images)) == 1)
        check(report(root, 35)['conclusion'] == 'failure')
    # A prior complete suite must not fill in absent current-stage or screenshot evidence.
    check(run(Device(root)) == 0)
    stale = root / 'screenshots' / 'stale.png'
    stale.write_bytes(b'')
    check(run(Device(root, failure='cascade', mode='missing-marker', images=76)) == 1)
    check(not stale.exists())
    check(json.loads((root / 'suite-status.json').read_text())['screenshots'] == 76)
    check(run(Device(root)) == 0)
    saved = json.loads((root / 'suite-status.json').read_text())
    corruptions = [None, [], {}, {'schema': 1}]
    for key, value in (('schema', True), ('schema', 2), ('complete', False), ('passed', False),
                       ('setupFailures', ['cleanup-failed']), ('screenshotPullPassed', False), ('screenshots', 76)):
        bad = copy.deepcopy(saved)
        bad[key] = value
        corruptions.append(bad)
    for key, value in (('exitCode', 1), ('exitCode', False), ('timedOut', True), ('passed', False), ('name', 'unrecognized')):
        bad = copy.deepcopy(saved)
        bad['stages'][0][key] = value
        corruptions.append(bad)
    for stages in (saved['stages'][:-1], saved['stages'] + saved['stages'][:1], [saved['stages'][0]] * 15):
        bad = copy.deepcopy(saved)
        bad['stages'] = stages
        corruptions.append(bad)
    for bad in corruptions:
        (root / 'suite-status.json').write_text(json.dumps(bad))
        check(report(root, 35)['conclusion'] == 'failure')
    (root / 'suite-status.json').unlink()
    check(report(root, 35)['conclusion'] == 'failure')
    (root / 'suite-status.json').write_text('{broken-json')
    check(report(root, 35)['conclusion'] == 'failure')
    # Process watchdogs/transport are distinct from a production recognition TIME result.
    with patch.object(subprocess, 'run', side_effect=subprocess.TimeoutExpired(['adb'], 1, output=b'partial')):
        check(suite.adb(['shell','true'], timeout=1) == (None, 'partial', True))
    with patch.object(subprocess, 'run', side_effect=OSError()):
        check(suite.adb(['shell','true'])[0] is None)
    invalid = Device(root, api=0)
    check(run(invalid) == 1 and invalid.stages == [])
    check(report(root, 35)['conclusion'] == 'failure')

    # Runtime diagnostics must neither erase a refusal nor authorize a physical-device log read.
    device=Device(root,api=36,failure='cascade')
    check(run(device)==1)
    check('Synthetic fixture runtime diagnostic sentinel' in report(root,36)['output']['summary'])
    check((root/'cascade-runtime.log').exists())
    class Physical(Device):
        def __call__(self,args,timeout):
            if args==['shell','getprop','ro.kernel.qemu']:
                self.calls.append((args,timeout));return 0,'0\n',False
            return super().__call__(args,timeout)
    device=Physical(root,api=36,failure='cascade')
    check(run(device)==1)
    check(not (root/'cascade-runtime.log').exists())
    check(not any(args[:3]==['logcat','-d','-t'] for args,_ in device.calls))
    check('Synthetic fixture runtime diagnostic sentinel' not in report(root,36)['output']['summary'])

    # Exercise the actual optional-preview builder without a Pillow/network requirement.
    # Five full candidates exceed the check byte cap; keep home rather than discard all.
    import types
    preview_names=['default-page-0.png','default-learningDialog.png','default-videoDialog.png','dark-page-3.png','compact-large-page-2.png']
    for name in preview_names:(root/name).write_bytes(b'own-synthetic-preview-input')
    class Preview:
        def convert(self,mode):return self
        def thumbnail(self,size):pass
        def save(self,stream,*args,**kwargs):stream.write(b'x'*14000)
    fake=types.ModuleType('PIL');fake.Image=types.SimpleNamespace(open=lambda path:Preview())
    with patch.dict('sys.modules',{'PIL':fake}):
        data=report(root,36);previews=json.loads(data['output']['text'])
        check('default-page-0.png' in previews)
        check(0<len(data['output']['text'].encode('utf-8'))<58000)
        check(len(previews)<len(preview_names))
        def corrupt(path):
            if path.name=='default-learningDialog.png':raise OSError('own-corrupt-preview')
            return Preview()
        fake.Image.open=corrupt
        data=report(root,36);previews=json.loads(data['output']['text'])
        check('default-page-0.png' in previews and 'default-learningDialog.png' not in previews)
        check(data['conclusion']=='failure')  # Optional images cannot turn the failed suite green.

shell = (ROOT / 'scripts/emulator_smoke.sh').read_text()
check(shell.index('rm -f .test-screenshots/suite-status.json') < shell.index('adb install -r'))
check('python3 scripts/emulator_suite.py' in shell and 'set -euo pipefail' in shell)
check('timeout-minutes: 20' in (ROOT / '.github/workflows/android.yml').read_text())

# Android16 must execute the same strict complete suite, not an optional allow-failure lane.
workflow=(ROOT / '.github/workflows/android.yml').read_text()
ui=workflow.split('  ui-smoke:',1)[1].split('  test-candidate:',1)[0]
check('api: [26, 34, 35, 36]' in ui)
check('continue-on-error:' not in ui.split('    steps:',1)[0] and 'fail-fast: false' in ui)
emulator=ui.split('      - uses: reactivecircus/android-emulator-runner@v2',1)[1].split('      - uses:',1)[0]
check('continue-on-error:' not in emulator)
check('api-level: ${{ matrix.api }}' in ui and 'script: ./scripts/emulator_smoke.sh' in ui)

print(f'PASS: {count} offline independent-stage/transport/watchdog/cleanup/stale-evidence/strict-reporter assertions; no device or GitHub writes')
