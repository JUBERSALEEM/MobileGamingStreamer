# Phase 09 — Physical-device acceptance implementation and test readiness

**Status: TEST-READINESS COMPLETE / PHYSICAL-DEVICE ACCEPTANCE `DEVICE PENDING`.**
Branch `arena/5d8f3871-mobilegamingstreamer`, starting HEAD verified equal to live remote and locally as `75e316db0047a811ffc9e670ab482971c743c3ea` before edits; clean worktree, no PR. Phase 09 is **implementation and test-readiness only**. The owner will run physical-device testing later, after all remaining planned implementation phases. **No physical-device, receiver, thermal, six-hour or 16 KB runtime PASS is claimed.**

**CI FREEZE REMAINS ACTIVE** until all planned phases are complete and the owner explicitly authorizes final consolidated CI qualification. No CI, workflow dispatch/rerun, hosted build, APK/AAB build, publishing, production signing, Play Console action, or Phase 10/11 work occurred.

## 0. Evidence taxonomy (used throughout this report)

| Label | Meaning |
| --- | --- |
| `COMPLETE` | Source/automated implementation or static evidence check finished locally (never a physical PASS). |
| `PARTIAL` | Automated analysis or source wiring exists, but required evidence is incomplete. |
| `MISSING` | Required telemetry/evidence does not exist in the current export or source. |
| `BLOCKED` | Cannot be executed in this environment (no Android SDK/Gradle/JDK/ADB/device/receiver/network lab). |
| `OWNER ACTION REQUIRED` | Owner must supply a measurement, environment, artifact or decision. |
| `DEVICE PENDING` | Requires a real physical device session; **no result claimed**. |

Three distinct claims are never conflated:
- **SOURCE-TESTED**: pure-Python static / source-wiring regressions executed locally (this phase: 9 focused tests + existing suites).
- **AUTOMATED-TESTED**: `scripts/phase09_acceptance.py` evaluating real exported telemetry against quantitative thresholds — still `DEVICE PENDING` for physical acceptance because a parser cannot certify hardware, receiver or thermal behavior.
- **PHYSICALLY VERIFIED**: **NONE**. Zero device sessions, zero receiver observations, zero thermal runs, zero six-hour runs, zero 16 KB `getconf PAGE_SIZE` measurements.

## 1. Scope and acceptance matrix

Owner template: [`docs/phase09_device_checklist.template.json`](phase09_device_checklist.template.json) (all actual values `null`; all statuses `DEVICE PENDING` / `OWNER ACTION REQUIRED`). Analyzer: [`scripts/phase09_acceptance.py`](../scripts/phase09_acceptance.py).

### A. Device coverage — `DEVICE PENDING`

| ID | Class / target | Required exact fields to record at test time | Status |
| --- | --- | --- | --- |
| A1 | Flagship reference: **Samsung Galaxy S25 Ultra** (target, not a tested result) | model/brand, Android build + API, ABI list, RAM, chipset, GPU, hardware AVC encoder name/capabilities, display resolution/refresh Hz, page size (`getconf PAGE_SIZE`), APK SHA-256 + signer + version | `DEVICE PENDING` |
| A2 | Mid-range Android (A55-class or equivalent) | same fields; chosen device/SoC stated explicitly | `DEVICE PENDING` |
| A3 | Lower-end Android (4 GB-class / budget or older flagship) | same fields; RAM and encoder capability stated explicitly | `DEVICE PENDING` |
| A4 | API/ABI coverage | Android API levels and `lib/<abi>` ABIs actually present; Phase 08 16 KB runtime (`16384`) checked separately | `DEVICE PENDING` / `BLOCKED` locally |

**Do not claim untested devices are supported.** Mid-range/low-end model names above are class targets, not inventory claims. Expected direction (conditional on measured capability, never forced): low-end prioritizes stable sustainable smoothness; mid-range 1080p60 when measured capability permits; flagship 1440p60 when capability, network and thermal headroom permit. **No blanket low-quality caps and no forced 1440p60 on incapable hardware.**

### B. Stream quality and performance — `DEVICE PENDING`

