# Phase 9 — Final Thermal Control Integration & Performance Optimization Report

**Branch:** `arena/5d8f3871-mobilegamingstreamer`
**Verified production/test HEAD:** `27782b8474495ca0599d82810028437dee3ff179` (subsequent commits on top are documentation-only; worktree clean, local == origin)
**Base commit:** `cf2c496fc3153103b672c89f4ad4847a6fbe18a5`
**Preserved milestones:** `cb80945` (consent/startup + thermal admission), `43e0551` (`StreamBase.setRuntimeEncodedFpsCap` actuator)

## FINAL VERDICT: `DEVICE QUALIFICATION REQUIRED`

Code-level status: `SOURCE VERIFIED` + `BUILD VERIFIED` (JVM, compile, lint, release APK).
**Actual encoded-FPS reduction and temperature reduction are NOT proven.** No physical device, receiver, or matched thermal measurement was performed in this environment; those checks remain `DEVICE PENDING`.

---

## 1. SHAs, artifacts, and provenance

| Item | Value |
| --- | --- |
| Cold baseline HEAD | `cf2c496fc3153103b672c89f4ad4847a6fbe18a5` |
| Thermal commit 1 (coherence + diagnostics + 13 JVM tests + static checks + architecture doc) | `d2f2ea8ad0ccf385a49cc4d28a265af385f22293` |
| Fix 1 (`PipelineRecording`: `asi.vitals` on `Plan` snapshot) | `51cae85` |
| Fix 2 (integration test `executeWorkload` callback uses `WorkloadEvaluation.plan`) | `d3b6acf` |
| Fix 3 (dual shared-encoder group modeled as one leader `WorkloadSample`) | `27782b8474495ca0599d82810028437dee3ff179` |
| JVM/compile/lint CI (SUCCESS) | `51808279589` at `27782b8` |
| Release verification CI (SUCCESS) | `51809656531` at `27782b8` |
| Release artifact on GitHub | `release-verification-27782b8474495ca0599d82810028437dee3ff179` (22,923,502 bytes; blob not downloaded locally — Azure `EOF` on prior attempts) |
| APK SHA-256 (GitHub Actions provenance) | `a947f2cca8e15ee68520f122e857e2c9644603c86b768c7016f1854e3415e13c` |
| Dev APK signer cert SHA-256 | `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b` |
| Version / min / target | `0.5.84` / `95` / API 29 / API 36 |
| Local APK/AAB | None (no local JDK/Kotlin/Gradle/Android SDK/emulator; `:app:bundleRelease` fails closed on dev key, `:app:bundlePlayRelease` requires owner keystore) |

Failed CI runs fixed forward (never canceled/restarted, no history rewrite):
- `51805993832` — application-code compile error in `PipelineRecording.kt` (`asi` is a `Plan`, not `AsiCoordinator`); fixed in `51cae85`.
- `51806457671` — test-code compile error (`executeWorkload` passes `WorkloadEvaluation`, not `Plan`); fixed in `d3b6acf`.
- `51807093544` — 1 test assertion mismatch (`sharedEncoderMembersNeverReceiveConflictingCapsUnderDevicePressure` expected 1 group from 2 shared samples; production `DualOutputEngine` submits ONE leader sample per codec group); test corrected to match production semantics in `27782b8`.

---

## 2. Files changed in this milestone

