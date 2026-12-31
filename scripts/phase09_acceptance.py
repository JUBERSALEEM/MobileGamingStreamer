#!/usr/bin/env python3
"""Phase 09 physical-device acceptance evidence analyzer (local-only, offline).

Reads real exports from the app's explicit phone-only PipelineRecording JSON
(schema 3), optional sanitized diagnostic/logcat text, and an owner-filled
device checklist JSON; computes structured, bounded evidence summaries against
documented quantitative thresholds.

Honesty contract:
  * NEVER produces a physical-device PASS. Device/receiver/thermal/6-hour/16 KB
    results are always DEVICE PENDING until the owner supplies real evidence.
  * NEVER prints raw log text, stream URLs, stream keys or tokens. Inputs are
    scanned recursively for secrets; if any are found the report is rejected
    with field paths only.
  * Does NOT simulate a device, build an APK, or modify production paths.
  * Short or non-contiguous exports never satisfy long-duration thresholds.

Usage:
  python3 scripts/phase09_acceptance.py \
      [--recording PATH]... [--log PATH] [--device PATH] [--out PATH]
  python3 scripts/phase09_acceptance.py --help
"""
import argparse
import json
import re
import sys
from collections import Counter
from pathlib import Path

# Categories only — matched secret values are NEVER echoed.
SECRET_PATTERNS = {
    "rtmp_or_tunneled_url": re.compile(
        r"(?i)\b(?:rtmp(?:s|ts|t)?|https?)://[^\s\"'<>]*?(?:\bkey\b|[?&](?:key|token|sig|signature|auth)=|live\d+)[^\s\"'<>]*"
    ),
    "rtmp_url": re.compile(r"(?i)\brtmps?://[^\s\"'<>]+"),
    "stream_key_assignment": re.compile(
        r"(?i)\b(?:stream[_-]?key|key|token|secret|password|passwd|authorization|cookie|set-cookie|signature|sig|credential)\s*[\"']?\s*[:=]\s*(?!<redacted>)[\"']?[A-Za-z0-9._~+/=-]{6,}"
    ),
    "bearer_or_oauth": re.compile(r"(?i)\b(?:bearer\s+[A-Za-z0-9._~+/=-]{10,}|ya29\.[A-Za-z0-9._-]+)"),
    "private_key": re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----"),
}

# Proposed quantitative thresholds (owner may tighten; never relaxed silently).
THRESHOLDS = {
    "smoke_seconds": 1800,
    "acceptance_seconds": 3600,
    "endurance_seconds": 7200,
    "six_hour_seconds": 21600,
    "max_reconnects_per_60min": 2,
    "max_stalled_transitions": 0,
    "capture_silence_warn_ms": 1500,
    "max_pss_growth_ratio": 0.10,
    "min_encoded_cadence_ratio": 0.90,
    "max_encoded_cadence_ratio": 1.10,
    "thermal_critical_status": 6,
    "admission_policy_correlation_window_s": 30,
}

# Android PowerManager thermal status constants (API 29+).
THERMAL_NAMES = {
    0: "THERMAL_STATUS_NONE", 1: "THERMAL_STATUS_LIGHT",
    2: "THERMAL_STATUS_MODERATE", 3: "THERMAL_STATUS_SEVERE",
    4: "THERMAL_STATUS_CRITICAL", 5: "THERMAL_STATUS_EMERGENCY",
    6: "THERMAL_STATUS_SHUTDOWN",
}

LIVE_STATES = {"LIVE"}
BAD_STATES = {"FAILED", "STALLED", "STOPPED"}
RECOVERY_STATES = {"RECONNECTING", "DEGRADED"}

ADMISSION_PATTERN = re.compile(r"component=encoded_workload\s+stage=admission_policy\s+caps=(\S+)")
HEALTH_PATTERN = re.compile(r"(?i)\b(HEALTHY|DEGRADED|STALLED|RECOVERING|UNKNOWN)\b")
ACTION_PATTERN = re.compile(
    r"(?i)(STOP_STALLED|stall_corroborated|stall_noted_safeguard_holds|"
    r"degraded_but_flowing|recovery_succeeded|recovery_expired|"
    r"reconnect|socket\s*write|write\s*stall|encoder\s*starv|capture\s*stall|"
    r"backpressure|admission_policy)"
)
TIMESTAMP_PATTERN = re.compile(r"(?i)(?:t|elapsed|at)[=:\s]+([0-9]{1,7}(?:\.[0-9]+)?)\s*(s|ms)?")


