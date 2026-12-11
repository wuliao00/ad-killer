#!/usr/bin/env python3
"""Opt-in developer verification; never runs in the Android app or downloads user content.
Fetches a fixed licensed OCR artifact into ignored cache. --smoke needs the pinned optional
Python dependencies in models/recognition-candidate.json. This is NOT ad/device acceptance.
"""
import argparse
import base64
import hashlib
import io
import json
import math
from pathlib import Path
import statistics
import subprocess
import time
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1]


def verified(data, size, sha):
    if len(data) != size or hashlib.sha256(data).hexdigest() != sha:
        raise ValueError('Artifact size/hash mismatch; refusing candidate')
    return data


def fetch(url, size):
    # Exact pinned URL from the reviewed manifest, no arbitrary user URLs or page instructions.
    with urllib.request.urlopen(url, timeout=60) as response:
        data = response.read(size + 1)
    if len(data) != size:
        raise ValueError('Unexpected download length')
    return data


def github_blob(sha):
    if len(sha) != 40 or any(c not in '0123456789abcdef' for c in sha):
        raise ValueError('Invalid pinned Git object')
    response = subprocess.run(['gh', 'api', 'repos/google/fonts/git/blobs/' + sha],
                              check=True, capture_output=True, text=True)
    blob = json.loads(response.stdout)
    if blob['sha'] != sha or blob['encoding'] != 'base64':
        raise ValueError('Unexpected Git object')
    data = base64.b64decode(blob['content'])
    if hashlib.sha1(b'blob ' + str(len(data)).encode() + b'\0' + data).hexdigest() != sha:
        raise ValueError('Git blob content identity mismatch')
    return data


def percentile(values, quantile):
    return sorted(values)[max(0, math.ceil(len(values) * quantile) - 1)]


