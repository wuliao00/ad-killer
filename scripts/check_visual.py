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
assert 'bitmap.getPixels(destination,0,width,left,top,width,height)' in worker and 'RoiPixelBuffer(' in worker and 'current.getAsBoolean()' in worker and 'REFERENCE_OPERATIONS=2000000' in worker
assert 'pixels.prepare(roi)' in core and 'new int[rowWidth*rows]' in Path('app/src/main/java/io/github/adkiller/core/RoiPixelBuffer.java').read_text()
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

slot=(base/'core/VisualReference.java').read_text()
reference=(base/'learning/LearningReference.java').read_text()
for source in (slot,reference):
    for forbidden in ('FileOutputStream','MediaStore','openOutputStream','getContentResolver','.compress(',
                      'ClipboardManager','Socket(','HttpURLConnection','Base64','performAction','dispatchGesture','takeScreenshot','.edit(', 'System.out'):
        assert forbidden not in source,forbidden
assert 'expectedGeneration!=generation' in slot and 'LearningFrame.fresh(now,capturedAt)' in slot
assert 'label.equals(target.label) && id.equals(target.viewId) && textOnly==target.textOnly' in slot
assert 'width==frame.width && height==frame.height' in slot
assert 'registerOnSharedPreferenceChangeListener' in reference and 'unregisterOnSharedPreferenceChangeListener' in reference
assert 'config.localRevision!=frame.revision' in reference and 'Policy.allowedPackage' in reference
assert 'LearningFrame.KEEP_MS-(now-capturedAt)' in reference
assert 'getApplicationContext()' in reference and 'MAIN.removeCallbacks(EXPIRE)' in reference
assert 'referenceConsent.getVisibility()!=View.VISIBLE' in preview
assert 'reference!=io.github.adkiller.learning.LearningReference.get' in preview
assert 'referenceGeneration==io.github.adkiller.learning.LearningReference.generation()' in preview
assert 'confirmReference.setOnClickListener(v->rememberVisual())' in preview
service=(base/'service/AdAccessibilityService.java').read_text()
assert service.count('LearningReference.clear()')==4
for path in base.rglob('*.java'):
    if path.name not in ('LearningActivity.java','LearningReference.java'):
        assert 'LearningReference.publish(' not in path.read_text(),path
print('PASS: explicit memory reference, original TTL, scoped candidates, observer revocation and late-worker guardrails (source checks only)')

components=(base/'core/RoiComponents.java').read_text()
for forbidden in ('android.', 'FileOutputStream','MediaStore','openOutputStream','.compress(',
                  'ClipboardManager','Socket(','HttpURLConnection','Base64','performAction','dispatchGesture','takeScreenshot','Store(', 'System.out'):
    assert forbidden not in components,forbidden
assert 'SIDE=64,MAX_COMPONENTS=256' in components
assert 'new byte[size]' in components and 'new int[size]' in components
assert 'budget.tick(' in components and 'RoiTemplate.failureOf(unavailable)' in components
assert 'budget.tick(2*width)' in components and 'budget.tick(2*width);' in components.split('stage=Stage.THRESHOLD',1)[0]
assert 'budget.tick(width);\n            }' not in components, 'sampling row-end tick must not remain'
assert 'new Result(failure,stage,0,0,0,0,0,0,checkpoint)' in components
assert 'java.util.Arrays.fill(labels,left,right+1,(byte)0)' in components
assert 'budget.tick(3*width+1)' in components and 'queue[slot]=(left<<12)|right' in components
assert 'direction=-1;direction<=1;direction+=2' in components
assert 'LearningVisual.components' in preview
for folder in ('service','privileged'):
    for file in (base/folder).glob('*.java'):
        assert 'RoiComponents' not in file.read_text(),file
print('PASS: bounded four-connected structural inspection, shared budget, no boxes/partial results/actions (source checks only)')

timing=(base/'core/WorkTiming.java').read_text()
for forbidden in ('Store(', 'Bitmap', 'Pixels', 'RoiTemplate', 'FileOutputStream', 'HttpURLConnection', 'System.nanoTime(', 'BooleanSupplier'):
    assert forbidden not in timing,forbidden
assert 'android.os.Debug.threadCpuTimeNanos()' in worker
assert 'WorkTiming.between(wallStart,wallEnd,cpuStart,cpuEnd)' in worker
assert 'new RoiTemplate.Budget(1000000,150000000L)' in worker
assert 'setTag(R.id.learning_components_timing,null)' in preview
assert 'token!=visualGeneration || !valid()' in preview
print('PASS: ephemeral anonymous worker wall/CPU durations, generation-cleared, no deadline/action authority or data sink (source checks only)')

