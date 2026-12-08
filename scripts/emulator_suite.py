#!/usr/bin/env python3
"""Emulator-only independent probes. Collect every result once; ANY failure fails the suite.

No retries, prewarming, deadline changes, GitHub writes or production configuration. APK install
remains fail-fast in the shell entry point. Each instrumentation is a separate process so a prior
probe exception cannot prevent later evidence. A dead emulator may still prevent useful results.
"""
import json
from pathlib import Path
import subprocess
import shutil

LAYOUTS = ('default', 'dark', 'dark-dynamic', 'large-font', 'compact-large', 'reduced-motion', 'tablet')
RUNNER = 'io.github.adkiller.test/io.github.adkiller.UiSmokeInstrumentation'


def adb(arguments, timeout=30):
    try:
        result = subprocess.run(['adb', *arguments], stdout=subprocess.PIPE,
                                stderr=subprocess.STDOUT, text=True, errors="replace", timeout=timeout, check=False)
        return result.returncode, result.stdout or '', False
    except subprocess.TimeoutExpired as error:
        output = error.stdout or ''
        if isinstance(output, bytes):
            output = output.decode(errors='replace')
        return None, output, True
    except OSError:
        return None, 'ADB could not start\n', False


def run_suite(root=Path('.test-screenshots'), execute=adb):
    root = Path(root)
    root.mkdir(parents=True, exist_ok=True)
    # Never let previous-attempt evidence stand in for an unexecuted stage.
    for name in ('learning-capture', 'cascade', 'memo', 'activity-scope', 'prerequisites', 'advanced', 'private-dns', 'locales', *LAYOUTS):
        (root / (name + '.txt')).unlink(missing_ok=True)
        (root / (name + '-runtime.log')).unlink(missing_ok=True)
    if (root / 'screenshots').exists():
        shutil.rmtree(root / 'screenshots')
    status = {'complete': False, 'schema': 1, 'stages': [], 'setupFailures': [], 'screenshotPullPassed': False,
              'screenshots': 0, 'passed': False}

    def save():
        (root / 'suite-status.json').write_text(json.dumps(status, indent=2) + '\n')

    def control(name, arguments):
        code, text, timed_out = execute(arguments, timeout=30)
        print(text, end='', flush=True)
        if code != 0 or timed_out:
            status['setupFailures'].append(name)
        save()
        return code == 0 and not timed_out

    def failure_runtime(name):
        # Diagnostic reads only after an actual failure, never a retry or acceptance input.
        # Do not collect runtime logs from a connected physical/private device.
        code, qemu, timed_out = execute(['shell', 'getprop', 'ro.kernel.qemu'], timeout=30)
        if code != 0 or timed_out or qemu.strip() != '1':
            return
        code, text, timed_out = execute(['logcat', '-d', '-t', '120', 'AndroidRuntime:E',
                                         'ActivityTaskManager:W', '*:S'], timeout=30)
        details = ('Emulator-only cumulative runtime snapshot, not proof of assertion cause; '
                   f'exitCode={code} timedOut={timed_out}\n') + text[-6000:]
        (root / (name + '-runtime.log')).write_text(details)

    def instrument(name, scenario, marker, timeout):
        code, text, timed_out = execute(['shell', 'am', 'instrument', '-w', '-e', 'scenario', scenario, RUNNER], timeout=timeout)
        if code != 0 or timed_out:
            text += '\nFAIL: instrumentation transport/watchdog; no recognition outcome inferred\n'
        passed = code == 0 and not timed_out and marker in text and 'FAIL:' not in text
        (root / (name + '.txt')).write_text(text)
        print(text, end='', flush=True)
        status['stages'].append({'name': name, 'exitCode': code, 'timedOut': timed_out, 'passed': passed})
        save()
        if not passed:
            failure_runtime(name)
        if timed_out:
            # Killing the ADB client alone can leave instrumentation running on the emulator.
            control('stop-timed-out-' + name, ['shell', 'am', 'force-stop', 'io.github.adkiller'])

    save()  # An interruption cannot leave a stale success manifest.
    code, api_text, timed_out = execute(['shell', 'getprop', 'ro.build.version.sdk'], timeout=30)
    try:
        api = int(api_text.strip()) if code == 0 and not timed_out else 0
    except ValueError:
        api = 0
    if api < 26:
        status['setupFailures'].append('api-level')
        save()
        return 1
    try:
        control('clear-layout-screenshots', ['shell', 'rm', '-rf', '/sdcard/Android/data/io.github.adkiller/files/screenshots'])
        control('font-default', ['shell', 'settings', 'put', 'system', 'font_scale', '1.0'])
        control('capture-window-animation', ['shell', 'settings', 'put', 'global', 'window_animation_scale', '0'])
        control('capture-transition-animation', ['shell', 'settings', 'put', 'global', 'transition_animation_scale', '0'])
        instrument('learning-capture', 'capture', 'PASS: real window screenshot' if api >= 34
                   else 'PASS: legacy ordinary service connects', 180)
        control('restore-window-animation', ['shell', 'settings', 'put', 'global', 'window_animation_scale', '1.0'])
        control('restore-transition-animation', ['shell', 'settings', 'put', 'global', 'transition_animation_scale', '1.0'])
        instrument('cascade', 'cascade', 'PASS: bounded cascade', 420)
        instrument('memo', 'memo', 'PASS: scoped confirmed node hints', 180)
        instrument('activity-scope', 'activity-scope', 'PASS: bounded Activity prefix scope', 120)
        instrument('prerequisites', 'prerequisites', 'PASS: bounded same-group prerequisites', 120)
        instrument('advanced', 'advanced', 'PASS: separately authorized advanced chains', 180)
        instrument('private-dns', 'private-dns', 'PASS: private DNS UID guard', 180)
        control('clear-locale-crash-buffer', ['logcat', '-b', 'crash', '-c'])
        instrument('locales', 'locales', 'PASS: actual app locales', 300)
        code, text, timed_out = execute(['logcat', '-b', 'crash', '-d'], timeout=30)
        (root / 'locales-crash.log').write_text(text)
        if code != 0 or timed_out:
            status['setupFailures'].append('read-locale-crash-buffer')
        for name in LAYOUTS:
            if name == 'large-font':
                control('font-large', ['shell', 'settings', 'put', 'system', 'font_scale', '1.6'])
            if name == 'compact-large':
                control('compact-size', ['shell', 'wm', 'size', '640x1280'])
                control('compact-density', ['shell', 'wm', 'density', '320'])
            if name == 'reduced-motion':
                control('motion-off', ['shell', 'settings', 'put', 'global', 'animator_duration_scale', '0'])
            if name == 'tablet':
                control('font-normal', ['shell', 'settings', 'put', 'system', 'font_scale', '1.0'])
                control('motion-normal', ['shell', 'settings', 'put', 'global', 'animator_duration_scale', '1.0'])
                control('tablet-size', ['shell', 'wm', 'size', 'reset' if api < 34 else '2560x1600'])
                if api < 34:
                    control('tablet-density', ['shell', 'wm', 'density', '160'])
            instrument(name, name, 'PASS: launcher/icon', 180)
        pull_ok = control('screenshot-pull', ['pull', '/sdcard/Android/data/io.github.adkiller/files/screenshots', str(root) + '/'])
        status['screenshotPullPassed'] = pull_ok
        status['screenshots'] = len(list((root / 'screenshots').rglob('*.png')))
        status['passed'] = (not status['setupFailures'] and pull_ok and status['screenshots'] == 77
                            and len(status['stages']) == 15 and all(s['passed'] for s in status['stages']))
    finally:
        # Same cleanup as the outer shell trap, also covered by offline fault injection.
        for name, arguments in (
            ('cleanup-font', ['shell', 'settings', 'put', 'system', 'font_scale', '1.0']),
            ('cleanup-motion', ['shell', 'settings', 'put', 'global', 'animator_duration_scale', '1.0']),
            ('cleanup-window-animation', ['shell', 'settings', 'put', 'global', 'window_animation_scale', '1.0']),
            ('cleanup-transition-animation', ['shell', 'settings', 'put', 'global', 'transition_animation_scale', '1.0']),
            ('cleanup-size', ['shell', 'wm', 'size', 'reset']),
            ('cleanup-density', ['shell', 'wm', 'density', 'reset']),
        ):
            control(name, arguments)
        if status['setupFailures']:
            status['passed'] = False
        status['complete'] = True
        save()
    return 0 if status['passed'] else 1


if __name__ == '__main__':
    raise SystemExit(run_suite())