Production:
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/ThermalWorkloadMonitor.kt` — `effectiveEncodedCap(commandedFps)`; `publishEncodedCaps` applies the same Smart Auto advisory clamp.
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/ReferenceSceneSource.kt` — source `OutputFrameClock` and published `appliedFps` use the effective cap; publishes `appliedFps`, not the unclamped plan.
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt` — T04 records the actual clamped return value of `activeDisplay.setRuntimeEncodedFpsCap(admittedCap)` into `appliedForceRenderFps`/`publishForceRender`, emits clamped-cap diagnostic, preserves failed setter/retry reporting.
- `app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/PipelineRecording.kt` — bounded session-scoped thermal/vitals evidence with explicit battery-proxy note and honest null boundaries.

Tests, scripts, docs:
- `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/ThermalControlIntegrationTest.kt` (new, 13 JVM integration tests).
- `scripts/test_thermal_integration_wiring.py` (new, 5 static wiring checks; explicit "does not replace executable integration tests").
- `docs/THERMAL_CONTROL_ARCHITECTURE.md` (new, single-owner architecture, classic/dual chains, signal table, hot-path audit, diagnostics schema).
- `docs/PHASE09_THERMAL_CONTROL_FINAL_REPORT.md` (this report).

Previously established (unchanged this milestone, still load-bearing):
- `rootencoder-library/src/main/java/com/pedro/library/base/StreamBase.kt` (`setRuntimeEncodedFpsCap(capFps: Int?): Int` → `VideoEncoder.setForceFps`, `videoEncoderRecord.setForceFps`, `glInterface.forceFpsLimit`, `setForceRender`), `rootencoder-library/upstream-manifest.json`.
- `EncodedWorkloadGovernor.kt`, `AsiCoordinator.kt`, `ThermalAdaptivePolicy.kt`, `RuntimeAdaptationCoordinator.kt`, `PerOutputThermalPolicy.kt`, `ThermalWorkloadPolicy.kt`, `RuntimePerformanceEvidence.kt`, `OutputPacingActuation.kt`, `OutputFrameClock.kt`, `OutputFrameMailbox.kt`, `DualOutputEngine.kt`, `OutputPipeline.kt`, `ForceRenderRetryPolicy.kt`, `SessionAdmission.kt`, `DeviceVitals.kt`, `SmartAutoAdvisory.kt`, `NativeScenePreview.kt`, `ReferenceSceneSource.kt`, `RtmpBroadcastService.kt`, `app/build.gradle.kts` (`graphics-path:1.1.0`).

---

## 3. Critical bugs and root causes corrected

1. **Classic thermal decisions did not coherently reach the real encoder input limiter.**
   - Root cause: `VideoEncoder.java:489` gates `getInputFrame()` on `fpsLimiter.limitFPS(frame.getTimeStamp()*1000)`. The ASI/governor reduced the encoded target, but T04 initially only called `setRuntimeEncodedFpsCap` at stream start to the requested profile FPS; classic GL source cadence also used the un-clamped ASI plan while `publishEncodedCaps` min-clamped by the Smart Auto advisory. Result: GL rendered frames that `VideoEncoder.fpsLimiter` dropped, and source/published/encoder caps could disagree.
   - Fix (`43e0551` + `d2f2ea8`): T04 calls `setRuntimeEncodedFpsCap(admittedCap)` on cap change under `AsiCoordinator.executeSharedForceRender` session/sequence/age fencing; `ThermalWorkloadMonitor.effectiveEncodedCap` is applied identically to `ReferenceSceneSource`'s `OutputFrameClock` and published caps; T04 uses the setter's returned `appliedCap` for `appliedForceRenderFps`/`publishForceRender` and logs clamped-to-prepared-encoder diagnostics.
2. **Flat 30 FPS severe cap was a no-op for 30 FPS streams (T02/T03, `43e0551` lineage).**
   - Fix: `EncodedWorkloadGovernor` caps to `min(requested, max(15, requested/2))` under sustained severe pressure → 60→30 and 30→15; critical OS status ≥4 applies 15 immediately.
3. **Neutral/missing thermal data could be misread as safe (`cb80945` lineage).**
   - Fix: UNKNOWN stays UNKNOWN in `RuntimePerformanceEvidence` and `SessionAdmission`; battery temperature is explicitly a battery proxy (never SoC), thresholds are documented engineering assumptions with no device calibration; forecast never escalates to CRITICAL; stale evidence never justifies recovery.
4. **Release APK 16 KB ELF RELRO failure from `androidx.graphics:graphics-path:1.0.1` (`eed5e07`, CI `51699810282`).**
   - Fix: pinned `androidx.graphics:graphics-path:1.1.0`; release verification `51700991999` and now `51809656531` PASS.

---

## 4. Classic + dual architecture evidence

### Single policy owner — no competing controller, no new polling thread
`ThermalWorkloadMonitor` (observer, 2 s existing service heartbeat + listener, `beginSession`/`stop` fencing) → **`AsiCoordinator` (single authoritative workload arbitrator)** → `EncodedWorkloadGovernor` (encoded FPS admission), `PerOutputThermalPolicy` (speculative slots), `ThermalWorkloadPolicy` (preview budget), `ThermalAdaptivePolicy` via `RuntimeAdaptationCoordinator` (single advisory rung ladder, **retained with a real production caller**). `RuntimePerformanceEvidence` composes honest as-of evidence. Full ownership matrix in `docs/THERMAL_CONTROL_ARCHITECTURE.md`.

### Classic chain (`SOURCE VERIFIED`, actuator CI-compiled)
`RtmpBroadcastService.sessionHeartbeat` → `ThermalWorkloadMonitor.sample()` → `ReferenceSceneSource.Session.tick` → `AsiCoordinator.evaluateWorkload` → `EncodedWorkloadGovernor.update` → `AsiCoordinator.executeWorkload` (session/sequence/age/rollback fence) → `effectiveEncodedCap` → `OutputPacingActuation.apply(clock, plan.groups.getValue("shared"))` → `publishEncodedCaps(sessionId, [appliedFps])` → `RtmpBroadcastService` T04 `executeSharedForceRender` → `MultiRtmpStream.setRuntimeEncodedFpsCap` → `StreamBase.setRuntimeEncodedFpsCap` → `VideoEncoder.setForceFps` + `glInterface.forceFpsLimit` + `setForceRender` → `FpsLimiter` → `MediaCodec` input → encoded output → RTMP destinations. `ForceRenderRetryPolicy`: 3 attempts/target, 5 s spacing, 32 targets, reset on setter return/new target/session. `reportSharedForceRender(returned=false)` blocks optimistic recovery.

### Dual chain (`SOURCE VERIFIED`, actuator CI-compiled)
`DualOutputEngine.renderOwner` (one `WorkloadSample` per codec group leader) → `AsiCoordinator.evaluateWorkload` (per-group `EncodedWorkloadGovernor` + `PerOutputThermalPolicy`) → `executeWorkload` (session/rollback fence) → `OutputPacingActuation.applyBatch` (clocks + mailboxes with snapshot/rollback) → `publishEncodedCaps(sessionId, commandedFps per group)` → `OutputPipeline.measuredFps()` (generation-fenced `MediaCodec` output-buffer count) → `MediaCodec` output. Shared-membership destinations consume one leader decision; slow-destination backpressure is isolated to its own sample (source-verified; physical proof `DEVICE PENDING`). Requested, paced, measured encoded and receiver FPS remain separate (`PipelineRecording.receiverPlaybackFps = NULL`, `sharedForceRender.appliedFps = NULL` for codec readback).

### Signals, hot paths, diagnostics
- Decision inputs: fresh OS thermal status, fresh `getThermalHeadroom(10)`, battery-temperature proxy, real encoded/backpressure evidence. Advisory/diagnostics only: CPU estimate, available memory/`lowMemory`, power-save, Smart Auto policy level. Sustained 10 s pressure, 30 s rung cooldown, 120 s cool recovery, 15 s plan freshness, critical bypass.
- Hot paths audited: direct GPU/SurfaceTexture architecture preserved; no `ImageReader`-to-bitmap or CPU bitmap copies; cached static scene-source walk (`continuousScene`/`continuousRevision`), phase-preserving `OutputFrameClock`, bounded `OutputFrameMailbox` leases, `NativeScenePreview.draw` early-out. No scene/chat/camera/alert/animation/audio/overlay feature removed; no WakeLock added.
- Bounded diagnostics (`PipelineRecording`): `thermalStatus`, observation/headroom ages, `batteryTempProxyDeciC` + age + `"battery temperature proxy, not SoC/CPU temperature"`, `cpuPercentEstimate`, `powerSaveMode`, `systemLowMemory`, `memorySampleAgeMs`, `thermalPolicyLevel`/`Action`, `encodedCapSessionId`, `encodedCapActuatorState`, `localMonitorBudgetFps`, per-group caps/decisions, `sharedForceRender` (`requestedFps`, `appliedFps=NULL`, `lastSetterFps`, `result`), `receiverPlaybackFps=NULL`. No private identifiers, stream keys, OAuth tokens, or raw RTMP credentials.

---

## 5. Exact tests and results

| Check | Result |
| --- | --- |
| Local Python source/wiring suite (includes new 5 checks + `test_asi_safety_wiring.py` 8 + `test_consolidated_streaming_wiring.py` 10) | **439 tests, 0 failures, 0 errors** (`OK`) |
| CI `51808279589` (`verify_only=true skip_emulator=true`) at `27782b8` | **SUCCESS**: provenance/imports, `:scene-engine:compileDebugKotlin`, `:app:compileDebugKotlin`, `:app:compileDebugAndroidTestKotlin`, `:scene-engine:compileDebugAndroidTestKotlin`, Robolectric pre-cache, all Gradle JVM/module tests (446 app + 4 + 33 scene-engine JUnit XML, no failing testcases), Clay/Neu/UI render, Android lint |
| CI `51809656531` (`release_verification_only=true`) at `27782b8` | **SUCCESS**: exact source attestation, release build + lint, package/dev signer/binary identity, zipalign, apksigner, DEX (5 files, 45,069 classes, max 65,525 refs), 16 KB native page check (2 64-bit libs) |
| `ThermalControlIntegrationTest.kt` | **13/13 PASS** inside CI `51808279589` |

15 focused categories and where they are exercised:
1. Classic sustained severe 60→30 encoder-input + source-clock coherence — JVM integration test.
2. Classic 30→15 low-FPS reduction (no flat-30 no-op) — JVM integration test.
3. Smart Auto advisory clamp prevents wasted GL frames — JVM integration test.
4. Dual slow destination isolated from healthy sibling — JVM integration test.
5. Shared-encoder leader single decision / consistent member caps — JVM integration test.
6. Critical OS status → immediate 15 without sustained wait — JVM integration test.
7. Missing/stale evidence stays UNKNOWN, no fabricated pressure/recovery — JVM integration test.
8. Forecast recovery requires fresh cool evidence + 120 s window — JVM integration test.
9. Alternating warning/healthy evidence does not oscillate 60↔30 — JVM integration test.
10. Retired session rejects stale classic/dual commands — JVM integration test.
11. Actuator failure rolls back pacing + bounded retry exhaustion — JVM integration test.
12. Failed shared force-render report blocks healthy recovery claim — JVM integration test.
13. Thermal decisions never interrupt audio or device work indiscriminately — JVM integration test.
14. Capped clock skips draws without catch-up burst — JVM integration test.
15. Diagnostics honesty/redaction + hot-path/single-owner wiring — `scripts/test_thermal_integration_wiring.py` (5 checks) + existing `test_asi_safety_wiring.py` / `test_consolidated_streaming_wiring.py` + CI compile/lint. **Static wiring checks do not substitute for executable integration tests or device proof.**

---

## 6. Build / APK status and unverified behavior

| Status label | Honest result at `27782b8` |
| --- | --- |
| `LOCAL STATIC` | 439/439 OK |
| `JVM EXECUTION` | PASS (all Gradle JVM/module tests including 13 new thermal integration tests; historical flaky `TcpTunneledSocketTest` did not recur in this run) |
| `COMPILE / LINT / UI RENDER` | PASS (`51808279589`) |
| `RELEASE APK` | PASS (`51809656531`), dev-signed `a947f2cc...`, CI artifact only, no local blob, not Play identity; AAB intentionally fails closed |
| `EMULATOR INSTRUMENTATION` | **NOT PASSED** (historical API 35 emulator disappearance / `SmokeLaunchTest` empty failure / `emulator-5554 not found`; skipped with `skip_emulator=true`, never reported as pass) |
| `16 KB RUNTIME`, `YOUTUBE LOGIN`, `THERMAL / MULTISTREAM PHYSICAL`, `RECEIVER PLAYBACK`, `SIX-HOUR` | **DEVICE PENDING / PENDING** (owner Google Cloud Console authorization for YouTube OAuth error 10 remains required; no claim of YouTube login fixed) |

Not proven: actual `MediaCodec` encoded FPS reduction on a live device, receiver-side playback FPS, temperature/headroom reduction, 30 min / 1 h / 2 h+ thermal progression stability, lower-end device behavior, multistream isolation under real network stress, six-hour stability, Play production signing.

---

## 7. Physical qualification requirements (unchanged, `DEVICE PENDING`)

Follow `docs/PHASE10_RELEASE_ACCEPTANCE_TEST_PLAN.md`:
- **Physical Samsung Galaxy S25 Ultra** (Android 16 / API 36 target) and at least one **lower-end Android device** (API 29+), with matched ambient temperature, brightness, network, BGMI session profile, and identical measurement windows before/after the thermal fix.
- Measure **four distinct FPS quantities separately**: game/render FPS, requested profile FPS, actual `MediaCodec` output encoded FPS (`OutputPipeline.measuredFps()`, generation/config-key fenced), and receiver/playback FPS (external, currently `NULL`/UNKNOWN). Never substitute requested or mailbox-paced FPS for measured encoded FPS.
- Capture bounded thermal/vitals diagnostics (`PipelineRecording`, no private identifiers) over 30 min, 1 h and 2 h+ sessions; confirm no progressive overheating, no 60↔30 oscillation, audio continuity, stream quality/bitrate continuity, shared-group cap coherence, and isolation of one slow destination from healthy siblings.
- SoC/CPU temperature requires a device-calibrated source; current battery-temperature readings are explicitly proxies, and no universal temperature threshold is claimed. Do not claim temperature reduction without matched physical measurements.
- Instrumentation/emulator blocker must be resolved separately by the owner/runner environment; static and JVM evidence cannot close `EMULATOR INSTRUMENTATION`.

**Answer to "is actual encoded FPS reduction proven?": NO — the decision-to-actuator chain is source-verified and CI-compiled/JVM-tested, but only physical `MediaCodec` output-frame measurements on S25 Ultra and lower-end hardware can prove actual encoded FPS reduction and thermal benefit.**
