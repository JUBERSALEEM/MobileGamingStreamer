#!/usr/bin/env python3
"""Checks that the broad runner delegates to the full Gradle source graph."""
from pathlib import Path
import os
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
RUN = ROOT / "tools/jvm-harness/run.sh"


class BroadHarnessConfiguration(unittest.TestCase):
    def test_missing_explicit_gradle_fails_before_running_tasks(self):
        with tempfile.TemporaryDirectory() as tools:
            missing = str(Path(tools) / "not-installed-gradle")
            result = subprocess.run(["bash", str(RUN)], cwd=tools,
                env={**os.environ, "MGS_GRADLE_EXECUTABLE": missing},
                text=True, capture_output=True)
        self.assertEqual(2, result.returncode)
        self.assertIn("Gradle executable is not runnable", result.stderr)
        self.assertIn("No checks executed", result.stderr)
        self.assertNotIn(":app:testDebugUnitTest", result.stdout)

    def test_wrong_gradle_version_fails_before_project_tasks(self):
        with tempfile.TemporaryDirectory() as temp:
            gradle = Path(temp) / "gradle"
            gradle.write_text(
                "#!/bin/sh\n"
                "if [ \"$1\" = \"--version\" ]; then echo 'Gradle 9.0'; exit 0; fi\n"
                "echo 'project tasks must not run' >&2; exit 88\n",
                encoding="utf-8",
            )
            gradle.chmod(0o755)
            result = subprocess.run(["bash", str(RUN)], cwd=temp,
                env={**os.environ, "MGS_GRADLE_EXECUTABLE": str(gradle)},
                text=True, capture_output=True)
        self.assertEqual(2, result.returncode)
        self.assertIn("Gradle 8.13 is required (found 9.0)", result.stderr)
        self.assertNotIn("project tasks must not run", result.stderr)
        self.assertIn("No checks executed", result.stderr)

    def test_runner_uses_real_gradle_source_sets_and_all_test_modules(self):
        source = RUN.read_text(encoding="utf-8")
        for task in (
            ":scene-engine:compileDebugKotlin",
            ":rootencoder-encoder:compileDebugKotlin",
            ":rootencoder-library:compileDebugKotlin",
            ":rtmp-transport:compileDebugKotlin",
            ":app:compileDebugKotlin",
            ":app:compileDebugAndroidTestKotlin",
            ":scene-engine:compileDebugAndroidTestKotlin",
            ":app:testDebugUnitTest",
            ":scene-engine:testDebugUnitTest",
            ":rtmp-transport:testDebugUnitTest",
        ):
            self.assertIn(task, source)
        self.assertIn("--continue", source)
        self.assertIn("--rerun-tasks", source)
        self.assertIn("report_gradle_test_results.py", source)
        self.assertIn("GRADLE_STATUS=${PIPESTATUS[0]}", source)
        self.assertNotIn("kotlinc", source)
        self.assertNotIn("find app/src/main", source)
        self.assertNotIn("stubs/*.kt", source)
        self.assertEqual(0, subprocess.run(["bash", "-n", str(RUN)]).returncode)

    def test_direct_lifecycle_stub_is_not_part_of_broad_runner(self):
        source = RUN.read_text(encoding="utf-8")
        self.assertNotIn("OverlayDirectLifecycleStub", source)
        production = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/direct/DirectLifecycle.kt"
        stub = ROOT / "tools/jvm-harness/stubs/OverlayDirectLifecycleStub.kt"
        self.assertTrue(production.is_file())
        self.assertTrue(stub.is_file())  # Still used by the separate source-contract fixture.


if __name__ == "__main__":
    unittest.main()
