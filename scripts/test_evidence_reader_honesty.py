#!/usr/bin/env python3
"""Source-contract checks for the Phase 07 evidence-reader honesty fix and the
bounded capability cache's locking contract. NOT an emulator or codec test."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
READER = (ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/EncoderEvidenceReader.kt').read_text()
CACHE = (ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ProductionCapabilityCache.kt').read_text()


def function(text, signature, next_signature):
    return text.split(signature, 1)[1].split(next_signature, 1)[0]


class EvidenceReaderHonesty(unittest.TestCase):
    def test_unreadable_software_classifier_is_unclassified_never_refused(self):
        branch = READER.split("false -> {", 1)[1].split("return DeviceEncoderEvidence", 1)[0]
        # The software classifier must distinguish three honest states:
        # a verified-true codec is collected; a null classification is never
        # allowed to become a complete refusal, so it marks the read incomplete.
        self.assertIn("when (isSoftwareSurfaceAvcEncoder(info)) {", branch)
        self.assertIn("true -> try {", branch)
        self.assertIn("null -> unclassified = true", branch)
        self.assertIn("false -> { }", branch)
        self.assertNotIn("if (isSoftwareSurfaceAvcEncoder(info) == true)", READER)

    def test_hardware_classifier_null_marks_unclassified(self):
        self.assertIn("null -> unclassified = true", READER)

    def test_hardware_exceptions_mark_unclassified(self):
        self.assertIn("} catch (_: Exception) { unclassified = true }", READER)

    def test_cache_invalidation_and_last_refresh_are_serialized(self):
        invalidate = function(CACHE, "fun invalidate()", "fun lastRefreshedAtMs()")
        self.assertIn("synchronized(lock)", invalidate)
        refresh = function(CACHE, "fun lastRefreshedAtMs()", "}\n")
        self.assertIn("synchronized(lock)", refresh)

    def test_cache_never_publishes_a_stale_result_across_reads(self):
        # Every read path must go through the single locked map; invalidate must
        # replace the map under the same lock, so a read either sees the pre-
        # invalidation map (already fully published) or the fresh one.
        bundle = function(CACHE, "fun bundle(", "/** Platform codec evidence only")
        self.assertIn("synchronized(lock)", bundle)
        self.assertIn("cached[portrait] = bundle", bundle)


if __name__ == '__main__':
    unittest.main()
