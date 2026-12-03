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
assert capture.count('service.clearCache()') == 2, 'Fresh tree required on each side of screenshot boundary'
assert '.takeScreenshotOfWindow(' in capture
assert '.takeScreenshot(' not in capture, 'No whole-display fallback'
assert 'Build.VERSION.SDK_INT<34' in capture
assert 'FLAG_SECURE' in preview and 'FLAG_WINDOW_IS_PARTIALLY_OBSCURED' in preview
assert 'LearningGuard.allowed' in capture and 'LearningGuard.allowed' in preview
assert 'LearningBuffer.take()' in preview and 'onPause()' in preview and 'onWindowFocusChanged' in preview
assert 'main.removeCallbacksAndMessages(null)' in preview
assert 'worker.post' in capture and 'buffer.close()' in capture
print('PASS: source learning guardrails (window-only, private memory preview, no image/file/network/clipboard sink)')