| ID | Scenario | Measurement source | Status |
| --- | --- | --- | --- |
| B1 | 720p / 1080p / 1440p where hardware supports them; 30 & 60 FPS; portrait & landscape; BGMI/PUBG Mobile gameplay | `PipelineRecording` `destinations[].selected*/codec*`, `stages[].eventRate` + owner-recorded requested profile and game version | `DEVICE PENDING` |
| B2 | Sustained frame pacing, output FPS, capture-to-encoder latency, encoder queue/backpressure | 5 s/30 s probe windows, `stages[].p95Ms`/`ageP95Ms`/`ptsDeltaP95Ms`/`queueMax`, `asi.measurements.groups.evidence[].backpressured` | `DEVICE PENDING` |
| B3 | GPU/CPU load, memory/GC, battery consumption, thermal behavior | `processCpuMs`, `pssKb`, `gcCumulative`, `thermalStatus`, `asi.thermalRisk`, battery start/end by owner | `DEVICE PENDING` |

**Structural gap:** GPU utilization has no direct Android API surface in this app (`CpuGpuPressurePolicy` treats GPU as `STRUCTURALLY UNKNOWN`); encoder severity is the closest proxy. Record GPU load only from external tooling if the owner has it, otherwise mark `MISSING` — never fabricate it. Capture-to-encoder wall-clock latency is not directly exported; `ageP95Ms`/`ptsDeltaP95Ms` are stage-age/PTS probes, **not** receiver latency.

### C. Smart Auto — `DEVICE PENDING`

| ID | Scenario | Evidence | Status |
| --- | --- | --- | --- |
| C1 | Initial capability selection, upload preflight, stale-network detection | `header`, `asi`, `upload_capacity_preflight` contracts + owner preflight notes | `DEVICE PENDING` |
| C2 | Resolution/FPS/bitrate decisions, encoder selection and fallback, thermal pressure | `asiDecisionEvents`, `asi.groups`, `asi.bitrate`, `encodedWorkloadDecisions` | `DEVICE PENDING` |
| C3 | Network degradation/recovery, orientation changes, sustained sessions, quality transitions | `destinations[].state`, `events`, `asiDecisionEvents`, owner network/orientation log | `DEVICE PENDING` |
| C4 | Manual `CUSTOM` optional and functional; normal Go Live requires no technical configuration | Owner UI walkthrough; Smart Auto owns automatic decisions | `DEVICE PENDING` |

Record requested profile and Smart Auto's actual selection **separately**; Smart Auto's selection is authoritative. Never force a profile to make a row "pass".

### D. Audio and video — `DEVICE PENDING`

| ID | Scenario | Status |
| --- | --- | --- |
| D1 | Game audio + microphone, audio routing and permission changes | `DEVICE PENDING` |
| D2 | Receiver A/V synchronization, audio continuity across network and orientation changes, long-duration sync drift | `DEVICE PENDING` |

**Telemetry limitation:** `PipelineRecording` ships no audio state or receiver lip-sync measurement; encoded audio/video PTS permit clock inspection only, explicitly listed in the export's `limitations`. Receiver-side audio/video logs and drift measurements are `OWNER ACTION REQUIRED`.

### E. RTMP and multistream — `DEVICE PENDING`

| ID | Scenario | Status |
| --- | --- | --- |
| E1 | Single destination; multiple destinations; YouTube + generic RTMP; RTMPS/TLS behavior | `DEVICE PENDING` |
| E2 | Provider-specific diagnostics; slow/stalled destination; one destination failing while another stays healthy; recovery/reconnect | `DEVICE PENDING` |
| E3 | Stop/start and session lifecycle; correct destination-specific metrics | `DEVICE PENDING` |

Destination-specific evidence: `destinations[slot]` state, reconnects, measured bitrate, transport generation/packets/bytes/failure enum, plus `events` state transitions. No URL/key enters the export (enum states only).

### F. Network and failure recovery — `DEVICE PENDING`

| ID | Scenario | Status |
| --- | --- | --- |
| F1 | Stable Wi-Fi, mobile data, metered connections, upload congestion, bandwidth fluctuation, packet loss/high latency | `DEVICE PENDING` |
| F2 | Wi-Fi ↔ mobile-data transitions, temporary Internet loss, DNS/TLS failures, RTMP write stalls, receiver disconnects; temporary issue must not terminate healthy outputs | `DEVICE PENDING` |

