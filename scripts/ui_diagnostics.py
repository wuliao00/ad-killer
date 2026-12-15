#!/usr/bin/env python3
"""Build a check payload from the actual UI logs; no GitHub writes or test execution."""
import json, os, pathlib, io, base64
logs = [p for p in pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')).glob('*.txt') if p.name not in ('learning-capture.txt', 'cascade.txt', 'private-dns.txt', 'locales.txt', 'memo.txt', 'activity-scope.txt', 'prerequisites.txt', 'advanced.txt')]
setup = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'emulator-setup.log')
setup_text = setup.read_text(errors='replace')[-10000:] if setup.exists() else 'Emulator script did not start'
capture = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'learning-capture.txt')
text = setup_text + '\n' + (capture.read_text(errors='replace') if capture.exists() else 'Screenshot handshake did not run') + '\n' + '\n'.join(p.name + '\n' + p.read_text(errors='replace') for p in logs)
capture_marker = 'PASS: real window screenshot' if int(os.environ['API_LEVEL']) >= 34 else 'PASS: legacy ordinary service connects'
cascade = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'cascade.txt')
cascade_ok = cascade.exists() and 'PASS: bounded cascade' in cascade.read_text() and 'FAIL:' not in cascade.read_text()
text += '\n' + (cascade.read_text(errors='replace') if cascade.exists() else 'Cascade probe did not run')
memo = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'memo.txt')
memo_ok = memo.exists() and 'PASS: scoped confirmed node hints' in memo.read_text() and 'FAIL:' not in memo.read_text()
text += '\n' + (memo.read_text(errors='replace') if memo.exists() else 'Scoped memo probe did not run')

activity = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'activity-scope.txt')
activity_ok = activity.exists() and 'PASS: bounded Activity prefix scope' in activity.read_text() and 'FAIL:' not in activity.read_text()
text += '\n' + (activity.read_text(errors='replace') if activity.exists() else 'Activity prefix scope probe did not run')

prerequisites = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'prerequisites.txt')
prerequisites_ok = prerequisites.exists() and 'PASS: bounded same-group prerequisites' in prerequisites.read_text() and 'FAIL:' not in prerequisites.read_text()
text += '\n' + (prerequisites.read_text(errors='replace') if prerequisites.exists() else 'Prerequisites probe did not run')

advanced = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'advanced.txt')
advanced_ok = advanced.exists() and 'PASS: separately authorized advanced chains' in advanced.read_text() and 'FAIL:' not in advanced.read_text()
text += '\n' + (advanced.read_text(errors='replace') if advanced.exists() else 'Advanced chain probe did not run')

dns = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'private-dns.txt')
dns_ok = dns.exists() and 'PASS: private DNS UID guard' in dns.read_text() and 'FAIL:' not in dns.read_text()
text += '\n' + (dns.read_text(errors='replace') if dns.exists() else 'Private DNS probe did not run')
locales = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'locales.txt')
locales_ok = locales.exists() and 'PASS: actual app locales' in locales.read_text() and 'FAIL:' not in locales.read_text()
text += '\n' + (locales.read_text(errors='replace') if locales.exists() else 'App locale probe did not run')
locale_crash = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'locales-crash.log')
if not locales_ok and locale_crash.exists(): text += '\n' + locale_crash.read_text(errors='replace')[-12000:]
manifest_path = pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'suite-status.json'
manifest_ok = False
try:
    manifest = json.loads(manifest_path.read_text())
    expected = {'learning-capture', 'cascade', 'memo', 'activity-scope', 'prerequisites', 'advanced', 'private-dns', 'locales',
                'default', 'dark', 'dark-dynamic', 'large-font', 'compact-large', 'reduced-motion', 'tablet'}
    stages = manifest['stages']
    manifest_ok = (type(manifest['schema']) is int and manifest['schema'] == 1 and manifest['complete'] is True
                   and manifest['passed'] is True and manifest['setupFailures'] == []
                   and manifest['screenshotPullPassed'] is True and type(manifest['screenshots']) is int and manifest['screenshots'] == 77
                   and len(stages) == 15 and {s['name'] for s in stages} == expected
                   and all(s['passed'] is True and type(s['exitCode']) is int and s['exitCode'] == 0 and s['timedOut'] is False for s in stages))
    text += '\nSuite execution status:\n' + json.dumps(manifest, sort_keys=True)
except (OSError, ValueError, KeyError, TypeError):
    text += '\nFAIL: Suite execution manifest missing or invalid; incomplete execution is not success'
ok = dns_ok and cascade_ok and activity_ok and prerequisites_ok and advanced_ok and memo_ok and locales_ok and manifest_ok and capture.exists() and capture_marker in capture.read_text() and 'FAIL:' not in capture.read_text() and len(logs) == 7 and all('PASS: launcher/icon' in p.read_text() and 'FAIL:' not in p.read_text() for p in logs)
# Continuing after failures must not push the original refusal out of the bounded check summary.
failure_details = []
for name, marker in [('learning-capture', capture_marker), ('cascade', 'PASS: bounded cascade'),
                     ('memo', 'PASS: scoped confirmed node hints'), ('activity-scope', 'PASS: bounded Activity prefix scope'), ('prerequisites', 'PASS: bounded same-group prerequisites'), ('advanced', 'PASS: separately authorized advanced chains'), ('private-dns', 'PASS: private DNS UID guard'),
                     ('locales', 'PASS: actual app locales'), *[(n, 'PASS: launcher/icon') for n in
                     ('default','dark','dark-dynamic','large-font','compact-large','reduced-motion','tablet')]]:
    path = pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / (name + '.txt')
    data = path.read_text(errors='replace') if path.exists() else 'Stage did not run'
    if marker not in data or 'FAIL:' in data:
        detail = name + ':\n' + data[-1600:]
        runtime = path.with_name(name + '-runtime.log')
        if runtime.exists():
            detail += '\nEmulator runtime diagnostics (cumulative, not assertion-cause proof):\n' + runtime.read_text(errors='replace')[-2400:]
        failure_details.append(detail)
summary = ('Failed or missing stages (retained even when later stages pass):\n' + '\n'.join(failure_details) + '\n' + text[-23000:]) if failure_details else text[-45000:]
payload = {'name':os.environ.get('CHECK_PREFIX','Emulator UI diagnostics API ')+os.environ['API_LEVEL'], 'head_sha':os.environ['GITHUB_SHA'], 'status':'completed', 'conclusion':'success' if ok else 'failure', 'output':{'title':'Android API '+os.environ['API_LEVEL']+' UI smoke results', 'summary':summary or 'Emulator did not reach instrumentation; inspect setup step.'}}
previews = {}
try:
    from PIL import Image
    for name in ['default-page-0.png', 'default-learningDialog.png', 'default-videoDialog.png', 'dark-page-3.png', 'compact-large-page-2.png']:
        files = list(pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')).rglob(name))
        if not files: continue
        try:
            image = Image.open(files[0]).convert('RGB')
            image.thumbnail((240, 640))
            data = io.BytesIO(); image.save(data, 'JPEG', quality=42, optimize=True)
        except OSError:
            continue  # One bad optional preview must not erase other genuine screenshots.
        candidate = dict(previews, **{name:base64.b64encode(data.getvalue()).decode()})
        if len(json.dumps(candidate).encode('utf-8')) < 58000:
            previews = candidate  # Keep the highest-priority home preview within the byte cap.
    if previews: payload['output']['text'] = json.dumps(previews)
except ImportError: pass
pathlib.Path('/tmp/ui-check.json').write_text(json.dumps(payload))
