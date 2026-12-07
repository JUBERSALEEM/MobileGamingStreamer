#!/usr/bin/env python3
"""Checks harness preflight only; this does not compile Android sources."""
from pathlib import Path
import os
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
RUN = ROOT / 'tools/jvm-harness/run.sh'

class BroadHarnessConfiguration(unittest.TestCase):
    def test_missing_explicit_tools_fails_before_compile(self):
        with tempfile.TemporaryDirectory() as tools:
            result = subprocess.run(['bash', str(RUN)], cwd=tools,
                env={**os.environ, 'MGS_KOTLIN_TOOLS': tools}, text=True, capture_output=True)
        self.assertEqual(2, result.returncode)
        self.assertIn('Missing local JVM/Kotlin compiler', result.stderr)
        self.assertIn('No checks executed', result.stderr)
        self.assertNotIn('compiling', result.stdout)

    def test_broad_output_is_isolated_from_other_harnesses(self):
        source = RUN.read_text()
        self.assertIn('OUT="$HARNESS_DIR/out/broad"', source)
        self.assertIn('REPO="${1:-$HARNESS_DIR/../..}"', source)
        self.assertIn('DIST="${MGS_KOTLIN_TOOLS:-$REPO/.cache/kotlin-tools}"', source)
        self.assertEqual(0, subprocess.run(['bash', '-n', str(RUN)]).returncode)

if __name__ == '__main__': unittest.main()