Source-level transport hardening (Phase 02), failure classification (Phase 03) and per-destination isolation contracts are `SOURCE-TESTED`; live socket/network behavior is `DEVICE PENDING`.

### G. Long-duration and thermal testing — `DEVICE PENDING`

| ID | Test | Duration | Structured export coverage | Status |
| --- | --- | --- | --- | --- |
| G1 | Smoke | 30 min (1800 s) | 1 explicit `PipelineRecording` export (max 3600 s / 120 samples at 30 s) | `DEVICE PENDING` |
| G2 | Acceptance | 60 min (3600 s) | 1 full export at the recording cap | `DEVICE PENDING` |
| G3 | Endurance | 2 h (7200 s) | ≥2 contiguous exports; analyzer marks continuity `PARTIAL`, never inferred | `DEVICE PENDING` |
| G4 | Sustained | 6 h (21600 s) | ≥6 contiguous exports + receiver continuity + owner telemetry | `DEVICE PENDING` |

Per test, record: initial/final battery, temperature/thermal status, resolution & FPS over time, output stalls and reconnects, memory growth, encoder failures, audio/video drift, receiver-observed stream continuity. **Do not claim six-hour stability without a completed six-hour test.**

## 2. Quantitative pass/fail thresholds (proposed; applied by the analyzer)

These are evaluation thresholds for owner-run evidence, **not** assertions that any device meets them.

**Threshold-evaluation correction (post initial Phase 09):** `_status()` previously marked a check `COMPLETE` whenever a value was measured, even if the value violated its threshold. It now evaluates the threshold explicitly: `COMPLETE` only when the measured value satisfies the threshold; `FAILED` when it violates; `MISSING`/`PARTIAL` when evidence is unavailable (never interpreted as zero or a pass). Specifically: reconnects `≤ 2`, encoded cadence `0.90–1.10` inclusive, PSS growth `≤ 0.10`, thermal status `< 6`, STALLED transitions `≤ 0` (when events exist), durations `≥ 1800/3600 s`. `physical_device_validation` remains `DEVICE PENDING` on every check. Separate exports are never summed into continuous endurance proof (`separate_exports_continuity_proof: NOT_ESTABLISHED`), and the 3600 s / 120-sample single-export cap is reported explicitly.

| Metric | Threshold (`scripts/phase09_acceptance.py::THRESHOLDS`) | Pass condition on real evidence | Current status |
| --- | --- | --- | --- |
| Smoke / acceptance / endurance / sustained | 1800 / 3600 / 7200 / 21600 s | Contiguous measured session duration ≥ threshold | `DEVICE PENDING` |
| Reconnects | ≤ 2 per 60 min | `max(destinations[].reconnects)` within limit | `DEVICE PENDING` |
| STALLED transitions | 0 | No `OUTPUT_STATE_CHANGED` to `STALLED` | `DEVICE PENDING` |
| Encoded cadence ratio | 0.90–1.10 × selected FPS | Median 5 s `ENCODED_VIDEO` eventRate / selected FPS in band | `DEVICE PENDING` |
| PSS growth | ≤ 10 % over the export | `(pssLast - pssFirst) / pssFirst ≤ 0.10` | `DEVICE PENDING` |
| Thermal status | `< 6` (`THERMAL_STATUS_SHUTDOWN`), no sustained CRITICAL/EMERGENCY | Max `thermalStatus` + owner thermal notes | `DEVICE PENDING` |
| Receiver continuity | Receiver-verified, no dropped/broken playback | Owner/receiver observation (exporter `receiverPlaybackFps` is always `null`) | `MISSING` / `OWNER ACTION REQUIRED` |
| Audio A/V sync | Receiver-measured within owner's tolerance | Owner/receiver measurement (not in exporter) | `MISSING` / `OWNER ACTION REQUIRED` |
| 16 KB page size | `getconf PAGE_SIZE = 16384` + full streaming run | Owner device command (Phase 08 gate) | `DEVICE PENDING` |

Thresholds evaluate evidence; they never substitute for owner judgment on gameplay smoothness or visual quality.

## 3. Telemetry audit and requirements (before adding anything)

