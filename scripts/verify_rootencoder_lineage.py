#!/usr/bin/env python3
"""Verify pinned RootEncoder encoder/library source and lineage-boundary adaptation hashes."""
from pathlib import Path
import hashlib
import json

root = Path(__file__).resolve().parents[1]
for mod_name in ('rootencoder-encoder', 'rootencoder-library'):
    module = root / mod_name
    manifest = json.loads((module / 'upstream-manifest.json').read_text())
    exact = adapted = 0
    for item in manifest['files']:
        path = module / 'src/main/java' / item['path']
        actual = hashlib.sha256(path.read_bytes()).hexdigest()
        if actual != item['localSha256']:
            raise SystemExit(f'{mod_name} source integrity mismatch: {item["path"]}')
        if actual == item['upstreamSha256']:
            exact += 1
        else:
            adapted += 1
    print(f'{mod_name} {manifest["tag"]} at {manifest["commit"]}: {exact} exact + {adapted} adaptations verified.')
