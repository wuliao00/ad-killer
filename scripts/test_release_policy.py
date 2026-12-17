#!/usr/bin/env python3
"""Fail-closed test-release metadata checks. No keys, network, subprocesses or GitHub writes."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shlex

PRERELEASE_VERSION = re.compile(r'(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)-(?:alpha|beta|rc)\.[1-9][0-9]*')
STABLE_VERSION = re.compile(r'(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)')


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        assert key not in result, 'Duplicate candidate field'
        result[key] = value
    return result


def candidate(root, requested='', ref=''):
    root = Path(root)
    policy = json.loads((root / 'docs/releases/TEST_CANDIDATE.json').read_text(), object_pairs_hook=unique_object)
    assert set(policy) == {'version', 'versionCode', 'channel', 'complete'}, 'Unknown candidate fields'
    version = policy['version']
    assert policy['channel'] in ('prerelease', 'stable'), 'Unknown channel'
    stable = policy['channel'] == 'stable'
    assert type(policy['complete']) is bool and policy['complete'] is stable, 'complete must be true only for stable and false only for prerelease'
    assert type(policy['versionCode']) is int and 1 <= policy['versionCode'] <= 2100000000, 'Invalid versionCode'
    if stable:
        assert isinstance(version, str) and STABLE_VERSION.fullmatch(version), 'Explicit stable version required'
    else:
        assert isinstance(version, str) and PRERELEASE_VERSION.fullmatch(version), 'Explicit alpha/beta/rc version required'
    assert not requested or requested == version, 'Requested version differs from candidate'
    assert not ref or ref.startswith('refs/heads/'), 'Only branch builds, not PRs/tags'
    source = (root / 'app/build.gradle.kts').read_text()
    assert re.findall(r'\bversionName\s*=\s*"([^"]+)"', source) == [version], 'App version mismatch'
    assert re.findall(r'\bversionCode\s*=\s*([0-9]+)', source) == [str(policy['versionCode'])], 'App versionCode mismatch'
    notes = (root / f'docs/releases/{version}.md').read_text()
    assert len(notes.strip()) >= 1000, 'Detailed test notes required'
    for disclosure in ('## 未完成与风险', '## 安装与签名', '## 测试步骤', 'Shizuku', 'Private DNS', 'GPL', '60', 'L3–L6'):
        assert disclosure in notes, 'Missing release disclosure: ' + disclosure
    assert ('正式版' if stable else '不是正式版') in notes, 'Missing release channel disclosure'
    gate = root / 'docs/releases/STABLE_ACCEPTANCE.md'
    assert gate.is_file(), 'Stable gate must remain separate'
    if stable:
        assert '- [ ]' not in gate.read_text(), 'Stable acceptance gate is not satisfied for a stable candidate'
    return policy


def fingerprint(value):
    assert isinstance(value, str) and len(value) <= 200, 'Invalid certificate fingerprint'
    result = re.sub(r'[:\s]', '', value).lower()
    assert re.fullmatch(r'[0-9a-f]{64}', result), 'Expected SHA-256 certificate fingerprint required'
    return result


def verify_apk(policy, badging, signature, expected_cert):
    packages = [line for line in badging.splitlines() if line.startswith('package: ')]
    assert len(packages) == 1, 'One package metadata record required'
    tokens = shlex.split(packages[0][len('package: '):])
    fields = {}
    for token in tokens:
        key, value = token.split('=', 1)
        assert key not in fields, 'Duplicate package metadata'
        fields[key] = value
    assert fields.get('name') == 'io.github.adkiller', 'Wrong application ID'
    assert fields.get('versionName') == policy['version'], 'APK version mismatch'
    assert fields.get('versionCode') == str(policy['versionCode']), 'APK versionCode mismatch'
    assert "sdkVersion:'26'" in badging.splitlines() and "targetSdkVersion:'35'" in badging.splitlines(), 'Unexpected SDK levels'
    assert not any('application-debuggable' in line for line in badging.splitlines()), 'Debuggable APK forbidden'
    # apksigner from newer build-tools prints "V2 Signer: certificate SHA-256 digest:"; older
    # build-tools print "Signer #1 certificate SHA-256 digest:". Accept both shapes.
    digests = re.findall(r'^(?:Signer #\d+|V\d+(?:\.\d+)? Signer):? certificate SHA-256 digest: (.+)$', signature, re.M)
    assert len(digests) == 1 and fingerprint(digests[0]) == fingerprint(expected_cert), 'Unexpected APK certificate'
    assert 'Number of signers: 1' in signature.splitlines(), 'Exactly one signer required'
    assert 'Verified using v2 scheme (APK Signature Scheme v2): true' in signature.splitlines(), 'APK v2 signature required'
    assert 'android debug' not in signature.lower(), 'Debug signer forbidden'
    return fingerprint(digests[0])


def evidence(policy, sha, run, report, cert):
    assert re.fullmatch(r'[0-9a-f]{40}', sha) and sha != '0' * 40, 'Full tested source SHA required'
    assert re.fullmatch(r'[1-9][0-9]*', run), 'Workflow run required'
    assert report.get('conclusion') == 'success' and report.get('head_sha') == sha, 'Signed APK device tests must pass at this SHA'
    assert report.get('name') == 'Signed release UI diagnostics API 35', 'Signed variant/API evidence required'
    return {'schema': 'signed-test-release-v1', 'version': policy['version'], 'versionCode': policy['versionCode'],
            'applicationId': 'io.github.adkiller', 'channel': policy['channel'], 'complete': policy['complete'],
            'sourceCommit': sha, 'workflowRun': int(run), 'signingCertSha256': fingerprint(cert),
            'debugTestApis': [26, 34, 35, 36], 'signedReleaseTestApis': [35],
            'realDeviceShizuku': 'not-validated', 'power': 'not-measured', 'automaticVision': 'not-connected'}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('mode', choices=('version', 'verify-apk', 'evidence'))
    parser.add_argument('--badging', type=Path)
    parser.add_argument('--signature', type=Path)
    parser.add_argument('--cert-file', type=Path)
    parser.add_argument('--report', type=Path)
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    policy = candidate('.', os.environ.get('REQUESTED_TEST_VERSION', ''), os.environ.get('GITHUB_REF', ''))
    if args.mode == 'version':
        print(policy['version'])
    elif args.mode == 'verify-apk':
        verify_apk(policy, args.badging.read_text(), args.signature.read_text(), args.cert_file.read_text())
        print('PASS: non-debuggable release APK, expected certificate, app ID, version and SDK levels')
    else:
        data = evidence(policy, os.environ['GITHUB_SHA'], os.environ['GITHUB_RUN_ID'],
                        json.loads(args.report.read_text()), args.cert_file.read_text())
        args.output.write_text(json.dumps(data, indent=2) + '\n')


if __name__ == '__main__':
    main()