Audited existing production diagnostics: `diagnostics/PipelineRecording.kt` (explicit phone-only, bounded: 30 s sampling, ≤120 samples, ≤3600 s, schema 3, `Probe.configure(false)` on stop), `diagnostics/DiagnosticsReport.kt` (sanitized plain-text report), `diagnostics/PipelineEventHistory.kt` (bounded 128-entry state history), `capture/StreamTelemetry.kt`, `capture/StreamSessionDiagnostics.kt` (`sanitizeDiagnosticText`), `capture/WatchdogHealthDiagnosis.kt`, `capture/StreamConnectionPolicy.kt`, `capture/StreamHealthMonitor.kt`, `capture/StreamHealthState.kt`, and `DiagnosticsPage`/`PipelineDiagnosticsCard`.

| Required evidence | Existing source field | Status |
| --- | --- | --- |
| App version & build | `header.version`, `versionCode`, `package`, `installedBaseApkSha256`, `sourceIdentity` ("unavailable: map installed APK SHA256 to build attestation") | `COMPLETE` in export; build attestation mapping `OWNER ACTION REQUIRED` |
| Device model & Android API | `header.deviceModel`, `androidApi` | `COMPLETE` in export; full device profile `DEVICE PENDING` |
| Encoder name / actual selected codec | `destinations[].codecWidth/codecHeight`, `selected*`, `asi.lastBitrateCommands[].codecOutput` | `PARTIAL` — codec name/profile/level/hardware-vs-software not exported; `OWNER ACTION REQUIRED` |
| Actual output resolution/FPS/bitrate | `destinations[].measuredBitrateBps`, `selected*`, `stages[ENCODED_VIDEO].eventRate`, `transport.videoBitrateBps30` | `PARTIAL` — stage rate ≠ receiver FPS; `DEVICE PENDING` |
| Capture, encode, output progress | `capture.publishedFramesTotal`, `lastPublishedElapsedMs`, `stages[]`, `transport.videoPacketsWritten/videoBytesWritten` | `COMPLETE` (bounded); interpretation `DEVICE PENDING` |
| Queue depth & backpressure | `stages[].queueMax`, `asi.measurements.groups.evidence[].backpressured`, `workload.*` | `PARTIAL` — per-socket sender queue depth/drops not exported |
| Network throughput & write latency | `transport.videoBitrateBps5/30`, `videoPacketIntervalMeanMs/JitterMs`, `asi.measurements.network` | `PARTIAL` — p50/p95/p99 socket write latency and uplink capacity `MISSING` |
| Thermal status | `thermalStatus`, `asi.thermalRisk`, `thermalHeadroom`, `localMonitorBudgetFps` | `COMPLETE`; thermal throttling proof `MISSING` |
| Memory and CPU/GPU | `pssKb`, `processCpuMs`, `gcCumulative`, `resources`, `asi.memoryLow` | `PARTIAL` — CPU cumulative only, GPU `MISSING` (structurally unknown) |
| Audio state & synchronization | Encoded audio/video PTS in `stages[]` only | `MISSING` for audio state, routing and receiver lip-sync |
| Destination-specific failures | `destinations[].state`, `transport.lastFailure` enum, `events` | `COMPLETE` (enums only; no raw errors/URLs) |
| Recovery attempts & results | `reconnects`, `asiDecisionEvents`, `DiagnosticEventId` history | `PARTIAL` — watchdog decision timestamps not exported as a dedicated series |
| Exact start/end timestamps | `header`, `events[].elapsedMs`, `samples[].elapsedSeconds` | `COMPLETE` (session-relative; owner supplies UTC wall clock) |
| 16 KB runtime page size | Not in `PipelineRecording` | `MISSING` / `DEVICE PENDING` (`adb shell getconf PAGE_SIZE = 16384`) |

**No new continuous production monitoring was added**: the existing 30 s bounded recorder is already the least-invasive evidence source. Adding per-frame queue/write-latency telemetry is deferred until a physical device shows a concrete need; it must remain bounded and outside frame loops.

**Redaction contract (pinned by tests):** no RTMP URLs containing credentials, stream keys, OAuth tokens, private account data or network credentials in exports. `DiagnosticsReport` passes free text through `sanitizeDiagnosticText`; `PipelineRecording` exports only fixed-schema numbers, enum states and system identity; `phase09_acceptance.py` rejects any input containing secret patterns with field paths only (never echoing matched text).

