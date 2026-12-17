#!/usr/bin/env python3
"""Offline negative tests of actual prerelease policy and UI reporter; no credentials/network/releases."""
import copy
import importlib.util
import json
import os
import re
from pathlib import Path
import tempfile
from unittest.mock import patch

ROOT = Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location('test_release_policy', ROOT / 'scripts/test_release_policy.py')
policy = importlib.util.module_from_spec(spec)
spec.loader.exec_module(policy)
count = 0


def check(value):
    global count
    assert value
    count += 1


def refuses(work):
    global count
    try:
        work()
    except (AssertionError, ValueError, TypeError, KeyError, FileNotFoundError):
        count += 1
        return
    raise AssertionError('Invalid release input was accepted')


original = json.loads((ROOT / 'docs/releases/TEST_CANDIDATE.json').read_text(), object_pairs_hook=policy.unique_object)
stable = original['channel'] == 'stable'
check(original['channel'] in ('prerelease', 'stable'))
check(original['complete'] is stable)
with tempfile.TemporaryDirectory() as directory:
    root = Path(directory)
    (root / 'app').mkdir()
    (root / 'docs/releases').mkdir(parents=True)
    # Ordinary/stable CI tests the policy on a fixture. Only the explicit publishing job compares
    # against the LIVE app version; otherwise a retained beta candidate would block future stable CI.
    build = (ROOT / 'app/build.gradle.kts').read_text()
    build = re.sub(r'\bversionName\s*=\s*"[^"]+"', 'versionName = "' + original['version'] + '"', build)
    build = re.sub(r'\bversionCode\s*=\s*[0-9]+', 'versionCode = ' + str(original['versionCode']), build)
    notes = (ROOT / f'docs/releases/{original["version"]}.md').read_text()
    (root / 'app/build.gradle.kts').write_text(build)
    (root / f'docs/releases/{original["version"]}.md').write_text(notes)
    gate = root / 'docs/releases/STABLE_ACCEPTANCE.md'
    gate_ok = '# Owner override record — no unchecked boxes\n'
    gate.write_text(gate_ok)
    target = root / 'docs/releases/TEST_CANDIDATE.json'
    target.write_text(json.dumps(original))
    check(policy.candidate(root, original['version'], 'refs/heads/arena/test') == original)
    gate.write_text('- [ ] Must not be bypassed\n')
    if stable:
        refuses(lambda: policy.candidate(root))
    else:
        check(policy.candidate(root) == original)
    gate.write_text(gate_ok)
    for bad in ('1.0.0', 'v0.6.0-beta.1', '0.6.0-dev.1', '0.6.0-beta.0', '00.6.0-beta.1', '0.6.0-beta.1\n', '../x', '${run}'):
        p = dict(original, version=bad)
        target.write_text(json.dumps(p))
        refuses(lambda: policy.candidate(root))
    other_channel = 'prerelease' if stable else 'stable'
    for field, value in (('versionCode', True), ('versionCode', 0), ('versionCode', '7'), ('complete', not original['complete']), ('complete', 0), ('channel', other_channel), ('extra', 'x')):
        p = dict(original)
        p[field] = value
        target.write_text(json.dumps(p))
        refuses(lambda: policy.candidate(root))
    target.write_text(json.dumps(original)[:-1] + ', \"complete\": false}')
    refuses(lambda: policy.candidate(root))
    target.write_text(json.dumps(original))
    refuses(lambda: policy.candidate(root, '9.9.9-beta.1'))
    refuses(lambda: policy.candidate(root, '', 'refs/tags/v' + original['version']))
    refuses(lambda: policy.candidate(root, '', 'refs/pull/1/head'))
    (root / 'app/build.gradle.kts').write_text(build.replace(original['version'], '0.6.0'))
    refuses(lambda: policy.candidate(root))
    (root / 'app/build.gradle.kts').write_text(build + '\nversionCode = 100\n')
    refuses(lambda: policy.candidate(root))
    (root / 'app/build.gradle.kts').write_text(build)
    (root / f'docs/releases/{original["version"]}.md').write_text('brief')
    refuses(lambda: policy.candidate(root))
    (root / f'docs/releases/{original["version"]}.md').write_text(notes.replace('## 未完成与风险', 'Other'))
    refuses(lambda: policy.candidate(root))

