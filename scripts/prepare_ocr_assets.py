#!/usr/bin/env python3
"""Build-time only: stage the exact reviewed recognition weight and its licenses. No app download.
Generated assets stay in app/build; the large wheel/model never enters the source repository.
"""
import argparse
import hashlib
import io
import json
from pathlib import Path
import zipfile
from verify_recognition_model import ROOT, verified, fetch


def stage(wheel, manifest, output):
    dist, model = manifest['distribution'], manifest['model']
    verified(wheel, dist['bytes'], dist['sha256'])
    with zipfile.ZipFile(io.BytesIO(wheel)) as archive:
        weights = verified(archive.read(model['member']), model['bytes'], model['sha256'])
        notice, license_text = archive.read(model['weightLicenseEvidence']), archive.read(model['licenseMember'])
    if hashlib.sha256(notice).hexdigest() != model['weightLicenseEvidenceSha256']:
        raise ValueError('Weight notice identity mismatch')
    if hashlib.sha256(license_text).hexdigest() != model['licenseSha256']:
        raise ValueError('Model license identity mismatch')
    if model['sha256'].encode() not in notice or b'Apache-2.0' not in notice:
        raise ValueError('Model is not covered by the reviewed weight notice')
    # Validate all inputs before publishing any asset. Gradle reruns on script/manifest changes.
    output.mkdir(parents=True, exist_ok=True)
    (output / 'ocr').mkdir(exist_ok=True)
    for name, content in {'ocr/recognition.onnx': weights, 'OCR-MODEL-LICENSES.md': notice,
                          'OCR-Apache-2.0.txt': license_text}.items():
        path = output / name
        temporary = path.with_suffix(path.suffix + '.tmp')
        temporary.write_bytes(content)
        temporary.replace(path)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    manifest = json.loads((ROOT / 'models/recognition-candidate.json').read_text())
    dist = manifest['distribution']
    cache = ROOT / '.cache/model-verification'
    cache.mkdir(parents=True, exist_ok=True)
    path = cache / dist['wheel']
    wheel = path.read_bytes() if path.exists() else fetch(dist['url'], dist['bytes'])
    verified(wheel, dist['bytes'], dist['sha256'])
    path.write_bytes(wheel)
    stage(wheel, manifest, args.output)
    print('Prepared pinned offline OCR asset and weight-specific notices (no inference or acceptance claim)')


if __name__ == '__main__':
    main()