## 4. v0.5.82 stream-cutoff regression (mandatory scenario)

**Incident evidence as recorded:** version `0.5.82` / `versionCode 93`; single shared output; session lasted **874 s**; stream entered `LIVE/STALLED`; reported output stall for **20 s**; repeated `encoded_workload admission_policy caps=30` events appeared before the stall; user confirmed the stream cut off. **Cause is NOT established.**

**Source facts established locally (no speculation):**
- `StreamConnectionPolicy.STREAM_STALL_TIMEOUT_MS = 20_000L`; `decideWatchdog` emits `STOP_STALLED` only after confirmed streaming with no positive progress for ≥20 s (unless in reconnect episode or capture inactive).
- `StreamHealthState.StreamHealthThresholds.DEGRADED_ENTER_TICKS = 2`; `HEALTHY_ENTER_PROGRESS_TICKS = 3` (hysteresis).
- `RtmpBroadcastService.kt:682` emits `component=encoded_workload stage=admission_policy caps=...` when `lastOutputSafetyMessages != outputSafety` on the 2 s heartbeat — a **policy-message-change signal**, not a per-frame event and not proof of a 20 s stall cause. Repeated `caps=30` lines mean the admission safety-message set changed repeatedly (or identical messages re-emitted across comparisons), which may be noisy but must be correlated with real progress/transport evidence.

**Automated regression coverage:** `scripts/phase09_acceptance.py::analyze_v0_5_82_incident()` counts admission-policy lines and `caps=` distribution, detects DEGRADED/STALLED health terms and watchdog/write/encoder/capture signals, correlates admission events within ±30 s of health transitions, and always returns `root_cause_classification: INSUFFICIENT_EVIDENCE` plus `DEVICE PENDING` unless real telemetry distinguishes the three hypotheses. `scripts/test_phase09_acceptance.py` pins the synthetic 874 s-style sequence and the refusal to claim a root cause.

**Mandatory physical drill (assigned to owner later):** run a single shared-output BGMI session until ≥874 s (or until a stall), export `PipelineRecording` JSON + sanitized diagnostics, and capture receiver-side continuity. Verify:
1. Network upload backpressure and RTMP socket write stalls (bytes/sec, write latency, stall duration, link changes).
2. Encoder output starvation (encoded frame count/rate, PTS continuity, achieved vs configured bitrate).
3. Capture/encoder queue behavior (queue depth/drops, enqueue vs write timestamps).
4. Watchdog `DEGRADED → STALLED` transition and `STOP_STALLED` timing against the 20 s rule.
5. Retry/recovery behavior and whether a temporary issue unnecessarily terminated healthy outputs.
6. Whether repeated `admission_policy caps=30` events are meaningful or noisy, and whether diagnostics suffice to separate network, encoder and capture failures.

Status: automated log-signal coverage `COMPLETE` (synthetic-tested); root-cause determination and physical reproduction `MISSING` / `DEVICE PENDING` (matching all 6 items in `docs/STREAMING_INCIDENT_FOLLOWUP_0_5_82.md`).

## 5. Automated work implemented

| File | Purpose | Status |
| --- | --- | --- |
| `scripts/phase09_acceptance.py` | Offline analyzer for real `PipelineRecording` schema-3 exports, sanitized logs and owner checklist; quantitative threshold checks, v0.5.82 signal correlation, secret-refusal gate, never emits physical PASS | `COMPLETE` (source-tested with synthetic fixtures) |
| `scripts/test_phase09_acceptance.py` | 17 focused tests: synthetic metrics/duration honesty, unredacted-input rejection without echo, v0.5.82 conservative interpretation, CLI, template emptiness, production telemetry/watchdog/redaction and direct-GPU/ABI guards, plus 8 threshold boundary/negative/non-contiguous regression tests | `COMPLETE` |
| `docs/phase09_device_checklist.template.json` | Repeatable blank owner checklist (device identity, build identity, A1–G4 + R1/T1/T2/P1), no invented results or secrets | `COMPLETE` |
| `docs/PHASE09_PHYSICAL_DEVICE_ACCEPTANCE.md` | This report: matrix, procedures, thresholds, telemetry audit, regression, results, owner checklist | `COMPLETE` |
| `docs/ROADMAP.md` | Phase 09 record; Phase 06/07/08 gates kept visible; CI freeze active | `COMPLETE` |

