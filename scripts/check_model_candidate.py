#!/usr/bin/env python3
"""Offline developer verifier tests; no weights/download/inference or Android acceptance."""
import hashlib
import importlib.util
import json
from pathlib import Path
from unittest.mock import patch
import base64
import subprocess

root=Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('verify_recognition_model',root/'scripts/verify_recognition_model.py')
module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
content=b'local-public-fixture';sha=hashlib.sha256(content).hexdigest()
assert module.verified(content,len(content),sha)==content
for data,size,digest in ((content[:-1],len(content),sha), (bytes([content[0]^1])+content[1:],len(content),sha),
                         (content,len(content),'0'*64)):
    try:module.verified(data,size,digest)
    except ValueError:pass
    else:raise AssertionError('Model verifier accepted malformed identity')
for quantile,expected in ((.5,2),(.95,4),(1,4)):
    assert module.percentile([4,1,3,2],quantile)==expected
for sha in ('bad','0'*39,'/'*40):
    with patch.object(module.subprocess,'run',side_effect=AssertionError('Invalid blob reached gh')):
        try:module.github_blob(sha)
        except ValueError:pass
        else:raise AssertionError('Malformed Git object accepted')
blob_sha=hashlib.sha1(b'blob '+str(len(content)).encode()+b'\0'+content).hexdigest()
blob={'sha':blob_sha,'encoding':'base64','content':base64.b64encode(content).decode()}
with patch.object(module.subprocess,'run',return_value=subprocess.CompletedProcess([],0,json.dumps(blob),'')):
    assert module.github_blob(blob_sha)==content
blob['content']=base64.b64encode(b'corrupt').decode()
with patch.object(module.subprocess,'run',return_value=subprocess.CompletedProcess([],0,json.dumps(blob),'')):
    try:module.github_blob(blob_sha)
    except ValueError:pass
    else:raise AssertionError('Corrupt Git blob accepted')
manifest=json.loads((root/'models/recognition-candidate.json').read_text())
assert manifest['schema']==1 and manifest['model']['license']=='Apache-2.0'
assert manifest['distribution']['url'].startswith('https://files.pythonhosted.org/packages/')
for sha in (manifest['distribution']['sha256'],manifest['model']['sha256'],manifest['model']['weightLicenseEvidenceSha256'],manifest['model']['licenseSha256']):
    assert len(sha)==64 and all(c in '0123456789abcdef' for c in sha)
assert '.cache/' in (root/'.gitignore').read_text()
print('PASS: offline model integrity/bit-flip/length/Git identity/percentile tests; no model or Android execution')
