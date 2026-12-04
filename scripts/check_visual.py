#!/usr/bin/env python3
"""Supplementary source checks only; image semantics and lifecycle need JVM/device tests."""
from pathlib import Path
base=Path('app/src/main/java/io/github/adkiller')
core=(base/'core/RoiTemplate.java').read_text()
worker=(base/'learning/LearningVisual.java').read_text()
preview=(base/'ui/LearningActivity.java').read_text()
for source in (core,worker):
    for forbidden in ('FileOutputStream', 'MediaStore', 'openOutputStream', 'getContentResolver', '.compress(',
                      'ClipboardManager', 'Socket(', 'HttpURLConnection', 'Base64', 'performAction', 'dispatchGesture',
                      'takeScreenshot', 'Store(', 'setMaster(', 'android.util.Log', 'System.out'):
        assert forbidden not in source,forbidden
assert 'MAX_ROIS=32' in core and '8000000' in core
assert 'Thread.currentThread().isInterrupted()' in core and 'now<previous' in core
assert 'new Result(Status.INCOMPLETE,Collections.emptyList(),' in core
assert 'contrast>=10' in core and 'aspect<=0.08' in core
assert 'new ThreadPoolExecutor(0,2,60,TimeUnit.SECONDS' in worker
assert 'new SynchronousQueue<>()' in worker and 'AbortPolicy' in worker
assert 'bitmap.getPixels(row,0,row.length,left,y,row.length,1)' in worker and 'current.getAsBoolean()' in worker
assert 'new int[roi.right-roi.left]' in worker and 'pixels.prepare(roi)' in core
assert 'frame.targets.contains(selected)' in worker and 'frame.targets.size()>32' in worker
assert 'token!=visualGeneration || !valid()' in preview
assert 'visualTask.cancel(true)' in preview and 'cancelVisual();main.removeCallbacksAndMessages(null)' in preview
assert 'LearningVisual.analyze' in preview and 'LearningFrame.fresh' in preview
# Recognition is currently explicit frozen-preview only, not an implicit screenshot/automation fallback.
for folder in ('service','privileged'):
    assert (base/folder).is_dir(),folder
    for file in (base/folder).glob('*.java'):
        assert 'RoiTemplate' not in file.read_text() and 'LearningVisual' not in file.read_text(),file
print('PASS: bounded private ROI analysis, two-worker/no-queue limit, cancel generation and no action/image sinks (source checks only)')
