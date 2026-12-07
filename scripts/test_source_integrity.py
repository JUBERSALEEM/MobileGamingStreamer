#!/usr/bin/env python3
"""Keep the same pinned-source gates in the local test sweep and Android CI."""
from pathlib import Path
import subprocess
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]

class SourceIntegrity(unittest.TestCase):
    def test_pinned_sources_and_imports(self):
        for name in ('verify_scene_engine_upstream.py', 'verify_rtmp_transport.py', 'verify_rootencoder_lineage.py', 'check_duplicate_imports.py'):
            with self.subTest(script=name):
                subprocess.run([sys.executable, str(ROOT / 'scripts' / name)], cwd=ROOT, check=True)

if __name__ == '__main__':
    unittest.main()
