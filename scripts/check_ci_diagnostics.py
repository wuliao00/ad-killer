#!/usr/bin/env python3
"""Execute the workflow's actual payload builder offline. Never sends or changes GitHub checks."""
import json
import os
from pathlib import Path
import tempfile
import textwrap
from unittest.mock import patch

workflow = Path('.github/workflows/android.yml').read_text()
# Release-only classes need an independent compile/test/lint gate: signing-negative
# assembly intentionally stops before those tasks and is not release-source coverage.
release_step = workflow.split('      - name: Release sources, unit tests and lint without signing\n', 1)[1].split('      - name:', 1)[0]
assert 'if:' not in release_step and 'continue-on-error' not in release_step
assert 'set -o pipefail' in release_step and 'tee -a build.log' in release_step
tasks = release_step.split('./gradlew ', 1)[1].split(' --stacktrace', 1)[0].split()
assert tasks == [':app:compileReleaseJavaWithJavac', ':app:testReleaseUnitTest', ':app:lintRelease']
for forbidden in ('secrets.', 'assembleRelease', 'packageRelease', 'signRelease', 'KEYSTORE', '|| true'):
    assert forbidden not in release_step, forbidden
assert 'app/build/reports/lint-results-release.html' in workflow
signing_step = workflow.split('      - name: Release signing must fail closed without secrets\n', 1)[1].split('      - name:', 1)[0]
assert 'for task in assembleRelease bundleRelease packageRelease; do' in signing_step
assert 'Formal release signing input missing:' in signing_step and 'exit 1' in signing_step
# Resource tasks have no distributable artifact and must not be mistaken for packageRelease.
gradle = Path('app/build.gradle.kts').read_text()
import re
artifact_gate = gradle.split('val formalArtifactTasks = ', 1)[1].split('if (formalArtifactTasks.isNotEmpty())', 1)[0]
assert 'startsWith' not in artifact_gate and 'it.project == project && it.name in setOf(' in artifact_gate
artifact_tasks = set(re.findall(r'"([A-Za-z0-9]+)"', artifact_gate))
assert artifact_tasks == {'assembleRelease', 'bundleRelease', 'packageRelease', 'packageReleaseBundle',
                          'packageReleaseUniversalApk', 'signRelease', 'signReleaseBundle'}
for non_artifact in ('compileReleaseJavaWithJavac', 'packageReleaseResources', 'bundleReleaseLocalLintAar',
                     'packageReleaseUnitTestForUnitTest', 'testReleaseUnitTest', 'lintRelease'):
    assert non_artifact not in artifact_tasks
assert 'formalArtifactTasks.joinToString { task -> task.path }' in gradle
step = workflow.split('      - name: Publish current-attempt build diagnostics as a check\n', 1)[1].split('  ui-smoke:', 1)[0]
assert 'if: always()' in step and 'BUILD_STATUS: ${{ job.status }}' in step
builder = textwrap.dedent(step.split("          python3 - <<'PY'\n", 1)[1].split('\n          PY\n', 1)[0])
assert 'gh api' not in builder and 'subprocess' not in builder
with tempfile.TemporaryDirectory() as directory:
    root = Path(directory)
    script = builder.replace("pathlib.Path('/tmp/check.json')", f'pathlib.Path({str(root / "payload.json")!r})')
    old = Path.cwd()
    try:
        os.chdir(root)
        for status in ('success', 'failure', 'cancelled', 'unexpected'):
            for has_log in (True, False):
                log = root / 'build.log'
                if has_log:
                    log.write_text('Previous or current attempt diagnostic: HTTP 429\n')
                else:
                    log.unlink(missing_ok=True)
                environment = {'BUILD_STATUS': status, 'GITHUB_RUN_ATTEMPT': '3', 'GITHUB_RUN_ID': '123',
                               'GITHUB_REPOSITORY': 'example/project', 'GITHUB_SHA': 'test-sha',
                               'GITHUB_SERVER_URL': 'https://github.com'}
                with patch.dict(os.environ, environment):
                    exec(compile(script, 'android.yml build diagnostics', 'exec'), {})
                payload = json.loads((root / 'payload.json').read_text())
                expected = 'failure' if status == 'unexpected' else status
                assert payload['conclusion'] == expected
                assert payload['head_sha'] == 'test-sha'
                assert payload['external_id'] == '123:3:build'
                assert payload['details_url'] == 'https://github.com/example/project/actions/runs/123/attempts/3'
                assert payload['output']['title'] == f'Build attempt 3: {expected}'
                summary = payload['output']['summary']
                if status == 'success':
                    assert 'Current build job succeeded' in summary and 'UI matrix results are separate' in summary
                    assert 'HTTP 429' not in summary
                    assert 'debug/release unit tests and lint' in summary
                    assert 'unsigned release-source compilation' in summary
                    assert 'No signed release APK was validated by this job' in summary
                else:
                    assert ('HTTP 429' if has_log else 'Build did not start') in summary
                    assert 'JUnit summary: suites=0 tests=0 failuresAndErrors=0 skipped=0' in summary
        # Reproduce a compiler/lint/task-graph failure after many successful test suites.
        # Previously their raw XML displaced the only build error in the tail of the check.
        results = root / 'app/build/test-results/testDebugUnitTest'
        results.mkdir(parents=True)
        for index in range(220):
            (results / f'TEST-pass-{index:03}.xml').write_text(
                '<testsuite tests="2" failures="0" errors="0" skipped="1">'
                '<testcase name="pass"/><system-out>' + 'successful noise ' * 400 + '</system-out></testsuite>')
        (results / 'TEST-failure.xml').write_text(
            '<testsuite tests="1" failures="1" errors="0" skipped="0"><testcase classname="Example" name="broken">'
            '<failure message="assertion failed">Expected one, got two</failure></testcase></testsuite>')
        (results / 'TEST-corrupt.xml').write_text('<not-closed')
        (root / 'build.log').write_text('older noise ' * 10000 + '\nCURRENT BUILD FAILURE: task-graph signing guard\n')
        (root / 'core-checks.log').write_text('core tail retained\n')
        with patch.dict(os.environ, {**environment, 'BUILD_STATUS': 'failure'}):
            exec(compile(script, 'android.yml populated diagnostics', 'exec'), {})
        payload = json.loads((root / 'payload.json').read_text())
        summary = payload['output']['summary']
        assert 'CURRENT BUILD FAILURE: task-graph signing guard' in summary
        assert 'core tail retained' in summary and 'Example.broken' in summary
        assert 'Expected one, got two' in summary and 'Unreadable test result:' in summary
        assert 'suites=221 tests=441 failuresAndErrors=1 skipped=220' in summary
        assert 'successful noise' not in summary
        assert payload['conclusion'] == 'failure' and len(summary.encode('utf-8')) < 65535
        # Multibyte failures respect GitHub's byte limit and remain valid UTF-8.
        (root / 'build.log').write_text('超时诊断' * 40000)
        with patch.dict(os.environ, {**environment, 'BUILD_STATUS': 'failure'}):
            exec(compile(script, 'android.yml multibyte diagnostics', 'exec'), {})
        summary = json.loads((root / 'payload.json').read_text())['output']['summary']
        assert len(summary.encode('utf-8')) < 65535 and '\ufffd' not in summary
    finally:
        os.chdir(old)
print('PASS: actual workflow diagnostic payload follows current build status/attempt, preserves failures, separates UI checks (offline, no GitHub writes)')

print('PASS: mandatory no-secret release-only compile/unit/lint gate and separate report, signing and device claims remain distinct (source checks only)')