def scan_secrets(node, path="$"):
    """Return secret category + path list; never include matched text."""
    findings = []
    if isinstance(node, dict):
        for key, value in node.items():
            findings.extend(scan_secrets(value, f"{path}.{key}"))
    elif isinstance(node, list):
        for index, value in enumerate(node):
            findings.extend(scan_secrets(value, f"{path}[{index}]"))
    elif isinstance(node, str):
        for category, pattern in SECRET_PATTERNS.items():
            if pattern.search(node):
                findings.append({"path": path, "category": category})
    return findings


def _num(value):
    if isinstance(value, bool):
        return None
    if isinstance(value, (int, float)):
        return float(value)
    return None


def _median(values):
    if not values:
        return None
    ordered = sorted(values)
    mid = len(ordered) // 2
    return ordered[mid] if len(ordered) % 2 else (ordered[mid - 1] + ordered[mid]) / 2.0


def _status(measured, threshold, passes=None, note=None, status_override=None):
    """Attach a threshold-evaluated status without ever claiming physical-device PASS.

    COMPLETE requires a measured value that satisfies the threshold (passes is True).
    FAILED means a measured value violates the threshold (passes is False).
    MISSING/PARTIAL mean the evidence is unavailable or insufficient; missing
    measurements are never interpreted as zero or as a pass.
    """
    if status_override in ("MISSING", "PARTIAL"):
        status = status_override
    elif measured is None or passes is None:
        status = "MISSING"
    elif passes is True:
        status = "COMPLETE"
    else:
        status = "FAILED"
    return {
        "status": status,
        "physical_device_validation": "DEVICE PENDING",
        "measured": measured,
        "threshold": threshold,
        "note": note or "Automated evaluation of exported evidence only; physical acceptance requires owner device + receiver sign-off.",
    }