# Diagnostic retention is scalar-only and cannot become an input to engines or deadline decisions.
metrics=(base/'core/ComponentPerformanceWindow.java').read_text()
collector=(base/'learning/LearningPerformance.java').read_text()
for source in (metrics,collector):
    for forbidden in ('android.', 'Store(', 'getSharedPreferences', 'FileOutputStream', 'System.nanoTime(',
                      'Bitmap ', 'Pixels ', 'AccessibilityNodeInfo', 'HttpURLConnection', 'Executor', 'Thread(', 'setMaster(', 'performAction('):
        assert forbidden not in source,forbidden
assert 'CAPACITY=128' in metrics and 'Collections.unmodifiableMap' in metrics
assert 'filter==2 && complete' in metrics and 'wall[i]>=0' in metrics and 'cpu[i]>=0' in metrics
assert 'nearest-rank-per-valid-clock-including-incomplete' in metrics
assert 'callbackEligible=current.getAsBoolean() && !Thread.currentThread().isInterrupted()' in worker
assert worker.index('LearningPerformance.componentCompleted(timing,report,callbackEligible)') < worker.index('if(callbackEligible && current.getAsBoolean() && !Thread.currentThread().isInterrupted())\n                completed.accept')
assert 'catch(RuntimeException|OutOfMemoryError diagnosticsUnavailable)' in worker
for folder in ('service','privileged'):
    for file in (base/folder).glob('*.java'):
        assert 'LearningPerformance' not in file.read_text() and 'ComponentPerformanceWindow' not in file.read_text(),file
print('PASS: anonymous 128-sample manual-only ring includes incomplete/revoked work, per-clock quantiles, no automatic engine/action/deadline dependency (source checks only)')

# Checkpoint diagnostics reuse the SAME clock sample and the original accepted budget state.
checkpoint=core.split('public static final class Checkpoint {',1)[1].split('/** One budget spans',1)[0]
budget=core.split('public static final class Budget {',1)[1].split('private static final class Exhausted',1)[0]
tick=budget.split('void tick(int operations){',1)[1].split('// Invoked only AFTER',1)[0]
assert budget.count('clock.getAsLong()')==2  # Constructor baseline + original per-tick read, no extras.
for condition in ('Thread.currentThread().isInterrupted()', 'now<previous || now-started<0',
                  'now-started>=timeout', 'operations<1 || remaining<operations'):
    assert condition in tick, condition
assert tick.index('Failure.INTERRUPTED') < tick.index('Failure.CLOCK') < tick.index('Failure.TIME') < tick.index('Failure.OPERATIONS')
assert 'remaining-=operations;previous=now;' in tick
assert 'initialOperations-remaining' in budget and 'valid?elapsed:-1,valid?gap:-1' in budget
assert 'RoiTemplate.checkpointOf(unavailable,budget)' in components
assert 'budget.checkpoint()' in components
assert 'setTag(R.id.learning_components_checkpoint,report==null?null:report.checkpoint)' in preview
assert 'setTag(R.id.learning_components_checkpoint,null)' in preview
assert '.checkpoint' not in metrics and '.checkpoint' not in collector  # No new retention in 128-ring.
for source in (checkpoint,):
    for forbidden in ('Pixels', 'Bitmap', 'Roi ', 'LongSupplier', 'System.nanoTime', 'clock.getAsLong', 'Throwable', 'Exception', 'String label', 'String pkg'):
        assert forbidden not in source, forbidden
for folder in ('service','privileged'):
    for file in (base/folder).glob('*.java'):
        assert 'RoiTemplate.Checkpoint' not in file.read_text(),file
print('PASS: immutable anonymous checkpoint at original budget sample, no extra clock reads/recharging/retention or action authority (source checks only)')


# Component-only native-read batching; logical sampling and the original shared budget are unchanged.
reader=(base/'core/RoiPixelBuffer.java').read_text()
for forbidden in ('android.', 'FileOutputStream', 'Socket(', 'HttpURLConnection', 'System.nanoTime(',
                  'Executor', 'Store(', 'performAction', 'dispatchGesture', 'takeScreenshot', 'static int[]'):
    assert forbidden not in reader,forbidden
assert 'MAX_BULK_PIXELS=16384,MAX_BULK_ROWS=64' in reader
assert 'selectedHeight<=MAX_BULK_ROWS && (long)rowWidth*selectedHeight<=MAX_BULK_PIXELS' in reader
assert 'source.read(buffer,roi.left,top,rowWidth,rows)' in reader
assert reader.index('budget.tick(buffer.length)') < reader.index('source.read(buffer,roi.left,top,rowWidth,rows)') < reader.index('budget.tick(1)')
assert 'ensureCurrent();cachedTop=top' in reader and 'else if(changedRow)ensureCurrent()' in reader
assert 'roi=null;buffer=null' in reader and 'catch(RuntimeException unavailable){fail();throw unavailable;}' in reader
component_worker=worker.split('public static Future<?> components(',1)[1].split('public static Future<?> remember(',1)[0]
assert component_worker.index('new RoiTemplate.Budget(1000000,150000000L)') < component_worker.index('new io.github.adkiller.core.RoiPixelBuffer(')
assert 'bitmap.getPixels(destination,0,width,left,top,width,height)' in worker and 'RoiPixelBuffer(' in worker and 'current.getAsBoolean()' in worker and 'REFERENCE_OPERATIONS=2000000' in worker
assert 'RoiComponents.analyze(buffer,roi(frame,selected),budget)' in component_worker
assert '},current,budget)' in component_worker
for key in ('learning_components_reads','learning_components_buffer'):
    assert 'setTag(R.id.'+key+',null)' in preview