cert = 'ab' * 32
badging = f"package: name='io.github.adkiller' versionCode='{original['versionCode']}' versionName='{original['version']}' platformBuildVersionName='15'\nsdkVersion:'26'\ntargetSdkVersion:'35'\n"
signature = f'Verified using v2 scheme (APK Signature Scheme v2): true\nNumber of signers: 1\nSigner #1 certificate DN: CN=Project Release\nSigner #1 certificate SHA-256 digest: {cert}\n'
# Newer build-tools print "V2 Signer:" instead of "Signer #1"; both shapes must verify.
signature_v2 = f'Verified using v2 scheme (APK Signature Scheme v2): true\nNumber of signers: 1\nV2 Signer: certificate DN: CN=Project Release\nV2 Signer: certificate SHA-256 digest: {cert}\n'
check(policy.verify_apk(original, badging, signature, ':'.join(['AB'] * 32)) == cert)
check(policy.verify_apk(original, badging, signature_v2, ':'.join(['AB'] * 32)) == cert)
for bad in (badging.replace('io.github.adkiller', 'io.github.other'), badging.replace(original['version'], '0.6.0'),
            badging.replace(f"versionCode='{original['versionCode']}'", "versionCode='1'"),
            badging.replace("sdkVersion:'26'", "sdkVersion:'25'"), badging.replace("targetSdkVersion:'35'", "targetSdkVersion:'34'"),
            badging + 'application-debuggable\n', badging + badging.splitlines()[0] + '\n',
            badging.replace("platformBuildVersionName='15'", "versionCode='7'"), ''):
    refuses(lambda: policy.verify_apk(original, bad, signature, cert))
for bad in (signature.replace('Project Release', 'Android Debug'), signature.replace(cert, 'cd' * 32),
            signature_v2.replace(cert, 'cd' * 32), signature_v2.replace('Project Release', 'Android Debug'),
            signature.replace('true', 'false'), signature.replace('Number of signers: 1', 'Number of signers: 2'),
            signature + f'Signer #2 certificate SHA-256 digest: {cert}\n', ''):
    refuses(lambda: policy.verify_apk(original, badging, bad, cert))
for bad in ('', 'ab' * 31, 'gg' * 32, 'a' * 201):
    refuses(lambda: policy.fingerprint(bad))

sha = '1' * 40
report = {'name': 'Signed release UI diagnostics API 35', 'conclusion': 'success', 'head_sha': sha}
proof = policy.evidence(original, sha, '123', report, cert)
check(proof['sourceCommit'] == sha and proof['channel'] == original['channel'] and proof['complete'] is original['complete'])
check(proof['debugTestApis'] == [26, 34, 35, 36] and proof['signedReleaseTestApis'] == [35])
for field, value in (('name', 'Emulator UI diagnostics API 35'), ('conclusion', 'failure'), ('head_sha', '2' * 40)):
    bad = dict(report)
    bad[field] = value
    refuses(lambda: policy.evidence(original, sha, '123', bad, cert))
for bad in ('', '0' * 40, '1' * 39, 'not-a-sha'):
    refuses(lambda: policy.evidence(original, bad, '123', report, cert))
for run in ('0', 'abc', '123\n'):
    refuses(lambda: policy.evidence(original, sha, run, report, cert))