**Threshold-correction regression coverage added (8 tests, 17 total):** reconnects at limit (2 → COMPLETE) vs above (3 → FAILED); encoded cadence inclusive boundaries (0.90 / 1.00 / 1.10 → COMPLETE) vs below/above (0.898 / 1.102 → FAILED); PSS growth at limit (0.10 → COMPLETE) vs above (0.10001 → FAILED); thermal status below/at/above critical (5 → COMPLETE, 6/7 → FAILED); stalled transitions 0 (COMPLETE) vs ≥1 (FAILED); missing metrics never pass as zero (all MISSING); separate 1800 s exports never become contiguous 3600 s acceptance or 2 h/6 h proof (`NOT_ESTABLISHED`, `recording_limit_seconds: 3600`); aggregated `failed_threshold_checks` surfaced in the report. The existing short-duration test now expects `FAILED` (stricter) rather than `MISSING` for a measured 90 s export, while 2 h/6 h remain `MISSING`.

Run locally after the owner exports real evidence:
```
python3 scripts/phase09_acceptance.py \
  --recording <export1.json> [--recording <export2.json> ...] \
  [--log <sanitized-diagnostics.txt>] \
  [--device docs/phase09_device_checklist.template.json] \
  --out <phase09-evidence-analysis.json>
```
Exit code `2` = rejected unredacted input; `0` = analysis emitted (still `DEVICE PENDING`). No fake device simulator, no production test-only path, no new Gradle/Kotlin/workflow change.

## 6. Local validation — exact commands and counts

Environment: `Python 3.11.2`; no local `java`/`javac`/`gradle`/`gradlew`/Android SDK/ADB/device/receiver.

| Suite | Discovered | Passed | Failed | Blocked |
| --- | --- | --- | --- | --- |
| Focused `test_phase09_acceptance.py` | **17** | **17** | **0** | **0** |
| Capture & streaming wiring (`test_capture_recovery_wiring`, `test_capture_resize_recovery_wiring`, `test_capture_startup_handoff`, `test_dual_capture_reattach_wiring`, `test_consolidated_streaming_wiring`, `test_ci_streaming_contracts`, `test_phone_pipeline_diagnostics`, `test_stop_session_wiring`) | **50** | **50** | **0** | **0** |
| RTMP & multistream (`test_multistream_cadence`, `test_multistream_hardening`, `test_multistream_setup`, `test_failure_routing_and_recovery_transaction`, `test_youtube_ingest_reservation`) | **55** | **55** | **0** | **0** |
| Audio (`test_audio_noise_hardening`, `test_shared_audio_evidence_wiring`) | **15** | **15** | **0** | **0** |
| Chat / session continuity (`test_play_privacy_boundaries`, `test_go_live_feedback`, `test_broadcast_resource_completion`, `test_asi_product_wiring`, `test_asi_safety_wiring`) | **48** | **48** | **0** | **0** |
| Privacy & diagnostic redaction (`test_play_privacy_boundaries`, `test_aab_signature_coverage_and_redaction`, `test_play_signing_security`) | **65** | **65** | **0** | **0** |
| **Full Python discovery** `python3 -m unittest discover -s scripts -p 'test_*.py'` | **421** | **412** | **0** | **9** |

**Blocked tests (9, not hidden):** `test_android_structure_contracts`, `test_asi_adaptive_learning`, `test_audio_dsp_jvm`, `test_audio_learning_context`, `test_capture_continuity_jvm`, `test_game_audio_effect`, `test_game_audio_source`, `test_media_configuration`, `test_performance_thermal` — each exits with `Missing local JVM/Kotlin compiler. No checks executed.` (absent local JVM/Kotlin toolchain; CI frozen).

Other checks: `verify_streaming_wiring.py` (21 tests OK), `verify_release_readiness.py` PASS, `verify_play_signing.py --source` (source audit PASS, secret scan PASS), `verify_rtmp_transport.py` (69 exact + 7 adaptations verified), `check_duplicate_imports.py` (982 Kotlin files, 0 duplicate imports), `python3 -m py_compile`, `bash -n`, `git diff --check` all OK.

