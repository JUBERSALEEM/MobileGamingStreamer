#!/usr/bin/env python3
"""Phase 09 acceptance analyzer regressions — synthetic fixtures + source guards.

Synthetic JSON/log fixtures are NOT physical-device evidence. These tests pin
that the analyzer never claims a device/receiver/thermal/six-hour/16 KB PASS,
rejects unredacted secrets without echoing them, and evaluates the v0.5.82
incident signals conservatively.
"""
import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

import phase09_acceptance as analyzer

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
TEMPLATE = ROOT / 'docs/phase09_device_checklist.template.json'


def synthetic_recording(samples=4, state="LIVE", pss_base=100000.0, pss_step=100.0,
                        thermal=1, reconnects=0, duration_step=30):
    """Build a bounded synthetic PipelineRecording schema-3-like fixture."""
    out = []
    for i in range(samples):
        out.append({
            "elapsedSeconds": i * duration_step,
            "route": "independent",
            "capture": {"state": "ACTIVE", "publishedSilentMs": 0, "generation": 1},
            "stages": [{"stage": "ENCODED_VIDEO", "lane": 0, "events": 300, "eventRate": 60.0,
                        "windowSeconds": 5, "p95Ms": 2.0, "queueMax": 0, "truncated": False}],
            "destinations": [{
                "slot": 0, "state": state, "measuredBitrateBps": 4_000_000,
                "reconnects": reconnects, "selectedWidth": 1080, "selectedHeight": 1920,
                "selectedFps": 60, "selectedVideoKbps": 4000,
                "codecWidth": 1080, "codecHeight": 1920,
                "transport": {"generation": 1, "event": "PACKET_WRITTEN", "videoPackets": 1000,
                              "videoBytes": 100000, "lastFailure": None},
            }],
            "processCpuMs": 1000 + i * 100,
            "pssKb": pss_base + i * pss_step,
            "gcCumulative": {"art.gc.gc-count": 100 + i, "art.gc.gc-time": 200 + i},
            "thermalStatus": thermal,
            "asi": {"measurements": {"groups": {"evidence": [{"backpressured": False}]}}},
            "receiverPlaybackFps": None,
            "wireTransmissionFps": None,
        })
    return {
        "recording": False,
        "header": {"schema": 3, "version": "0.5.82", "versionCode": 93,
                   "package": "com.jubersaleem.mobilegamingstreamer",
                   "deviceModel": "SYNTHETIC_FIXTURE", "androidApi": 35,
                   "installedBaseApkSha256": None, "sampleIntervalSeconds": 30,
                   "maxSeconds": 3600, "stopReason": "user_stopped"},
        "samples": out,
        "events": [{"type": "OUTPUT_STATE_CHANGED", "elapsedMs": 0, "slot": 0, "state": "LIVE"}],
        "eventsDropped": 0,
        "asiDecisionEvents": [],
    }