def smoke(model_path, cache, manifest):
    import numpy as np
    import onnxruntime as ort
    from PIL import Image, ImageDraw, ImageFont, __version__ as pillow_version
    if ort.__version__ != '1.23.2' or pillow_version != '12.0.0':
        raise ValueError('Use the pinned verification dependencies, not an unrecorded runtime')
    for font in manifest['smokeFonts']:
        path = cache / font['name']
        content = path.read_bytes() if path.exists() else github_blob(font['gitBlob'])
        path.write_bytes(verified(content, font['bytes'], font['sha256']))
    font_license = github_blob(manifest['smokeFontLicense']['gitBlob'])
    if b'SIL OPEN FONT LICENSE Version 1.1' not in font_license:
        raise ValueError('Missing font license')
    (cache / 'FONT-OFL.txt').write_bytes(font_license)
    options = ort.SessionOptions()
    options.intra_op_num_threads = 2
    options.inter_op_num_threads = 1
    options.execution_mode = ort.ExecutionMode.ORT_SEQUENTIAL
    start = time.perf_counter_ns()
    session = ort.InferenceSession(str(model_path), options, providers=['CPUExecutionProvider'])
    load_ms = (time.perf_counter_ns() - start) / 1e6
    chars = ['blank'] + session.get_modelmeta().custom_metadata_map['character'].splitlines() + [' ']
    if len(chars) != 18710 or session.get_inputs()[0].name != 'x':
        raise ValueError('Unexpected model signature/character dictionary')
    fixtures = [('Skip ad', 'SC'), ('跳过广告', 'SC'), ('スキップ', 'JP'),
                ('Install', 'SC'), ('领取奖励', 'SC')]
    cases = []
    for expected, language in fixtures:
        font = ImageFont.truetype(str(cache / ('NotoSans' + language + '.ttf')), 32)
        box = font.getbbox(expected)
        image = Image.new('RGB', (box[2] - box[0] + 16, 48), 'white')
        ImageDraw.Draw(image).text((8, 0), expected, font=font, fill='black')
        tensor = np.zeros((1, 3, 48, max(320, image.width)), np.float32)
        tensor[0, :, :, :image.width] = np.asarray(image)[:, :, ::-1].astype(np.float32).transpose(2, 0, 1) / 127.5 - 1
        wall, cpu = [], []
        cold_ms = None
        decoded = ''
        score = 0
        for iteration in range(11):
            wall_start, cpu_start = time.perf_counter_ns(), time.process_time_ns()
            output = session.run(None, {'x': tensor})[0]
            elapsed_wall = (time.perf_counter_ns() - wall_start) / 1e6
            elapsed_cpu = (time.process_time_ns() - cpu_start) / 1e6
            if output.shape != (1, 40, 18710) or not np.isfinite(output).all():
                raise ValueError('Unexpected/nonfinite inference output')
            indexes, probs = output[0].argmax(axis=-1), output[0].max(axis=-1)
            previous, result, confidence = -1, [], []
            for index, probability in zip(indexes, probs):
                if index != 0 and index != previous:
                    result.append(chars[index])
                    confidence.append(float(probability))
                previous = index
            decoded, score = ''.join(result), statistics.mean(confidence) if confidence else 0
            if decoded != expected:
                raise AssertionError('Synthetic OCR fixture mismatch: ' + repr(expected) + ' != ' + repr(decoded))
            if iteration == 0:
                cold_ms = elapsed_wall
            else:
                wall.append(elapsed_wall)
                cpu.append(elapsed_cpu)
        cases.append({'fixture': expected, 'recognized': decoded, 'meanCtcConfidence': score,
                      'firstRunWallMs': cold_ms, 'measuredRuns': len(wall),
                      'wallP50Ms': percentile(wall, .5), 'wallP95Ms': percentile(wall, .95),
                      'processCpuP50Ms': percentile(cpu, .5), 'processCpuP95Ms': percentile(cpu, .95)})
    # Real runtime must reject malformed rank/channel input; never treat an error as a successful match.
    malformed_refused = False
    try:
        session.run(None, {'x': np.zeros((1, 1, 48, 320), np.float32)})
    except ort.capi.onnxruntime_pybind11_state.InvalidArgument:
        malformed_refused = True
    if not malformed_refused:
        raise AssertionError('Malformed input unexpectedly accepted')
    return {'environment': 'sandbox Linux CPU, not Android or phone power', 'onnxruntime': ort.__version__,
            'pillow': pillow_version, 'providers': session.get_providers(), 'intraOpThreads': 2,
            'interOpThreads': 1, 'sequential': True, 'sessionLoadWallMs': load_ms,
            'malformedInputRefused': malformed_refused, 'cases': cases,
            'warning': 'Synthetic execution/preprocessing smoke only; no ad-skip, Android latency or power claim'}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--smoke', action='store_true')
    parser.add_argument('--cache', type=Path, default=ROOT / '.cache/model-verification')
    args = parser.parse_args()
    manifest = json.loads((ROOT / 'models/recognition-candidate.json').read_text())
    dist, model = manifest['distribution'], manifest['model']
    args.cache.mkdir(parents=True, exist_ok=True)
    wheel = args.cache / dist['wheel']
    data = wheel.read_bytes() if wheel.exists() else fetch(dist['url'], dist['bytes'])
    verified(data, dist['bytes'], dist['sha256'])
    wheel.write_bytes(data)
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        weights = verified(archive.read(model['member']), model['bytes'], model['sha256'])
        notice = archive.read(model['weightLicenseEvidence'])
        license_text = archive.read(model['licenseMember'])
        if hashlib.sha256(notice).hexdigest() != model['weightLicenseEvidenceSha256']:
            raise ValueError('Weight-specific notice mismatch')
        if hashlib.sha256(license_text).hexdigest() != model['licenseSha256']:
            raise ValueError('License text mismatch')
        if model['sha256'].encode() not in notice or b'Apache-2.0' not in notice:
            raise ValueError('Weight not explicitly covered by the verified notice')
    path = args.cache / Path(model['member']).name
    path.write_bytes(weights)
    (args.cache / 'MODEL_LICENSES.md').write_bytes(notice)
    (args.cache / 'LICENSE-RapidOCR').write_bytes(license_text)
    # A corruption check exercises fail-closed validation without keeping corrupt artifacts.
    for corrupted in (weights[:-1], bytes([weights[0] ^ 1]) + weights[1:]):
        try:
            verified(corrupted, model['bytes'], model['sha256'])
        except ValueError:
            pass
        else:
            raise AssertionError('Corrupt artifact accepted')
    report = {'schema': 1, 'status': 'desktop-candidate-only',
              'verificationScriptSha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
              'manifestSha256': hashlib.sha256((ROOT / 'models/recognition-candidate.json').read_bytes()).hexdigest(),
              'wheelSha256': dist['sha256'],
              'modelSha256': model['sha256'], 'modelBytes': model['bytes'], 'weightLicense': model['license'],
              'weightNoticeSha256': model['weightLicenseEvidenceSha256'],
              'artifactIntegrityPassed': True, 'corruptArtifactRefused': True,
              'androidIntegrated': False, 'adSpecificDatasetVerified': False, 'physicalDeviceAccepted': False}
    if args.smoke:
        report['smoke'] = smoke(path, args.cache, manifest)
    report_path = args.cache / 'verification-report.json'
    report_path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    print(json.dumps(report, ensure_ascii=False, indent=2))
    print('Saved developer-only evidence:', report_path)


if __name__ == '__main__':
    main()