def summarize_recording(data):
    """Summarize one PipelineRecording export without claiming runtime truth."""
    header = data.get("header") or {}
    samples = data.get("samples") or []
    events = data.get("events") or []
    decisions = data.get("asiDecisionEvents") or []
    destinations = {}
    stage_rates = {}
    thermal = []
    pss = []
    cpu = []
    gc_counts = []
    gc_times = []
    capture_silent = []
    backpressure = []
    receiver_reported = []
    selectors = {}

    for sample in samples:
        if not isinstance(sample, dict):
            continue
        elapsed = _num(sample.get("elapsedSeconds"))
        cap = sample.get("capture") or {}
        silent = _num(cap.get("publishedSilentMs"))
        if silent is not None:
            capture_silent.append({"elapsedSeconds": elapsed, "publishedSilentMs": silent})
        for stage in sample.get("stages") or []:
            if not isinstance(stage, dict) or stage.get("windowSeconds") != 5:
                continue
            key = f"{stage.get('stage')}/lane{stage.get('lane')}"
            rate = _num(stage.get("eventRate"))
            if rate is not None:
                stage_rates.setdefault(key, []).append(rate)
        for dest in sample.get("destinations") or []:
            if not isinstance(dest, dict):
                continue
            slot = str(dest.get("slot"))
            state = str(dest.get("state", "unavailable"))
            slot_info = destinations.setdefault(slot, {"states": Counter(), "reconnects": [], "bitratesBps": [],
                                                      "selected": None, "codec": None})
            slot_info["states"][state] += 1
            reconnects = _num(dest.get("reconnects"))
            if reconnects is not None:
                slot_info["reconnects"].append(reconnects)
            bitrate = _num(dest.get("measuredBitrateBps"))
            if bitrate is not None:
                slot_info["bitratesBps"].append(bitrate)
            selected = (dest.get("selectedWidth"), dest.get("selectedHeight"), dest.get("selectedFps"))
            if all(_num(v) is not None for v in selected):
                slot_info["selected"] = {"width": int(selected[0]), "height": int(selected[1]), "fps": int(selected[2])}
            codec = (dest.get("codecWidth"), dest.get("codecHeight"))
            if all(_num(v) is not None for v in codec):
                slot_info["codec"] = {"width": int(codec[0]), "height": int(codec[1])}
            transport = dest.get("transport") or {}
            if isinstance(transport, dict):
                failure = transport.get("lastFailure")
                if failure and str(failure) != "null":
                    slot_info.setdefault("transportFailures", Counter())[str(failure)] += 1
        t = _num(sample.get("thermalStatus"))
        if t is not None:
            thermal.append({"elapsedSeconds": elapsed, "code": int(t), "name": THERMAL_NAMES.get(int(t), "UNKNOWN")})
        p = _num(sample.get("pssKb"))
        if p is not None:
            pss.append({"elapsedSeconds": elapsed, "pssKb": p})
        c = _num(sample.get("processCpuMs"))
        if c is not None:
            cpu.append({"elapsedSeconds": elapsed, "processCpuMs": c})
        gc = sample.get("gcCumulative") or {}
        gc_count = _num(gc.get("art.gc.gc-count"))
        gc_time = _num(gc.get("art.gc.gc-time"))
        if gc_count is not None:
            gc_counts.append(gc_count)
        if gc_time is not None:
            gc_times.append(gc_time)
        asi = sample.get("asi") or {}
        measurements = asi.get("measurements") or {}
        groups = (measurements.get("groups") or {}).get("evidence") or []
        for group in groups:
            if isinstance(group, dict) and group.get("backpressured") is True:
                backpressure.append(elapsed)
        for key in ("receiverPlaybackFps", "wireTransmissionFps"):
            if sample.get(key) is not None and str(sample.get(key)) != "null":
                receiver_reported.append(key)
        for dest in sample.get("destinations") or []:
            sel = dest.get("selectedVideoKbps")
            if _num(sel) is not None:
                selectors["selectedVideoKbps"] = sel

    duration = max((_num(s.get("elapsedSeconds")) or 0.0) for s in samples) if samples else 0.0
    event_states = Counter(str(e.get("state")) for e in events if isinstance(e, dict) and e.get("state"))
    state_transitions = [{"elapsedMs": e.get("elapsedMs"), "slot": e.get("slot"), "state": e.get("state")}
                         for e in events if isinstance(e, dict) and e.get("type") == "OUTPUT_STATE_CHANGED"]

    encoded_key = next((k for k in stage_rates if "ENCODED_VIDEO" in k), None)
    encoded_rates = stage_rates.get(encoded_key, [])
    targets = [v["selected"]["fps"] for v in destinations.values() if v.get("selected")]
    target_fps = _median(targets)
    ratio = (_median(encoded_rates) / target_fps) if (encoded_rates and target_fps) else None
    pss_growth = ((pss[-1]["pssKb"] - pss[0]["pssKb"]) / pss[0]["pssKb"]
                  if len(pss) >= 2 and pss[0]["pssKb"] > 0 else None)
    max_thermal = max((t["code"] for t in thermal), default=None)
    reconnect_max = max((max(v["reconnects"]) for v in destinations.values() if v["reconnects"]), default=None)

    return {
        "identity": {
            "appVersion": header.get("version"),
            "versionCode": header.get("versionCode"),
            "package": header.get("package"),
            "deviceModel": header.get("deviceModel"),
            "androidApi": header.get("androidApi"),
            "installedBaseApkSha256": header.get("installedBaseApkSha256"),
            "schema": header.get("schema"),
            "sourceIdentity": header.get("sourceIdentity"),
            "stopReason": header.get("stopReason"),
        },
        "durationSeconds": duration,
        "sampleCount": len(samples),
        "sampleIntervalSeconds": header.get("sampleIntervalSeconds"),
        "maxHeaderSeconds": header.get("maxSeconds"),
        "eventCount": len(events),
        "eventsDropped": data.get("eventsDropped"),
        "asiDecisionEventCount": len(decisions),
        "destinationSummary": {
            slot: {
                "states": dict(info["states"]),
                "maxReconnects": max(info["reconnects"]) if info["reconnects"] else None,
                "medianMeasuredBitrateBps": _median(info["bitratesBps"]),
                "selected": info["selected"],
                "codecDimensions": info["codec"],
                "transportFailures": dict(info.get("transportFailures", {})),
            }
            for slot, info in sorted(destinations.items())
        },
        "outputStateTransitions": state_transitions,
        "stateTransitionCounts": dict(event_states),
        "stageMedianEventRate5s": {k: _median(v) for k, v in sorted(stage_rates.items())},
        "encodedCadence": {
            "stage": encoded_key,
            "medianEventRate5s": _median(encoded_rates),
            "targetFpsFromSelectedProfiles": target_fps,
            "ratioToSelectedFps": ratio,
            "selectedVideoKbps": selectors.get("selectedVideoKbps"),
            "meaning": "Stage event rate, NOT receiver playback FPS or delivered bitrate.",
        },
        "captureSilence": {
            "samplesWithSilenceMs": len(capture_silent),
            "maxObservedSilenceMs": max((c["publishedSilentMs"] for c in capture_silent), default=None),
            "meaning": "Static content and capture stall are indistinguishable from this field alone.",
        },
        "resources": {
            "pssKbFirst": pss[0]["pssKb"] if pss else None,
            "pssKbLast": pss[-1]["pssKb"] if pss else None,
            "pssGrowthRatio": pss_growth,
            "processCpuMsFirst": cpu[0]["processCpuMs"] if cpu else None,
            "processCpuMsLast": cpu[-1]["processCpuMs"] if cpu else None,
            "gcCountDelta": (gc_counts[-1] - gc_counts[0]) if len(gc_counts) >= 2 else None,
            "gcTimeDelta": (gc_times[-1] - gc_times[0]) if len(gc_times) >= 2 else None,
            "thermalCodes": dict(Counter(t["name"] for t in thermal)),
            "maxThermalStatus": max_thermal,
            "backpressureSampleCount": len(backpressure),
            "receiverPlaybackFpsReported": bool(receiver_reported),
        },
        "checks": {
            "duration_30min_smoke": _status(
                duration if samples else None, THRESHOLDS["smoke_seconds"],
                duration >= THRESHOLDS["smoke_seconds"] if samples else None),
            "duration_60min_acceptance": _status(
                duration if samples else None, THRESHOLDS["acceptance_seconds"],
                duration >= THRESHOLDS["acceptance_seconds"] if samples else None),
            "duration_2h_endurance": _status(
                duration if duration >= THRESHOLDS["endurance_seconds"] else None,
                THRESHOLDS["endurance_seconds"], None,
                status_override="PARTIAL" if duration >= THRESHOLDS["endurance_seconds"] else "MISSING",
                note="Requires contiguous 2-hour owner-run evidence; a single PipelineRecording export is capped at 3600 s."),
            "duration_6h_sustained": _status(
                duration if duration >= THRESHOLDS["six_hour_seconds"] else None,
                THRESHOLDS["six_hour_seconds"], None,
                status_override="PARTIAL" if duration >= THRESHOLDS["six_hour_seconds"] else "MISSING",
                note="Requires contiguous 6-hour owner-run evidence; never claimed without a completed six-hour test."),
            "stalled_transitions": _status(
                event_states.get("STALLED", 0) if event_states else None,
                THRESHOLDS["max_stalled_transitions"],
                event_states.get("STALLED", 0) <= THRESHOLDS["max_stalled_transitions"]
                if event_states else None),
            "reconnects": _status(
                reconnect_max, THRESHOLDS["max_reconnects_per_60min"],
                reconnect_max <= THRESHOLDS["max_reconnects_per_60min"]
                if reconnect_max is not None else None),
            "encoded_cadence_ratio": _status(
                ratio, [THRESHOLDS["min_encoded_cadence_ratio"], THRESHOLDS["max_encoded_cadence_ratio"]],
                THRESHOLDS["min_encoded_cadence_ratio"] <= ratio <= THRESHOLDS["max_encoded_cadence_ratio"]
                if ratio is not None else None),
            "pss_growth": _status(
                pss_growth, THRESHOLDS["max_pss_growth_ratio"],
                pss_growth <= THRESHOLDS["max_pss_growth_ratio"]
                if pss_growth is not None else None),
            "thermal_critical": _status(
                max_thermal, "< " + str(THRESHOLDS["thermal_critical_status"]),
                max_thermal < THRESHOLDS["thermal_critical_status"]
                if max_thermal is not None else None),
            "receiver_continuity": _status(
                None, "RECEIVER_OBSERVED_CONTINUITY", None, status_override="MISSING"),
        },
    }


