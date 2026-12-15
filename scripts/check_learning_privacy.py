#!/usr/bin/env python3
"""Source guardrails only; cannot prove screenshot privacy or replace device testing."""
from pathlib import Path

base = Path('app/src/main/java/io/github/adkiller')
capture = (base / 'learning/LearningCapture.java').read_text()
preview = (base / 'ui/LearningActivity.java').read_text()
components = list((base / 'learning').glob('*.java')) + [base / 'ui/LearningActivity.java', base / 'ui/LearningPreviewView.java']
for path in components:
    source = path.read_text()
    for forbidden in ('FileOutputStream', 'MediaStore', 'openOutputStream', 'getContentResolver', '.compress(',
                      'ClipboardManager', 'Socket(', 'HttpURLConnection', 'Base64'):
        assert forbidden not in source, f'Unexpected image/data sink {forbidden}: {path}'
assert capture.count('service.clearCache()') == 3, 'Fresh metadata and both screenshot-boundary trees required'
assert 'TYPE_WINDOWS_CHANGED' in capture and 'observeForeground(token)' in capture
assert 'if(!valid(store.load(),activePackage))' in capture
begin = capture[capture.index('private void begin('):capture.index('private void accept(')]
accept = capture[capture.index('private void accept('):capture.index('private static LearningFrame readFrame(')]
assert begin.index('service.clearCache()') < begin.index('service.getRootInActiveWindow()') < begin.index('.takeScreenshotOfWindow(')
assert accept.index('service.clearCache()') < accept.index('service.getRootInActiveWindow()') < accept.index('LearningBuffer.publish(')
assert '.takeScreenshotOfWindow(' in capture
assert '.takeScreenshot(' not in capture, 'No whole-display fallback'
assert 'Build.VERSION.SDK_INT<34' in capture
assert 'FLAG_SECURE' in preview and 'FLAG_WINDOW_IS_PARTIALLY_OBSCURED' in preview
assert 'LearningGuard.allowed' in capture and 'LearningGuard.allowed' in preview
assert 'LearningBuffer.take()' in preview and 'onPause()' in preview and 'onWindowFocusChanged' in preview
assert 'main.removeCallbacksAndMessages(null)' in preview
assert 'worker.post' in capture and 'buffer.close()' in capture
print('PASS: source learning guardrails (window-only, private memory preview, no image/file/network/clipboard sink)')
