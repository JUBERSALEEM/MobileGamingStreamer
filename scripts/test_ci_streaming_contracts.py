#!/usr/bin/env python3
"""Locally check mandatory streaming CI entrypoints and failure propagation.
Does not validate a GitHub Actions execution or Android build.
"""
from pathlib import Path
from unittest import TestCase, main
from unittest.mock import patch
from tempfile import TemporaryDirectory
import contextlib
import importlib.util
import io
from types import SimpleNamespace

ROOT = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location('streaming_contracts', ROOT / 'scripts/verify_streaming_wiring.py')
runner = importlib.util.module_from_spec(spec)
spec.loader.exec_module(runner)

class CiStreamingContracts(TestCase):
    def test_every_declared_wiring_script_exists_and_is_unique(self):
        self.assertEqual(len(runner.SCRIPTS), len(set(runner.SCRIPTS)))
        self.assertGreaterEqual(len(runner.SCRIPTS), 7)
        for name in runner.SCRIPTS:
            self.assertTrue((ROOT / 'scripts' / name).is_file(), name)

    def test_failure_is_not_hidden_and_remaining_tests_still_run(self):
        with TemporaryDirectory() as temp:
            root = Path(temp); (root / 'scripts').mkdir()
            for name in ['a.py', 'b.py']: (root / 'scripts' / name).touch()
            calls = []
            def run(args, **kwargs):
                calls.append(Path(args[1]).name)
                return SimpleNamespace(returncode=1 if calls[-1] == 'a.py' else 0)
            with patch.object(runner, 'ROOT', root), patch.object(runner, 'SCRIPTS', ('a.py', 'b.py', 'missing.py')), \
                 patch.object(runner.subprocess, 'run', side_effect=run), contextlib.redirect_stdout(io.StringIO()), \
                 contextlib.redirect_stderr(io.StringIO()):
                self.assertEqual(1, runner.main())
            self.assertEqual(['a.py', 'b.py'], calls)

    def test_existing_workflows_reference_streaming_guards_and_gradle_tests(self):
        android = (ROOT / '.github/workflows/android-build.yml').read_text()
        candidate = (ROOT / '.github/workflows/performance-candidate.yml').read_text()
        release = (ROOT / '.github/workflows/release-verification.yml').read_text()
        self.assertEqual(2, android.count('python3 scripts/verify_streaming_wiring.py'))
        self.assertIn('python3 scripts/verify_streaming_wiring.py', candidate)
        self.assertIn('python3 scripts/verify_streaming_wiring.py', release)
        verify = android.split('  scene-verification:', 1)[1]
        harness = (ROOT / 'tools/jvm-harness/run.sh').read_text()
        self.assertIn('bash tools/jvm-harness/run.sh', verify)
        self.assertIn(':rtmp-transport:testDebugUnitTest', harness)
        self.assertIn('report_gradle_test_results.py', harness)
        self.assertIn('check_test_results.py rtmp-transport/build/test-results/testDebugUnitTest', android)

    def test_emulator_skip_is_independent_of_release_build_gates(self):
        android = (ROOT / '.github/workflows/android-build.yml').read_text()
        skip_input = android.split('      skip_emulator:', 1)[1].split('      release_verification_only:', 1)[0]
        self.assertIn('default: false', skip_input)
        self.assertIn('type: boolean', skip_input)
        release_header = android.split('  release-build:', 1)[1].split('    steps:', 1)[0]
        self.assertIn('inputs.apk_only != true && inputs.verify_only != true && inputs.release_verification_only != true', release_header)
        self.assertNotIn('skip_emulator', release_header)
        emulator = android.split('  install-verify:', 1)[1].split('  scene-verification:', 1)[0]
        self.assertIn('needs: release-build', emulator)
        self.assertIn('github.event_name == \'workflow_dispatch\' && inputs.skip_emulator != true', emulator)
        self.assertNotIn('continue-on-error', emulator)

if __name__ == '__main__': main()