**Explicit non-claims:** no CI run, no APK/AAB built/published, no production signing credentials, no Play Console action, no emulator/device run, no receiver observation, no thermal or six-hour result, no 16 KB runtime PASS. All Kotlin/JVM harnesses above are blocked locally; their historical hosted results are **not** treated as proof of this worktree's physical behavior.

## 7. Unimplemented / blocked work

- `MISSING` telemetry: per-socket sender queue depth and write-latency percentiles, encoder name/profile/level and input-vs-output drop counters, audio state/route, receiver playback FPS and lip-sync, dedicated watchdog decision timestamp series, GPU utilization, 16 KB `getconf PAGE_SIZE`.
- `BLOCKED`: Android build/lint/install, instrumented tests, 9 embedded JVM/Kotlin harness modules, 16 KB emulator/Cuttlefish, physical devices, receiver, network impairment lab, thermal chamber/long-duration runs.
- `OWNER ACTION REQUIRED`: fill `docs/phase09_device_checklist.template.json`, supply real exports and receiver evidence, supply build/SHA-256/signer attestation mapping, privacy-check exports before sharing, and schedule physical sessions after all planned implementation phases.
- No production streaming code change was made in Phase 09; the missing telemetry items remain explicit gaps, not silent assumptions.

## 8. Owner's later physical-device checklist (do not execute yet)

1. After all remaining implementation phases complete, build/install the candidate with owner-controlled signing and record exact version, versionCode, package, installed APK SHA-256 and signer SHA-256 in the template.
2. For each device class (A1 S25 Ultra, A2 mid-range, A3 low-end), record exact model, Android build/API, ABI list (`adb shell getprop ro.product.cpu.abilist`), RAM, chipset, GPU, hardware AVC encoder (`MediaCodec` info or `dumpsys media.codec`), display resolution/refresh Hz, and `adb shell getconf PAGE_SIZE` (Phase 08 16 KB gate).
3. Follow normal Go Live (Smart Auto owns quality; do not force technical settings). Run B1–B3, C1–C4, D1–D2, E1–E3, F1–F2 scenarios with BGMI/PUBG Mobile where applicable and record requested vs actual selections separately.
4. Start explicit diagnostics recording before each session (Tools → pipeline diagnostics record; stops after 3600 s / 120 samples). Export the JSON via the app's save/share flow; for >60 min sessions, start consecutive recordings and note wall-clock UTC boundaries.
5. Capture sanitized diagnostics text and receiver-side continuity/latency/A-V sync observations (no stream keys, RTMP URLs, tokens or private account data in any shared artifact).
6. Run G1 (30 min) → G2 (60 min) → G3 (2 h) → G4 (6 h) only as far as time and hardware permit, recording battery start/end, temperature/thermal status, resolution/FPS over time, stalls/reconnects, memory growth, encoder failures, A/V drift and receiver continuity. Never mark a duration passed without completing it.
7. Run the mandatory R1 v0.5.82 cutoff regression (§4) and record whether network, encoder or capture evidence actually distinguishes the cutoff cause.
8. Run `python3 scripts/phase09_acceptance.py --recording <exports...> --log <sanitized-log> --device <filled-template> --out <report.json>` and review the analyzer's thresholds, `MISSING` items and `DEVICE PENDING` statuses together with receiver evidence.
9. Keep every status `DEVICE PENDING` until you have signed off on real measurements; do not treat analyzer `COMPLETE` checks as physical acceptance.

## 9. Preserved gates and stop boundary

- Phase 06 (production signing / AAB): qualification **BLOCKED**, unchanged.
- Phase 07 (Google Play policy / privacy): **NOT READY FOR GOOGLE PLAY SUBMISSION**, unchanged.
- Phase 08 (native library / 16 KB): real packaged ELF/ZIP/AAB and 16 KB runtime **BLOCKED / DEVICE PENDING**, unchanged.
- Phase 09 is **TEST-READINESS COMPLETE**, physical acceptance **DEVICE PENDING**. Phase 10 and Phase 11 are **NOT STARTED**; stop after Phase 09 and wait for owner review.
