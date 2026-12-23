#!/usr/bin/env python3
"""Regression tests for Phase 05 CI/build-system reliability fixes."""
from pathlib import Path
import io
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
import precache_robolectric_sdks as precache  # noqa: E402


class CiReliabilityFixes(unittest.TestCase):
    def test_precache_discovers_sdk_34_and_35_and_covers_them(self):
        levels = precache.required_sdks(ROOT)
        self.assertEqual({34, 35}, levels)
        self.assertTrue(levels.issubset(precache.SDK_VERSIONS))
        self.assertEqual("14-robolectric-10818077-i7", precache.SDK_VERSIONS[34])
        self.assertEqual("15-robolectric-13954326-i7", precache.SDK_VERSIONS[35])

    def test_precache_fails_loudly_on_unknown_sdk(self):
        original = precache.required_sdks
        precache.required_sdks = lambda root: {99}
        try:
            with tempfile.TemporaryDirectory() as m2:
                buf = io.StringIO()
                with redirect_stdout(buf), redirect_stderr(buf):
                    code = precache.main(["--m2", m2])
                self.assertEqual(1, code)
                self.assertIn("no verified preinstrumented artifact mapping", buf.getvalue())
        finally:
            precache.required_sdks = original

    def test_precache_rejects_corrupt_jar_and_never_leaves_partial_cache(self):
        original_required = precache.required_sdks
        original_download = precache.download
        precache.required_sdks = lambda root: {34}
        try:
            with tempfile.TemporaryDirectory() as m2:
                def fake_download(url, destination):
                    destination.parent.mkdir(parents=True, exist_ok=True)
                    destination.write_bytes(b"not a zip")
                precache.download = fake_download
                buf = io.StringIO()
                with redirect_stdout(buf), redirect_stderr(buf):
                    code = precache.main(["--m2", m2])
                self.assertEqual(1, code)
                self.assertIn("not a valid ZIP", buf.getvalue())
                jar = Path(m2) / ("org/robolectric/android-all-instrumented/"
                                  "14-robolectric-10818077-i7/"
                                  "android-all-instrumented-14-robolectric-10818077-i7.jar")
                # Corrupt file is not accepted as a valid cache hit.
                self.assertFalse(precache.is_valid_jar(jar))
        finally:
            precache.required_sdks = original_required
            precache.download = original_download

    def test_audio_learning_harness_discovers_coroutines_without_silent_skip(self):
        script = (ROOT / "scripts/test_audio_learning_context.py").read_text()
        self.assertIn("run_kotlin_kernel/jars", script)
        self.assertIn("kotlin_dist/package/lib/kotlinx-coroutines-core-jvm.jar", script)
        self.assertIn("Missing kotlinx-coroutines-core-jvm.jar", script)
        self.assertNotIn("extra_runtime = [str(coroutines)] if coroutines.is_file() else []", script)

    def test_publishing_paths_verify_published_asset_bytes(self):
        build = (ROOT / ".github/workflows/android-build.yml").read_text()
        self.assertGreaterEqual(build.count("gh release download"), 2)
        self.assertIn("Published APK asset differs from the verified build", build)
        self.assertIn("Attached release APK differs from the verified build", build)
        publish = (ROOT / ".github/workflows/android-prerelease-publish.yml").read_text()
        self.assertIn("DOWNLOADED_SHA256", publish)


if __name__ == "__main__":
    unittest.main()
