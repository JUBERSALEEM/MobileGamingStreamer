#!/usr/bin/env python3
"""Verify pinned RTMP source/adaptation hashes without network or relaxed dependencies."""
from pathlib import Path
import hashlib
import json

root = Path(__file__).resolve().parents[1]
module = root / 'rtmp-transport'
manifest = json.loads((module / 'upstream-manifest.json').read_text())
exact = adapted = 0
for item in manifest['files']:
    path = module / 'src/main/java' / item['path']
    actual = hashlib.sha256(path.read_bytes()).hexdigest()
    if actual != item['localSha256']:
        raise SystemExit(f'RTMP source integrity mismatch: {item["path"]}')
    if actual == item['upstreamSha256']:
        exact += 1
    else:
        adapted += 1
print(f'RTMP {manifest["tag"]} at {manifest["commit"]}: {exact} exact + {adapted} adaptations verified; application health helper is separately tested.')