assert 'Small component ROI did not use exactly one native read' in Path('app/src/androidTest/java/io/github/adkiller/RoiComponentsProbe.java').read_text()
print('PASS: component ROI bulk native read <=64KiB/64 source rows, row fallback, per-row revocation, same-budget allocation/read and strict actual read-count assertion (source checks only)')


# Debug-only scheduler/ART brackets are diagnostic observations, not excuses to accept TIME.
runtime=(base/'core/WorkerRuntimeCounters.java').read_text()
debug_probe=Path('app/src/debug/java/io/github/adkiller/learning/ComponentRuntimeProbe.java').read_text()
release_probe=Path('app/src/release/java/io/github/adkiller/learning/ComponentRuntimeProbe.java').read_text()
for forbidden in ('System.nanoTime(', 'android.', 'FileInputStream', 'Thread', 'Bitmap', 'RoiTemplate', 'BooleanSupplier'):
    assert forbidden not in runtime,forbidden
for forbidden in ('FileOutputStream','setThreadPriority','Thread.sleep','System.gc(', 'getPid(', 'myPid(', 'myTid(',
                  'exec(', 'executeShellCommand', 'takeScreenshot', 'performAction', 'android.util.Log', 'System.out'):
    assert forbidden not in debug_probe,forbidden
assert 'new FileInputStream("/proc/thread-self/schedstat")' in debug_probe and 'new byte[256]' in debug_probe
assert 'Debug.getRuntimeStat(key)' in debug_probe
assert 'return WorkerRuntimeCounters.UNKNOWN;' in release_probe
for forbidden in ('/proc/', 'android.os.', 'FileInputStream', 'getRuntimeStat'):
    assert forbidden not in release_probe,forbidden
assert component_worker.count('ComponentRuntimeProbe.capture()')==2
assert component_worker.index('new RoiTemplate.Budget(1000000,150000000L)') < component_worker.index('runtimeBefore=ComponentRuntimeProbe.capture()')
assert 'WorkerRuntimeCounters.between(' in component_worker and 'setTag(R.id.learning_components_runtime,null)' in preview
assert 'runtimeDelta' not in metrics and 'WorkerRuntimeCounters' not in collector
for folder in ('service','privileged'):
    for file in (base/folder).glob('*.java'):
        assert 'ComponentRuntimeProbe' not in file.read_text() and 'WorkerRuntimeCounters' not in file.read_text(),file
print('PASS: debug-only bounded self-thread scheduler/process-GC brackets, release no-op, unknown/reset-safe deltas, same deadline, no PID/content/history/authority (source checks only)')

# The capture fixture must observe worker return, not assume its in-worker callback makes
# a zero-capacity executor ready. This does not retry an image task or alter production limits.
capture_probe=Path('app/src/androidTest/java/io/github/adkiller/LearningCaptureInstrumentation.java').read_text()
handoff=capture_probe.split('private void awaitVisualWorkerReturn(',1)[1].split('private String shell(',1)[0]
assert 'task.get(5,java.util.concurrent.TimeUnit.SECONDS)' in handoff
assert 'worker.getState()' in handoff and 'worker.getStackTrace()' in handoff
assert 'java.util.concurrent.SynchronousQueue' in handoff
for forbidden in ('LearningVisual.', '.submit(', '.execute(', '.cancel(', 'setThreadPriority', '.interrupt(', 'setCorePoolSize', 'prestart'):
    assert forbidden not in handoff,forbidden
for task in ('visualTask','canceled','extraction','componentTask','revokedComponents','revokedAfterStart'):
    assert f'awaitVisualWorkerReturn({task},visualWorker)' in capture_probe,task
assert capture_probe.index('awaitVisualWorkerReturn(extraction,visualWorker)') < capture_probe.index('Future<?> componentTask=')
assert 'componentAdmitted && componentCallback' in capture_probe
assert 'components[0].result.complete()' in capture_probe
print('PASS: capture fixture waits for actual no-queue worker handoff between independent tasks; no image retry, TIME acceptance or production executor change (source checks only)')
