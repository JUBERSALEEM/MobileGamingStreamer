#!/usr/bin/env python3
"""Source-boundary checks for the bounded, privacy-conscious AUTO upload preflight."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt").read_text()
PROBE = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/StartupUploadCapacityProbe.kt").read_text()
POLICY = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/StartupUploadCapacity.kt").read_text()
SELECTOR = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/StreamingProfileSelector.kt").read_text()
UI = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/StartupPipelineDialog.kt").read_text()
PRIVACY = (ROOT / "docs/privacy-policy.html").read_text()


class UploadCapacityPreflightWiring(unittest.TestCase):
    def test_probe_is_pinned_to_https_test_host_and_unmetered_validated_network(self):
        self.assertIn('"https://speed.cloudflare.com/__up"', PROBE)
        self.assertIn("network.openConnection(URL(UPLOAD_ENDPOINT))", PROBE)
        self.assertIn("NetworkCapabilities.NET_CAPABILITY_VALIDATED", PROBE)
        self.assertIn("NetworkCapabilities.NET_CAPABILITY_NOT_METERED", PROBE)
        self.assertIn("!manager.isActiveNetworkMetered", PROBE)
        self.assertIn("instanceFollowRedirects = false", PROBE)

    def test_request_bytes_time_and_response_are_bounded(self):
        self.assertIn("SAMPLE_COUNT = 2", POLICY)
        self.assertIn("BYTES_PER_SAMPLE = 128 * 1024", POLICY)
        self.assertIn("MAX_TOTAL_BYTES = SAMPLE_COUNT * BYTES_PER_SAMPLE", POLICY)
        self.assertIn("setFixedLengthStreamingMode(StartupUploadCapacityPolicy.BYTES_PER_SAMPLE)", PROBE)
        self.assertIn("CONNECT_TIMEOUT_MS = 2_000", PROBE)
        self.assertIn("READ_TIMEOUT_MS = 2_000", PROBE)
        self.assertIn("REQUEST_TIMEOUT_MS = 3_000L", PROBE)
        self.assertIn("response !in 200..299", PROBE)
        self.assertIn("ByteArray(256)", PROBE)

    def test_probe_does_not_use_the_default_or_a_metered_network_estimate(self):
        self.assertIn("usableEstimateBps(", MAIN)
        self.assertIn("state == StartupNetworkEvidence.State.VALIDATED && notMetered && metered == false", MAIN)
        conditions = MAIN.split("private fun startupConditions(", 1)[1].split("private fun startStartupUploadPreflight()", 1)[0]
        self.assertIn("estimatedUploadBps = measuredUpload", conditions)
        self.assertIn("network.uploadIdentity", conditions)
        self.assertIn("conservativeWhenUploadUnknown = true", conditions)
        self.assertNotIn("linkUpstreamBandwidthKbps", MAIN)
        self.assertNotIn("downstreamBandwidthKbps", MAIN)
        self.assertIn("priorAge in 0..", MAIN)
        self.assertIn("Do not repeat a small test merely because the user reopened the", MAIN)

    def test_automatic_review_waits_for_preflight_and_shows_unknown_honestly(self):
        self.assertIn('startupUploadProbeState = "CHECKING"', MAIN)
        guide_next = MAIN.split("StartupGuide.next(startupStage, streamingMode) != null", 1)[1].split("onBackStartupGuide", 1)[0]
        self.assertIn('if (next == "OUTPUT") {', guide_next)
        self.assertIn('if (streamingMode == StreamingMode.AUTO) startStartupUploadPreflight()', guide_next)
        probe_start = MAIN.split("private fun startStartupUploadPreflight()", 1)[1].split("private fun cancelStartupUploadPreflight()", 1)[0]
        self.assertIn("streamingMode != StreamingMode.AUTO", probe_start)
        self.assertIn("Review remains unavailable until both checks finish", MAIN)
        self.assertIn("StartupUploadCapacityPolicy.describe(", MAIN)
        self.assertIn("not a measurement or guarantee", POLICY)
        self.assertIn("destination-specific or sustained capacity", POLICY)
        self.assertIn("Smart Auto may send at most 256 KiB", UI)
        self.assertIn("If capacity is UNKNOWN", UI)

    def test_measured_budget_is_aggregate_and_audio_is_reserved_before_splitting(self):
        selector = SELECTOR.split("fun selectAll(", 1)[1].split("private fun commonAutomaticProfile", 1)[0]
        self.assertIn("estimatedUploadBps.toLong() * 3L / 4_000L", selector)
        self.assertIn("requests.sumOf { it.profile.audioBitrateKbps", selector)
        self.assertIn("/ requests.size", selector)
        self.assertIn("aggregate session budget", SELECTOR)

    def test_privacy_disclosure_names_data_amount_and_external_recipient(self):
        for text in ("two 128 KiB blocks", "256 KiB total", "Cloudflare", "IP address",
                     "does not send a stream key", "unmetered network"):
            self.assertIn(text, PRIVACY)


if __name__ == "__main__":
    unittest.main()
