#!/usr/bin/env python3
"""Offline asset-integrity tests + supplementary source guards, NOT inference/device acceptance."""
import copy
import hashlib
import io
import json
from pathlib import Path
import tempfile
import zipfile
from prepare_ocr_assets import stage

root=Path(__file__).resolve().parents[1]
def sha(value): return hashlib.sha256(value).hexdigest()
weights=b'own tiny integrity fixture, not ONNX or trained weights'
license_text=b'Apache License, Version 2.0'
notice=b'Apache-2.0 reviewed weight '+sha(weights).encode()
manifest={'distribution':{},'model':{'member':'weights.onnx','bytes':len(weights),'sha256':sha(weights),
 'weightLicenseEvidence':'NOTICE.md','weightLicenseEvidenceSha256':sha(notice),
 'licenseMember':'LICENSE','licenseSha256':sha(license_text)}}
buffer=io.BytesIO()
with zipfile.ZipFile(buffer,'w') as archive:
    for name,value in {'weights.onnx':weights,'NOTICE.md':notice,'LICENSE':license_text}.items(): archive.writestr(name,value)
wheel=buffer.getvalue();manifest['distribution']={'bytes':len(wheel),'sha256':sha(wheel)}
with tempfile.TemporaryDirectory() as directory:
    output=Path(directory)/'valid';stage(wheel,manifest,output)
    assert (output/'ocr/recognition.onnx').read_bytes()==weights
    assert (output/'OCR-MODEL-LICENSES.md').read_bytes()==notice
    assert (output/'OCR-Apache-2.0.txt').read_bytes()==license_text
    assert len(list(output.rglob('*.tmp')))==0
    cases=[(wheel[:-1],manifest),(bytes([wheel[0]^1])+wheel[1:],manifest)]
    for section,field in [('distribution','sha256'),('model','sha256'),('model','weightLicenseEvidenceSha256'),('model','licenseSha256')]:
        bad=copy.deepcopy(manifest);bad[section][field]='0'*64;cases.append((wheel,bad))
    for index,(data,bad) in enumerate(cases):
        target=Path(directory)/f'bad-{index}'
        try:stage(data,bad,target)
        except ValueError:pass
        else:raise AssertionError('Invalid artifact/license staged')
        assert not target.exists()
base=root/'app/src/main/java/io/github/adkiller'
codec=(base/'core/OcrLine.java').read_text();runtime=(base/'learning/OcrRuntime.java').read_text()
worker=(base/'learning/LearningVisual.java').read_text();preview=(base/'ui/LearningActivity.java').read_text()
for source in (codec,runtime):
    for forbidden in ('FileOutputStream','getContentResolver','MediaStore','.compress(', 'HttpURLConnection','Socket(',
                      'ClipboardManager','performAction','dispatchGesture','takeScreenshot','setMaster(', 'android.util.Log','System.out'):
        assert forbidden not in source,forbidden
assert 'float[3*HEIGHT*WIDTH]' in codec and 'HEIGHT=48,WIDTH=320,STEPS=40,CLASSES=18710' in codec
assert 'first=new int[width],second=new int[width]' in codec
assert '(y+.5)*height/HEIGHT-.5' in codec and '(x+.5)*width/resized-.5' in codec
assert 'resized>WIDTH' in codec and 'best!=0 && best!=previous' in codec and 'Float.isFinite(value)' in codec
assert 'FloatBuffer.wrap(input.bgr),new long[]{1,3,48,320}' in runtime
for token in ('options.addCPU(false)','setCPUArenaAllocator(false)','setMemoryPatternOptimization(false)','setIntraOpNumThreads(2)','setInterOpNumThreads(1)','ExecutionMode.SEQUENTIAL',
              '"session.intra_op.allow_spinning","0"','"session.inter_op.allow_spinning","0"',
              'GATE.begin()==0','GATE.finish(SystemClock.elapsedRealtime())','GATE.expire(',
              'IdleModelGate.IDLE_MS,TimeUnit.MILLISECONDS','setRemoveOnCancelPolicy(true)',
              'try(OnnxTensor','try(OrtSession.Result','detached.close()','options.close()'):
    assert token in runtime,token
