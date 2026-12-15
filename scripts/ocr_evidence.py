"""Offline consistency checks for recorded OCR CI evidence, NOT live GitHub verification.

Full check summaries are hashed in the reports. Cross-check those hashes/check IDs with
GitHub to audit provenance; structural validation alone cannot authenticate a report.
"""
import re


def validate(report):
    def require(condition, reason):
        if not condition:
            raise ValueError(reason)

    require(report['schema'] == 1 and report['attempt'] >= 1, 'report schema/attempt')
    require(re.fullmatch(r'[0-9a-f]{40}', report['sourceCommit']) is not None, 'source SHA')
    require(report['url'] == f"https://github.com/wuliao00/ad-killer/actions/runs/{report['workflowRun']}", 'run URL')
    apis = report['apis']
    require(len(apis) == 3 and {a['api'] for a in apis} == {26, 34, 35}, 'complete unique API matrix')
    matrix_passed = True
    for api in apis:
        require(re.fullmatch(r'[0-9a-f]{64}', api['summarySha256']) is not None, 'summary hash')
        suite = api['suite']
        require(suite['complete'] and suite['screenshotPullPassed'] and suite['screenshots'] == 77,
                'complete screenshot collection (not sufficient for success)')
        require(not suite['setupFailures'], 'fixture setup failed')
        stages = suite['stages']
        require(len(stages) == 15 and len({s['name'] for s in stages}) == 15, 'unique stages')
        for stage in stages:
            # `adb shell am instrument` can exit 0 even when the instrumentation reports
            # an assertion failure. The suite also checks PASS/FAIL markers; never infer
            # success from exitCode alone (the recorded locale failures have exitCode 0).
            require(not stage['passed'] or (stage['exitCode'] == 0 and not stage['timedOut']), 'stage outcome')
        passed = all(s['passed'] for s in stages)
        require(suite['passed'] == passed, 'suite outcome must retain all stage failures')
        require(api['conclusion'] == ('success' if passed else 'failure'), 'check conclusion')
        matrix_passed = matrix_passed and passed
        capture = [s for s in stages if s['name'] == 'learning-capture']
        require(len(capture) == 1 and capture[0]['passed'], 'native OCR stage must actually pass')
        cases = api['nativeOcrOwnFixtureSamples']
        require(len(cases) == 5 and {c['syntheticCase'] for c in cases} == set(range(5)), 'five distinct cases')
        for case in cases:
            reused = case['syntheticCase'] != 0
            require(case['reused'] == reused, 'cold/reused identity')
            require(case['loadNs'] == 0 if reused else case['loadNs'] > 0, 'load sample')
            require(0 < case['inferenceNs'] <= case['recognitionWallNs'], 'inference sample')
        idle = api['idleReleaseObservation']
        require(idle['ownFixtures'] == 5 and idle['state'] == 'ABSENT', 'actual idle absence')
        # Observation begins after the last lease/UI teardown, NOT exactly at last lease finish.
        require(0 <= idle['idleReleaseObservedMs'] < 75000, 'unchanged observation watchdog')
        for timeout in api['componentTimeObservations']:
            require(not passed and timeout['outcome'] == 'TIME', 'preserve component failure')
            require(timeout['wallNs'] >= timeout['threadCpuNs'] >= 0, 'component timing')
    require(report['conclusion'] == ('success' if matrix_passed else 'failure'), 'whole matrix conclusion')
