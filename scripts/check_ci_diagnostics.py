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
    finally:
        os.chdir(old)
print('PASS: actual workflow diagnostic payload follows current build status/attempt, preserves failures, separates UI checks (offline, no GitHub writes)')

print('PASS: mandatory no-secret release-only compile/unit/lint gate and separate report, signing and device claims remain distinct (source checks only)')