assert 'IDLE_MS=60000' in (base/'core/IdleModelGate.java').read_text()
model=json.loads((root/'models/recognition-candidate.json').read_text())['model']
assert model['sha256'] in runtime and str(model['bytes']) in runtime
android=json.loads((root/'models/android-recognition.json').read_text())
assert sha((root/'licenses/ONNX-Runtime-MIT.txt').read_bytes())==android['runtime']['licenseSha256']
assert sha((root/'licenses/ONNX-Runtime-ThirdPartyNotices.txt').read_bytes())==android['runtime']['thirdPartyNoticesSha256']
assert android['runtime']['intraOpThreads']==2 and android['runtime']['idleModelReleaseMs']==60000
assert android['runtime']['maven'] in (root/'app/build.gradle.kts').read_text()
recognize=worker.split('public static Future<?> recognize(',1)[1].split('/** Explicit extraction',1)[0]
assert 'WORKERS.submit' in recognize and 'frame.targets.contains(selected)' in recognize
assert 'validate(bitmap,frame)' in recognize and 'current.getAsBoolean() && !Thread.currentThread().isInterrupted()' in recognize
assert 'LearningVisual.recognize(getAssets(),frozen.bitmap' in preview
assert 'if(token!=visualGeneration || !valid())return' in preview
for folder in ('service','privileged'):
    for path in (base/folder).glob('*.java'):
        for forbidden in ('OcrRuntime','OcrLine','LearningVisual.recognize'):
            assert forbidden not in path.read_text(),path
probe=(root/'app/src/androidTest/java/io/github/adkiller/OcrProbe.java').read_text()
assert 'OcrProbe.run(this)' in (root/'app/src/androidTest/java/io/github/adkiller/LearningCaptureInstrumentation.java').read_text()
assert 'new String[]{"Skip ad","跳过广告","スキップ","Install","领取奖励"}' in probe
assert 'SystemClock.elapsedRealtime()-waitStart<75000' in probe and 'State.ABSENT' in probe
assert 'state!=OcrRuntime.State.IDLE && state!=OcrRuntime.State.CLOSING' in probe
for forbidden in ('GATE.', 'expire(', 'setThreadPriority', 'System.gc(', 'prestartCoreThread'):
    assert forbidden not in probe,forbidden
assert 'python3 scripts/check_ocr.py' in (root/'.github/workflows/android.yml').read_text()
print('PASS: offline pinned asset/license corruption guards; bounded real bilinear BGR/CTC, explicit CPU2 lazy/idle lifecycle and manual-only no-action/no-sink boundaries (source checks, not inference acceptance)')

main=(base/'ui/MainActivity.java').read_text()
assert 'getString(R.string.license_ort_notices),getString(R.string.license_ocr_attribution)' in main
assert 'out.size()+n>524288' in main

# Recorded evidence is per-source-SHA, not inherited by later commits. These are structural
# guards only; hashes and check IDs still need to be audited against the linked GitHub run.
from ocr_evidence import validate
reports={}
for path in sorted((root/'docs/evidence').glob('ocr-android-*-ci.json')):
    report=json.loads(path.read_text());validate(report);reports[report['sourceCommit']]=report
validation=android['validation'];current=reports[validation['sourceCommit']]
assert (root/validation['evidence']).resolve()==(root/f"docs/evidence/ocr-android-{current['sourceCommit'][:7]}-ci.json").resolve()
assert current['workflowRun']==validation['workflowRun'] and current['conclusion']==validation['wholeMatrix']=='success'
assert android['status']=='manual-native-fixtures-validated-automatic-vision-unimplemented'
for path in validation['historicalFailureEvidence']:
    assert json.loads((root/path).read_text())['conclusion']=='failure'
failed=reports['447d6b8e170819ab26fe7eb9aa6800999417610d']
assert current['runtime']['cpuArenaEnabled'] is False and current['runtime']['memoryPatternEnabled'] is False
assert android['runtime']['cpuArenaAllocator'] is False and android['runtime']['memoryPatternOptimization'] is False
assert current['runtime']['weightSha256']==model['sha256']
# Corruption tests: complete screenshot collection and native OCR success must never hide
# a locale/component failure; neither stale cold/reuse nor duplicated cases count as evidence.
mutations=[]
bad=copy.deepcopy(failed);bad['conclusion']='success';mutations.append(bad)
bad=copy.deepcopy(failed);bad['apis'][-1]['suite']['passed']=True;mutations.append(bad)
bad=copy.deepcopy(failed);bad['apis'][-1]['conclusion']='success';mutations.append(bad)
bad=copy.deepcopy(current);bad['apis'][0]['nativeOcrOwnFixtureSamples'][0]['reused']=True;mutations.append(bad)
bad=copy.deepcopy(current);bad['apis'][0]['nativeOcrOwnFixtureSamples'][1]['syntheticCase']=0;mutations.append(bad)
bad=copy.deepcopy(current);bad['apis'][0]['suite']['stages'][1]=bad['apis'][0]['suite']['stages'][0];mutations.append(bad)
bad=copy.deepcopy(current);bad['apis'][0]['idleReleaseObservation']['state']='CLOSING';mutations.append(bad)
bad=copy.deepcopy(current);bad['apis'][0]['idleReleaseObservation']['idleReleaseObservedMs']=75000;mutations.append(bad)
for bad in mutations:
    try:validate(bad)
    except ValueError:pass
    else:raise AssertionError('Corrupt evidence accepted')
print('PASS: historical/current OCR evidence consistency and eight corruption refusals; historical whole-matrix failures preserved (offline checks, not live provenance or new device acceptance)')
