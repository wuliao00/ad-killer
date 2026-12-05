#!/usr/bin/env python3
"""Build a check payload from the actual UI logs; no GitHub writes or test execution."""
import json, os, pathlib, io, base64
logs = [p for p in pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')).glob('*.txt') if p.name not in ('learning-capture.txt', 'cascade.txt', 'private-dns.txt', 'locales.txt')]
setup = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'emulator-setup.log')
setup_text = setup.read_text(errors='replace')[-10000:] if setup.exists() else 'Emulator script did not start'
capture = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'learning-capture.txt')
text = setup_text + '\n' + (capture.read_text(errors='replace') if capture.exists() else 'Screenshot handshake did not run') + '\n' + '\n'.join(p.name + '\n' + p.read_text(errors='replace') for p in logs)
capture_marker = 'PASS: real window screenshot' if int(os.environ['API_LEVEL']) >= 34 else 'PASS: legacy ordinary service connects'
cascade = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'cascade.txt')
cascade_ok = cascade.exists() and 'PASS: bounded cascade' in cascade.read_text() and 'FAIL:' not in cascade.read_text()
text += '\n' + (cascade.read_text(errors='replace') if cascade.exists() else 'Cascade probe did not run')
dns = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'private-dns.txt')
dns_ok = dns.exists() and 'PASS: private DNS UID guard' in dns.read_text() and 'FAIL:' not in dns.read_text()
text += '\n' + (dns.read_text(errors='replace') if dns.exists() else 'Private DNS probe did not run')
locales = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'locales.txt')
locales_ok = locales.exists() and 'PASS: actual app locales' in locales.read_text() and 'FAIL:' not in locales.read_text()
text += '\n' + (locales.read_text(errors='replace') if locales.exists() else 'App locale probe did not run')
locale_crash = (pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')) / 'locales-crash.log')
if not locales_ok and locale_crash.exists(): text += '\n' + locale_crash.read_text(errors='replace')[-12000:]
ok = dns_ok and cascade_ok and locales_ok and capture.exists() and capture_marker in capture.read_text() and 'FAIL:' not in capture.read_text() and len(logs) == 7 and all('PASS: launcher/icon' in p.read_text() and 'FAIL:' not in p.read_text() for p in logs)
payload = {'name':os.environ.get('CHECK_PREFIX','Emulator UI diagnostics API ')+os.environ['API_LEVEL'], 'head_sha':os.environ['GITHUB_SHA'], 'status':'completed', 'conclusion':'success' if ok else 'failure', 'output':{'title':'Android API '+os.environ['API_LEVEL']+' UI smoke results', 'summary':text[-45000:] or 'Emulator did not reach instrumentation; inspect setup step.'}}
previews = {}
try:
    from PIL import Image
    for name in ['default-learningDialog.png', 'default-videoDialog.png', 'dark-page-3.png', 'compact-large-page-2.png']:
        files = list(pathlib.Path(os.environ.get('REPORT_DIRECTORY', '.test-screenshots')).rglob(name))
        if files:
            image = Image.open(files[0]).convert('RGB')
            image.thumbnail((240, 640))
            data = io.BytesIO(); image.save(data, 'JPEG', quality=42, optimize=True)
            previews[name] = base64.b64encode(data.getvalue()).decode()
    text_data = json.dumps(previews)
    if len(text_data) < 60000: payload['output']['text'] = text_data
except (ImportError, OSError): pass
pathlib.Path('/tmp/ui-check.json').write_text(json.dumps(payload))
