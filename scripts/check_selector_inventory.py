#!/usr/bin/env python3
"""Offline provenance integrity, not a substitute for reviewing upstream or GPL compliance."""
import hashlib
import json
from pathlib import Path

root = Path('selector')
meta = json.loads((root / 'upstream.json').read_text())
assert meta['repository'] == 'https://github.com/gkd-kit/gkd'
assert meta['commit'] == '301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d'
assert meta['license'] == 'GPL-3.0'
paths = set()
for entry in meta['files']:
    path = Path(entry['localPath'])
    assert path not in paths, f'Duplicate source: {path}'
    paths.add(path)
    assert path.is_file() and str(path).startswith('selector/src/'), path
    assert hashlib.sha256(path.read_bytes()).hexdigest() == entry['localSha256'], f'Update adaptation inventory: {path}'
    assert len(entry['sha256']) == 64 and entry['upstreamPath'].startswith('gkd-selector/src/')
local = set((root / 'src/main/kotlin/li/gkd').rglob('*.kt')) | set((root / 'src/test/kotlin/li/gkd').rglob('*.kt'))
assert local - paths == {Path('selector/src/main/kotlin/li/gkd/selector/property/RegexCompiler.jvm.kt')}, local - paths
assert Path('LICENSE').read_bytes() == Path('licenses/GKD-GPL-3.0.txt').read_bytes()
print(f'PASS: {len(paths)} pinned GKD source/test files, local adaptation hashes and GPL license copy')