class Phase09Acceptance(unittest.TestCase):
    def test_analyzer_never_claims_physical_pass(self):
        report = analyzer.analyze([], None, str(TEMPLATE))
        for key in ("physical_device_validation", "receiver_validation",
                    "thermal_endurance_validation", "six_hour_validation",
                    "page_size_16kb_runtime_validation"):
            self.assertEqual("DEVICE PENDING", report[key])
        self.assertNotIn("PASS", report["status"])
        self.assertEqual("DEVICE PENDING", report["device_checklist_status"]["A1_flagship_reference"])
        self.assertEqual("OWNER ACTION REQUIRED", report["device_checklist_status"]["T2_redaction"])

    def test_synthetic_recording_metrics_and_short_duration_honesty(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "synthetic.json"
            path.write_text(json.dumps(synthetic_recording()), encoding="utf-8")
            report = analyzer.analyze([str(path)])
        self.assertEqual("ANALYSIS_COMPLETE / DEVICE_PENDING", report["status"])
        self.assertEqual("CLEAN", report["redaction_scan"])
        rec = report["recordings"][0]
        self.assertEqual("0.5.82", rec["identity"]["appVersion"])
        self.assertEqual("SYNTHETIC_FIXTURE", rec["identity"]["deviceModel"])
        self.assertEqual(90.0, rec["durationSeconds"])
        self.assertEqual(4, rec["sampleCount"])
        self.assertAlmostEqual(1.0, rec["encodedCadence"]["ratioToSelectedFps"])
        self.assertAlmostEqual(300.0 / 100000.0, rec["resources"]["pssGrowthRatio"])
        self.assertEqual("COMPLETE", rec["checks"]["encoded_cadence_ratio"]["status"])
        self.assertEqual("COMPLETE", rec["checks"]["thermal_critical"]["status"])
        # Short measured durations violate the threshold -> FAILED (not a pass);
        # 2h/6h require contiguous evidence beyond the 3600 s export cap -> MISSING.
        self.assertEqual("FAILED", rec["checks"]["duration_30min_smoke"]["status"])
        self.assertEqual("FAILED", rec["checks"]["duration_60min_acceptance"]["status"])
        self.assertEqual("MISSING", rec["checks"]["duration_2h_endurance"]["status"])
        self.assertEqual("MISSING", rec["checks"]["duration_6h_sustained"]["status"])
        self.assertEqual("MISSING", rec["checks"]["receiver_continuity"]["status"])
        self.assertEqual("DEVICE PENDING", rec["checks"]["receiver_continuity"]["physical_device_validation"])

    def test_long_duration_without_contiguous_proof_never_passes(self):
        long_rec = synthetic_recording(samples=121, duration_step=30)
        self.assertGreaterEqual(long_rec["samples"][-1]["elapsedSeconds"], 3600)
        rec = analyzer.summarize_recording(long_rec)
        self.assertEqual("COMPLETE", rec["checks"]["duration_60min_acceptance"]["status"])
        self.assertEqual("MISSING", rec["checks"]["duration_2h_endurance"]["status"])
        self.assertEqual("MISSING", rec["checks"]["duration_6h_sustained"]["status"])
        self.assertEqual("DEVICE PENDING", rec["checks"]["duration_60min_acceptance"]["physical_device_validation"])

    def test_unredacted_secrets_are_rejected_without_echo(self):
        secret = "rtmps://ingest.example.test/live/secretkey987654321"
        with tempfile.TemporaryDirectory() as folder:
            rec_path = Path(folder) / "leaky.json"
            log_path = Path(folder) / "diagnostic.txt"
            data = synthetic_recording()
            data["header"]["sourceIdentity"] = secret
            rec_path.write_text(json.dumps(data), encoding="utf-8")
            log_path.write_text(f"t=874s connection to {secret}\n", encoding="utf-8")
            report = analyzer.analyze([str(rec_path)], str(log_path))
        self.assertEqual("REJECTED_UNREDACTED_INPUT", report["status"])
        self.assertTrue(report["redaction_findings"])
        self.assertNotIn("secretkey987654321", json.dumps(report))
        self.assertNotIn("ingest.example.test", json.dumps(report))

    def test_v0_5_82_incident_signals_do_not_claim_a_root_cause(self):
        lines = [
            "t=820s component=encoded_workload stage=admission_policy caps=30",
            "t=830s component=encoded_workload stage=admission_policy caps=30",
            "t=840s component=encoded_workload stage=admission_policy caps=30",
            "t=845s health=DEGRADED",
            "t=850s health=STALLED",
            "t=870s watchdog STOP_STALLED",
        ]
        result = analyzer.analyze_v0_5_82_incident(lines)
        self.assertEqual(3, result["admission_policy_events"])
        self.assertEqual({"30": 3}, result["admission_caps_distribution"])
        self.assertEqual("INSUFFICIENT_EVIDENCE", result["root_cause_classification"])
        self.assertEqual("DEVICE PENDING", result["physical_device_validation"])
        self.assertGreaterEqual(result["correlated_health_points_within_30s"], 1)
        self.assertEqual(20000, result["source_facts"]["STREAM_STALL_TIMEOUT_MS"])
        self.assertIn("NOT proof of the 20 s stall cause", " ".join(result["interpretation"]))

    def test_cli_writes_report_and_refuses_unredacted_input(self):
        with tempfile.TemporaryDirectory() as folder:
            rec_path = Path(folder) / "synthetic.json"
            out_path = Path(folder) / "report.json"
            rec_path.write_text(json.dumps(synthetic_recording()), encoding="utf-8")
            script = Path(__file__).with_name("phase09_acceptance.py")
            clean = subprocess.run([sys.executable, str(script), "--recording", str(rec_path),
                                    "--device", str(TEMPLATE), "--out", str(out_path)],
                                   capture_output=True, text=True, check=False)
            self.assertEqual(0, clean.returncode, clean.stderr)
            report = json.loads(out_path.read_text(encoding="utf-8"))
            self.assertEqual("ANALYSIS_COMPLETE / DEVICE_PENDING", report["status"])
            leak = Path(folder) / "leak.json"
            leak.write_text(json.dumps({"header": {"note": "key=abc123def456"}}), encoding="utf-8")
            bad = subprocess.run([sys.executable, str(script), "--recording", str(leak)],
                                 capture_output=True, text=True, check=False)
            self.assertEqual(2, bad.returncode)
            self.assertEqual("REJECTED_UNREDACTED_INPUT", json.loads(bad.stdout)["status"])

    def test_template_contains_no_invented_device_results(self):
        data = json.loads(TEMPLATE.read_text(encoding="utf-8"))
        self.assertEqual("NOT_EXECUTED", data["status"])
        self.assertIsNone(data["device_identity"]["model"])
        self.assertIsNone(data["device_identity"]["page_size_getconf"])
        statuses = set(analyzer.evaluate_checklist(data).values())
        self.assertTrue(statuses.issubset({"DEVICE PENDING", "OWNER ACTION REQUIRED"}))

    def test_production_telemetry_watchdog_and_redaction_contracts_intact(self):
        policy = (JAVA / "capture/StreamConnectionPolicy.kt").read_text()
        health = (JAVA / "capture/StreamHealthState.kt").read_text()
        recording = (JAVA / "diagnostics/PipelineRecording.kt").read_text()
        report = (JAVA / "diagnostics/DiagnosticsReport.kt").read_text()
        service = (JAVA / "capture/RtmpBroadcastService.kt").read_text()
        self.assertIn("const val STREAM_STALL_TIMEOUT_MS = 20_000L", policy)
        self.assertIn("const val DEGRADED_ENTER_TICKS = 2", health)
        self.assertIn('recordDiagnostic(DiagnosticEventId.CAPTURE_STAGE,\n                        "component=encoded_workload stage=admission_policy caps="',
                      service)
        self.assertIn("sanitizeDiagnosticText", report)
        self.assertIn("records.size >= 120", recording)
        self.assertIn("elapsed >= 3600", recording)
        self.assertIn("}, 30, 30, TimeUnit.SECONDS)", recording)
        self.assertIn("installedBaseApkSha256", recording)
        self.assertIn("Probe.configure(false)", recording)
        self.assertIn("receiverPlaybackFps\", JSONObject.NULL", recording)
        self.assertIn("wireTransmissionFps\", JSONObject.NULL", recording)

    def test_reconnects_boundary_and_above_limit(self):
        at_limit = analyzer.summarize_recording(synthetic_recording(samples=2, reconnects=2))
        above = analyzer.summarize_recording(synthetic_recording(samples=2, reconnects=3))
        self.assertEqual("COMPLETE", at_limit["checks"]["reconnects"]["status"])
        self.assertEqual("FAILED", above["checks"]["reconnects"]["status"])
        self.assertEqual(2, above["checks"]["reconnects"]["threshold"])

    def test_encoded_cadence_inclusive_boundaries_and_out_of_range(self):
        def cadence(rate):
            data = synthetic_recording(samples=2)
            data["samples"][0]["stages"][0]["eventRate"] = rate
            data["samples"][1]["stages"][0]["eventRate"] = rate
            return analyzer.summarize_recording(data)["checks"]["encoded_cadence_ratio"]
        # Selected profile is 60 FPS; 0.90..1.10 inclusive is COMPLETE.
        for rate in (54.0, 60.0, 66.0):
            self.assertEqual("COMPLETE", cadence(rate)["status"], f"rate={rate}")
        for rate in (53.9, 66.1):
            self.assertEqual("FAILED", cadence(rate)["status"], f"rate={rate}")

    def test_pss_growth_at_limit_and_above(self):
        # Two samples with base 100000 KB: 10000/100000 = 0.10 exactly.
        at_limit = analyzer.summarize_recording(
            synthetic_recording(samples=2, pss_base=100000.0, pss_step=10000.0))
        above = analyzer.summarize_recording(
            synthetic_recording(samples=2, pss_base=100000.0, pss_step=10001.0))
        self.assertEqual("COMPLETE", at_limit["checks"]["pss_growth"]["status"])
        self.assertEqual("FAILED", above["checks"]["pss_growth"]["status"])

    def test_thermal_below_at_and_above_critical_threshold(self):
        for code, expected in ((5, "COMPLETE"), (6, "FAILED"), (7, "FAILED")):
            result = analyzer.summarize_recording(synthetic_recording(samples=2, thermal=code))
            self.assertEqual(expected, result["checks"]["thermal_critical"]["status"], f"thermal={code}")

    def test_stalled_transitions_zero_vs_one_or_more(self):
        clean = synthetic_recording(samples=2)
        self.assertEqual("COMPLETE", analyzer.summarize_recording(clean)["checks"]["stalled_transitions"]["status"])
        stalled = synthetic_recording(samples=2)
        stalled["events"].append({"type": "OUTPUT_STATE_CHANGED", "elapsedMs": 60000, "slot": 0, "state": "STALLED"})
        self.assertEqual("FAILED", analyzer.summarize_recording(stalled)["checks"]["stalled_transitions"]["status"])

    def test_missing_metrics_never_pass_as_zero(self):
        empty = analyzer.summarize_recording({"header": {}, "samples": [], "events": [], "asiDecisionEvents": []})
        for name in ("reconnects", "encoded_cadence_ratio", "pss_growth", "thermal_critical",
                     "receiver_continuity", "duration_30min_smoke", "duration_60min_acceptance"):
            self.assertEqual("MISSING", empty["checks"][name]["status"], name)
        self.assertNotIn("COMPLETE", {v["status"] for v in empty["checks"].values()})
        # Events present but no destination samples: stalled count is unavailable, not zero.
        no_dests = synthetic_recording(samples=2)
        for sample in no_dests["samples"]:
            sample["destinations"] = []
        self.assertEqual("MISSING", analyzer.summarize_recording(no_dests)["checks"]["reconnects"]["status"])

    def test_separate_recordings_are_never_contiguous_endurance_proof(self):
        with tempfile.TemporaryDirectory() as folder:
            first = Path(folder) / "part1.json"
            second = Path(folder) / "part2.json"
            first.write_text(json.dumps(synthetic_recording(samples=61, duration_step=30)), encoding="utf-8")
            second.write_text(json.dumps(synthetic_recording(samples=61, duration_step=30)), encoding="utf-8")
            report = analyzer.analyze([str(first), str(second)])
        self.assertEqual("NOT_ESTABLISHED", report["separate_exports_continuity_proof"])
        self.assertEqual(3600, report["separate_exports_sum_seconds"])
        self.assertEqual(3600, report["recording_limit_seconds"])
        self.assertEqual("MISSING", report["long_duration_coverage"]["acceptance_60min"])
        self.assertEqual("MISSING", report["long_duration_coverage"]["endurance_2h"])
        self.assertEqual("MISSING", report["long_duration_coverage"]["sustained_6h"])
        self.assertIn("NOT proof", report["combined_duration_seconds_warning"])

    def test_threshold_violations_are_surfaced_in_report(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "failing.json"
            failing = synthetic_recording(samples=2, reconnects=5, thermal=6,
                                          pss_base=100000.0, pss_step=20000.0)
            failing["samples"][0]["stages"][0]["eventRate"] = 40.0
            failing["samples"][1]["stages"][0]["eventRate"] = 40.0
            failing["events"].append({"type": "OUTPUT_STATE_CHANGED", "elapsedMs": 1000,
                                      "slot": 0, "state": "STALLED"})
            path.write_text(json.dumps(failing), encoding="utf-8")
            report = analyzer.analyze([str(path)])
        self.assertEqual("ANALYSIS_COMPLETE / DEVICE_PENDING", report["status"])
        failed = set(report["failed_threshold_checks"])
        for name in ("reconnects", "encoded_cadence_ratio", "pss_growth",
                     "thermal_critical", "stalled_transitions"):
            self.assertIn(f"recording[0].{name}", failed)
        self.assertEqual("DEVICE PENDING", report["physical_device_validation"])

    def test_direct_gpu_path_and_abi_support_untouched(self):
        capture = (ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture").rglob("*.kt")
        app_gradle = (ROOT / "app/build.gradle.kts").read_text()
        self.assertNotIn("abiFilters", app_gradle)
        for path in capture:
            text = path.read_text(encoding="utf-8")
            self.assertNotIn("ImageReader.newInstance(", text, f"unexpected ImageReader in {path}")
            self.assertNotIn("import android.media.ImageReader", text, f"unexpected ImageReader import in {path}")


if __name__ == "__main__":
    unittest.main()
