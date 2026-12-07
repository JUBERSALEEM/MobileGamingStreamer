#!/usr/bin/env python3
"""Run required streaming source-wiring contracts in CI and locally.

These checks do not substitute for Android builds, JVM tests, device or receiver
verification. Every listed script runs even after a failure; any failure is fatal.
"""
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
SCRIPTS = (
    'test_asi_product_wiring.py',
    'test_asi_safety_wiring.py',
    'test_capture_recovery_wiring.py',
    'test_media_lineage_fanout_wiring.py',
    'test_shared_media_evidence_wiring.py',
    'test_shared_audio_evidence_wiring.py',
    'test_overlay_capture_wiring.py',
    'test_consolidated_streaming_wiring.py',
    'test_ci_streaming_contracts.py',
)

def main():
    failed = []
    for name in SCRIPTS:
        print(f'\n=== {name} ===', flush=True)
        path = ROOT / 'scripts' / name
        if not path.is_file():
            print(f'Missing required test: {path}', file=sys.stderr, flush=True)
            failed.append(name)
            continue
        result = subprocess.run([sys.executable, str(path)], cwd=ROOT, check=False)
        if result.returncode:
            failed.append(name)
    if failed:
        print('FAILED required streaming wiring: ' + ', '.join(failed), file=sys.stderr)
        return 1
    print(f'All {len(SCRIPTS)} required streaming wiring entrypoints passed.')
    return 0

if __name__ == '__main__':
    sys.exit(main())