def analyze_v0_5_82_incident(log_lines):
    """Detect v0.5.82 cutoff signals without claiming a root cause."""
    admission = []
    health = []
    actions = []
    for line in log_lines:
        match = ADMISSION_PATTERN.search(line)
        if match:
            caps = match.group(1)
            ts = TIMESTAMP_PATTERN.search(line)
            admission.append({"caps": caps, "seconds": float(ts.group(1)) if ts else None})
        match = HEALTH_PATTERN.search(line)
        if match:
            ts = TIMESTAMP_PATTERN.search(line)
            health.append({"state": match.group(1).upper(), "seconds": float(ts.group(1)) if ts else None})
        match = ACTION_PATTERN.search(line)
        if match:
            ts = TIMESTAMP_PATTERN.search(line)
            actions.append({"signal": match.group(1).lower(), "seconds": float(ts.group(1)) if ts else None})

    degraded_stalled = [h for h in health if h["state"] in ("DEGRADED", "STALLED")]
    cap_counts = Counter(a["caps"] for a in admission)
    admission_ts = [a["seconds"] for a in admission if a["seconds"] is not None]
    correlated = 0
    for point in degraded_stalled:
        if point["seconds"] is None:
            continue
        if any(abs(at - point["seconds"]) <= THRESHOLDS["admission_policy_correlation_window_s"]
               for at in admission_ts):
            correlated += 1
    return {
        "scenario": "v0.5.82 / versionCode 93 single shared output, 874 s session, reported 20 s output stall",
        "admission_policy_events": len(admission),
        "admission_caps_distribution": dict(cap_counts),
        "health_terms": dict(Counter(h["state"] for h in health)),
        "correlated_health_points_within_30s": correlated,
        "action_signal_counts": dict(Counter(a["signal"] for a in actions)),
        "source_facts": {
            "STREAM_STALL_TIMEOUT_MS": 20000,
            "DEGRADED_ENTER_TICKS": 2,
            "admission_policy_log_origin": "RtmpBroadcastService heartbeat emits on lastOutputSafetyMessages change, not per frame",
        },
        "root_cause_classification": "INSUFFICIENT_EVIDENCE",
        "interpretation": [
            "Repeated encoded_workload admission_policy caps= events indicate admission-message changes; they are a correlated signal, NOT proof of the 20 s stall cause.",
            "Distinguishing network backpressure, RTMP socket write stall, encoder starvation and capture starvation requires sender queue depth/drops, write latency/throughput, actual encoder output FPS/PTS and watchdog decision timestamps.",
            "The 20 s value matches STREAM_STALL_TIMEOUT_MS=20000, so a DEGRADED->STALLED transition followed by STOP_STALLED is consistent with the report but is not independent proof.",
        ],
        "status": "PARTIAL",
        "physical_device_validation": "DEVICE PENDING",
    }