# Execute the same payload builder used by BOTH debug and signed-variant jobs.
script = (ROOT / 'scripts/ui_diagnostics.py').read_text()
with tempfile.TemporaryDirectory() as directory:
    root = Path(directory)
    script = script.replace("pathlib.Path('/tmp/ui-check.json')", f'pathlib.Path({str(root / "check.json")!r})')
    def logs(api):
        for old in root.glob('*'):
            old.unlink()
        (root / 'learning-capture.txt').write_text('PASS: real window screenshot\n' if api >= 34 else 'PASS: legacy ordinary service connects\n')
        (root / 'cascade.txt').write_text('PASS: bounded cascade\n')
        (root / 'memo.txt').write_text('PASS: scoped confirmed node hints\n')
        (root / 'activity-scope.txt').write_text('PASS: bounded Activity prefix scope\n')
        (root / 'prerequisites.txt').write_text('PASS: bounded same-group prerequisites\n')
        (root / 'advanced.txt').write_text('PASS: separately authorized advanced chains\n')
        (root / 'private-dns.txt').write_text('PASS: private DNS UID guard\n')
        (root / 'locales.txt').write_text('PASS: actual app locales\n')
        for name in ('default', 'dark', 'dark-dynamic', 'large-font', 'compact-large', 'reduced-motion', 'tablet'):
            (root / (name + '.txt')).write_text('PASS: launcher/icon\n')
        stages = ('learning-capture','cascade','memo','activity-scope','prerequisites','advanced','private-dns','locales','default','dark','dark-dynamic','large-font','compact-large','reduced-motion','tablet')
        (root / 'suite-status.json').write_text(json.dumps({'schema':1,'complete':True,'passed':True,'setupFailures':[],
            'screenshotPullPassed':True,'screenshots':77,'stages':[{'name':n,'exitCode':0,'timedOut':False,'passed':True} for n in stages]}))
    def payload(api, prefix):
        env = {'REPORT_DIRECTORY': str(root), 'API_LEVEL': str(api), 'GITHUB_SHA': sha, 'CHECK_PREFIX': prefix}
        with patch.dict(os.environ, env):
            exec(compile(script, 'ui_diagnostics.py', 'exec'), {})
        return json.loads((root / 'check.json').read_text())
    for api, prefix in ((26, 'Emulator UI diagnostics API '), (34, 'Emulator UI diagnostics API '), (35, 'Signed release UI diagnostics API ')):
        logs(api)
        p = payload(api, prefix)
        check(p['conclusion'] == 'success' and p['name'] == prefix + str(api) and p['head_sha'] == sha)
        for name in ('learning-capture', 'cascade', 'memo', 'activity-scope', 'prerequisites', 'advanced', 'private-dns', 'locales', 'default', 'tablet'):
            path = root / (name + '.txt')
            saved = path.read_text()
            path.unlink()
            check(payload(api, prefix)['conclusion'] == 'failure')
            path.write_text(saved + 'FAIL: synthetic refusal\n')
            check(payload(api, prefix)['conclusion'] == 'failure')
            path.write_text(saved)
        (root / 'extra.txt').write_text('PASS: launcher/icon\n')
        check(payload(api, prefix)['conclusion'] == 'failure')
        (root / 'extra.txt').unlink()
        (root / 'learning-capture.txt').write_text('PASS: legacy ordinary service connects\n' if api >= 34 else 'PASS: real window screenshot\n')
        check(payload(api, prefix)['conclusion'] == 'failure')

workflow = (ROOT / '.github/workflows/android.yml').read_text()
check('needs: [build, ui-smoke]' in workflow and 'environment: formal-release' in workflow)
check("contains(github.event.head_commit.message, '[test-release]')" in workflow)
check('needs: test-candidate' in workflow)
check('sha256sum -c "$RUNNER_TEMP/candidate-apk.sha256"' in workflow)
check('script: ./scripts/emulator_smoke.sh' in workflow and 'APP_APK: release-output/jingqi-' in workflow)
check('--verify-tag --draft --prerelease --latest=false' in workflow and '--draft=false --prerelease --latest=false' in workflow)
check('gh release upload' not in workflow and '--clobber' not in workflow)
check('-f ref="refs/tags/v$VERSION" -f sha="$GITHUB_SHA"' in workflow)
check('name: signed-test-candidate\n          path: release-output/' in workflow)
check('path: ${{ runner.temp }}' not in workflow and 'name: Destroy signing material and ephemeral instrumentation' in workflow)
check('sign --ks "$ANDROID_KEYSTORE_PATH"' in workflow and 'trap \'rm -f "$ANDROID_KEYSTORE_PATH"\' EXIT' in workflow)
check('Stable acceptance checklist is incomplete' in (ROOT / '.github/workflows/release.yml').read_text())
presence = workflow.split('  signing-presence:', 1)[1]
check("'[signing-check]'" in presence and 'environment: formal-release' in presence)
for forbidden in ('base64 --decode', 'printf', 'keytool', 'gradlew', 'gh ', 'upload-artifact', 'path:', 'echo "${!name}"'):
    check(forbidden not in presence)
check('::error::Required signing Secret unavailable' in presence)


# Future prerelease metadata must describe the actual mandatory debug matrix, not inherit
# a historical three-API list. Signed validation remains API35 only and must not claim API36.
import ast, re
matrix=ast.literal_eval(re.search(r'api: (\[[0-9, ]+\])',workflow).group(1))
check(proof['debugTestApis']==matrix)
check("evidence['debugTestApis']==[26,34,35,36]" in workflow)
check("evidence['signedReleaseTestApis']==[35]" in workflow)

print(f'PASS: {count} prerelease policy/signature/version/evidence/UI negative assertions; no stable-gate bypass or credential/GitHub access')
