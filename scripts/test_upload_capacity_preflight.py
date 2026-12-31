#!/usr/bin/env python3
"""Source-boundary checks for the bounded, privacy-conscious AUTO upload preflight."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/MainActivity.kt").read_text()
PROBE = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/StartupUploadCapacityProbe.kt").read_text()
POLICY = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/StartupUploadCapacity.kt").read_text()
NETWORK = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/StartupNetworkEvidence.kt").read_text()
SELECTOR = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/StreamingProfileSelector.kt").read_text()
UI = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/StartupPipelineDialog.kt").read_text()
PRIVACY = (ROOT / "docs/privacy-policy.html").read_text()


class UploadCapacityPreflightWiring(unittest.TestCase):
    def test_probe_is_pinned_to_https_test_host_on_validated_default_route_including_metered(self):
        self.assertIn('"https://speed.cloudflare.com/__up"', PROBE)
        self.assertIn("network.openConnection(URL(UPLOAD_ENDPOINT))", PROBE)
        self.assertIn("NetworkCapabilities.NET_CAPABILITY_VALIDATED", PROBE)
        self.assertIn("val eligible: Boolean get() = internet && validated && !captive", PROBE)
        self.assertIn("including metered connections", PROBE)
        # NOT_METERED participates in generation/fingerprint evidence, but must not be an eligibility gate.
        self.assertIn("NetworkCapabilities.NET_CAPABILITY_NOT_METERED", PROBE)
        self.assertNotIn("!manager.isActiveNetworkMetered", PROBE)
        self.assertNotIn("&& notMetered", PROBE)
        self.assertIn("instanceFollowRedirects = false", PROBE)
        self.assertIn("network.openConnection", PROBE)

    def test_request_bytes_time_and_response_are_bounded(self):
        self.assertIn("SAMPLE_COUNT = 2", POLICY)
        self.assertIn("BYTES_PER_SAMPLE = 128 * 1024", POLICY)
        self.assertIn("MAX_TOTAL_BYTES = SAMPLE_COUNT * BYTES_PER_SAMPLE", POLICY)
        self.assertIn("setFixedLengthStreamingMode(StartupUploadCapacityPolicy.BYTES_PER_SAMPLE)", PROBE)
        self.assertIn("CONNECT_TIMEOUT_MS = 2_000", PROBE)
        self.assertIn("READ_TIMEOUT_MS = 2_000", PROBE)
        self.assertIn("REQUEST_TIMEOUT_MS = 3_000L", PROBE)
        self.assertIn("failure is SocketTimeoutException", PROBE)
        self.assertIn("UploadAttempt.TimedOut(bytesSent)", PROBE)
        self.assertIn("response !in 200..299", PROBE)
        self.assertIn("ByteArray(256)", PROBE)
        self.assertIn("bytesSent.addAndGet(count)", PROBE)
        self.assertIn("completedSamples.incrementAndGet()", PROBE)
        self.assertIn("bytesSent = progress.bytesSent", MAIN)
        self.assertIn("sampleCount = progress.completedSamples", MAIN)

    def test_only_android_validated_default_network_is_eligible_not_bandwidth_hints(self):
        snapshot = MAIN.split("private fun startupNetworkSnapshot()", 1)[1].split("private fun startupTransport", 1)[0]
        self.assertIn("StartupNetworkEvidence.State.VALIDATED", snapshot)
        self.assertIn("val usableIdentity = identity.takeIf { state == StartupNetworkEvidence.State.VALIDATED }", snapshot)
        self.assertIn("val state = if (!stillActive || capabilities == null) StartupNetworkEvidence.State.UNKNOWN", snapshot)
        self.assertNotIn("&& notMetered", snapshot)
        self.assertIn("network.uploadIdentity, network.generation", MAIN)
        self.assertIn("conservativeWhenUploadUnknown = true", MAIN)
        self.assertIn("priorAge in 0..", MAIN)
        self.assertIn("Do not repeat a small test merely because the user reopened the", MAIN)
        self.assertIn("registerDefaultNetworkCallback", MAIN)
        self.assertIn("StartupNetworkGenerationTracker", MAIN)
        self.assertIn("currentNetworkGeneration = { startupNetworkGenerationTracker.currentGeneration() }", MAIN)
        probe_start = MAIN.split("private fun startStartupUploadPreflight()", 1)[1].split("private fun cancelStartupUploadPreflight(", 1)[0]
        self.assertIn("if (startupNetworkCallback == null)", probe_start)
        self.assertIn("Without the default-network callback", probe_start)
        self.assertNotIn("linkUpstreamBandwidthKbps", MAIN)
        self.assertNotIn("downstreamBandwidthKbps", MAIN)

    def test_generation_and_network_identity_fence_measurement_and_review(self):
        self.assertIn("networkGeneration: Long?", POLICY)
        self.assertIn("currentNetworkGeneration: Long?", POLICY)
        self.assertIn("value.networkGeneration != activeNetworkGeneration", POLICY)
        self.assertIn("capabilityIdentityExpected != identity", NETWORK)
        self.assertIn("onCapabilitiesChanged", MAIN)
        self.assertIn("uploadEvidenceNetworkGeneration = uploadEvidence?.networkGeneration", MAIN)
        self.assertIn("currentNetworkGeneration = network.generation", MAIN)
        review = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/StartupReviewTransaction.kt").read_text()
        self.assertIn("Volatile device/network/evidence readings", review)
        self.assertNotIn("field(inputs.currentNetworkGeneration.toString())", review)

    def test_automatic_review_waits_for_preflight_and_unknown_stays_explicit(self):
        self.assertIn('startupUploadProbeState = "CHECKING"', MAIN)
        guide_next = MAIN.split("StartupGuide.next(startupStage, streamingMode) != null", 1)[1].split("onBackStartupGuide", 1)[0]
        self.assertIn('if (next == "OUTPUT") {', guide_next)
        self.assertIn('if (streamingMode == StreamingMode.AUTO) startStartupUploadPreflight()', guide_next)
        probe_start = MAIN.split("private fun startStartupUploadPreflight()", 1)[1].split("private fun cancelStartupUploadPreflight(", 1)[0]
        self.assertIn("streamingMode != StreamingMode.AUTO", probe_start)
        self.assertIn("Review remains unavailable until both checks finish", MAIN)
        self.assertIn("StartupUploadCapacityPolicy.describe(", MAIN)
        self.assertIn("not a measurement or guarantee", POLICY)
        self.assertIn("destination-specific or sustained capacity", POLICY)
        self.assertIn("Smart Auto may send at most 256 KiB", UI)
        self.assertIn("when you continue through the GO LIVE startup guide", UI)
        self.assertIn("Cloudflare receives the request and your IP address", UI)
        self.assertIn("kept in memory for up to 30 seconds", UI)
        self.assertIn("If capacity is UNKNOWN", UI)
        self.assertIn("may count these bytes or charge", POLICY)
        self.assertIn("256 KiB per check", POLICY)
        self.assertIn("network-changed check keeps capacity UNKNOWN", UI)
        self.assertIn("Each later check may send another bounded sample", UI)

    def test_measured_budget_is_aggregate_and_audio_is_reserved_before_splitting(self):
        selector = SELECTOR.split("fun selectAll(", 1)[1].split("private fun commonAutomaticProfile", 1)[0]
        self.assertIn("estimatedUploadBps.toLong() * 3L / 4_000L", selector)
        self.assertIn("requests.sumOf { it.profile.audioBitrateKbps", selector)
        self.assertIn("/ requests.size", selector)
        self.assertIn("aggregate session budget", SELECTOR)

    def test_privacy_disclosure_names_data_amount_recipient_metered_cost_and_limitations(self):
        for text in ("two 128 KiB blocks", "256 KiB total", "Cloudflare", "IP address",
                     "does not send a stream key", "metered mobile data",
                     "may count these bytes toward a data allowance or charge", "receiver playback is not checked"):
            self.assertIn(text, PRIVACY)
        self.assertIn("including metered mobile data", UI)
        self.assertIn("may count these bytes or charge for them", UI)
        self.assertIn("network-changed check leaves capacity UNKNOWN", PRIVACY)
        self.assertIn("Each later check", PRIVACY)


if __name__ == "__main__":
    unittest.main()