def evaluate_checklist(profile):
    """Map owner-filled checklist items to explicit statuses (never auto-PASS)."""
    structural = {"target_build", "device_identity", "owner_signoff"}
    return {
        key: value["status"]
        for key, value in sorted((profile or {}).items())
        if isinstance(value, dict) and "status" in value and key not in structural
    }


def analyze(recordings=(), log_path=None, device_path=None):
    """Build a refusal-safe Phase 09 evidence analysis report."""
    findings = []
    parsed = []
    for path in recordings:
        source = Path(path)
        data = json.loads(source.read_text(encoding="utf-8"))
        findings.extend(scan_secrets(data, source.name))
        parsed.append(summarize_recording(data))
    log_lines = []
    if log_path:
        text = Path(log_path).read_text(encoding="utf-8", errors="replace")
        if SECRET_PATTERNS["private_key"].search(text) or SECRET_PATTERNS["bearer_or_oauth"].search(text):
            findings.append({"path": Path(log_path).name, "category": "secret_in_log"})
        log_lines = text.splitlines()
    profile = {}
    if device_path:
        profile = json.loads(Path(device_path).read_text(encoding="utf-8"))
        findings.extend(scan_secrets(profile, Path(device_path).name))
    if findings:
        return {
            "status": "REJECTED_UNREDACTED_INPUT",
            "physical_device_validation": "DEVICE PENDING",
            "redaction_findings": findings,
            "note": "No raw input text, URLs, keys or tokens are emitted. Redact inputs with sanitizeDiagnosticText / remove secrets and re-run.",
        }
    single_durations = [r["durationSeconds"] for r in parsed if r["sampleCount"] > 0]
    max_contiguous = max(single_durations, default=0.0)
    separate_sum = sum(single_durations)
    failed_checks = [
        f"recording[{index}].{name}"
        for index, rec in enumerate(parsed)
        for name, check in rec["checks"].items()
        if check["status"] == "FAILED"
    ]
    return {
        "status": "ANALYSIS_COMPLETE / DEVICE_PENDING",
        "physical_device_validation": "DEVICE PENDING",
        "receiver_validation": "DEVICE PENDING",
        "thermal_endurance_validation": "DEVICE PENDING",
        "six_hour_validation": "DEVICE PENDING",
        "page_size_16kb_runtime_validation": "DEVICE PENDING",
        "redaction_scan": "CLEAN",
        "thresholds": THRESHOLDS,
        "recording_count": len(parsed),
        "recording_limit_seconds": 3600,
        "separate_exports_sum_seconds": separate_sum,
        "separate_exports_continuity_proof": "NOT_ESTABLISHED" if len(parsed) > 1 else "SINGLE_EXPORT",
        "combined_duration_seconds_warning": (
            "Sum of separate export durations is informational only; separate exports are NOT proof "
            "of one continuous session. A single PipelineRecording export is capped at 3600 s / 120 samples."
            if len(parsed) > 1 else None),
        "long_duration_coverage": {
            "smoke_30min": "COMPLETE" if max_contiguous >= THRESHOLDS["smoke_seconds"] else "MISSING",
            "acceptance_60min": "COMPLETE" if max_contiguous >= THRESHOLDS["acceptance_seconds"] else "MISSING",
            "endurance_2h": "PARTIAL" if max_contiguous >= THRESHOLDS["endurance_seconds"] else "MISSING",
            "sustained_6h": "PARTIAL" if max_contiguous >= THRESHOLDS["six_hour_seconds"] else "MISSING",
            "basis": "maximum single contiguous export duration; separate exports are never summed as endurance proof",
            "physical_device_validation": "DEVICE PENDING",
        },
        "failed_threshold_checks": failed_checks,
        "recordings": parsed,
        "v0_5_82_regression": analyze_v0_5_82_incident(log_lines) if log_lines else {
            "status": "MISSING", "physical_device_validation": "DEVICE PENDING",
            "reason": "No diagnostic log supplied; incident signals not evaluated.",
        },
        "device_checklist_status": evaluate_checklist(profile),
        "not_measured_by_design": [
            "receiver playback FPS and lip-sync (receiverPlaybackFps is null in exporter)",
            "GPU utilization (no Android API telemetry; structurally UNKNOWN)",
            "capture stall vs static content from publishedSilentMs alone",
            "encoder drop counts (library exposes no encoder drop counter; sender drops are network backpressure)",
            "individual GC pause durations (only cumulative GC counters)",
            "16 KB page-size runtime compatibility (requires adb getconf PAGE_SIZE = 16384)",
        ],
    }


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--recording", action="append", default=[], help="PipelineRecording JSON export (repeatable)")
    parser.add_argument("--log", help="Sanitized diagnostic/logcat text")
    parser.add_argument("--device", help="Owner-filled device checklist JSON")
    parser.add_argument("--out", help="Write JSON report to this path")
    args = parser.parse_args(argv)
    report = analyze(args.recording, args.log, args.device)
    rendered = json.dumps(report, indent=2, ensure_ascii=False)
    if args.out:
        Path(args.out).write_text(rendered + "\n", encoding="utf-8")
    print(rendered)
    return 2 if report["status"].startswith("REJECTED") else 0


if __name__ == "__main__":
    sys.exit(main())
