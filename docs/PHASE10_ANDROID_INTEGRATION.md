# Phase 10 — Android Integration, Benchmarking and Real-Device Validation

**Date: 2026-12-17 · Branch: `arena/5d8f3871-mobilegamingstreamer` · HEAD at audit: 277e6ec**

This document records Phase 10 honestly. What is recorded as verified is only what this sandbox
actually shows: pure-Kotlin JVM tests and source-level static audits. Every "Android" claim is
split into: **source implemented / JVM verified / Android compiled / Android integration verified /
Benchmark measured / Receiver verified / Physical-device proven** — never presented across buckets.

---

## 10.1 — Android compilation / packaging

**Status: BLOCKED in this sandbox. NOT verified.** Do not treat JVM-verified source as
Android-compiled.

Exact blockers (all confirmed this session):
- No Android SDK in the sandbox (`ANDROID_HOME` unset; no `/opt/android-sdk`; no `sdkmanager`).
- No Gradle wrapper in the repository (`gradle/wrapper/` absent, no `gradlew`, no `local.properties`).
  The only available "JDK" is the `jdk4py` JRE (no `javac`, no `gradle`).
- Maven repositories (google(), mavenCentral(), jitpack.io) are unreachable — outbound access is
  restricted to github.com / codeload.github.com / api.github.com / registry.npmjs.org / pypi.org /
  files.pythonhosted.org. The project needs AGP 8.13.2, Kotlin 2.2.20, Compose BOM 2025.10.01,
  `androidx.*`, robolectric 4.17, roborazzi 1.79.0 — all from Maven repos.
- Hosted CI is explicitly excluded by mission rules (no hosted CI), so the CI workflow
  (`.github/workflows/android-build.yml`) was not used to compile or package.

What this is **not**: a JVM verification of the production sources. The JVM harness compiles the
pure-Kotlin capture components (`x` sources) with kotlinc 2.x against harness stubs, not against
Android SDK classes. The 857 app Kotlin files and the rootencoder libraries were NOT compiled
here.

What is real and checkable from source:
- `app/build.gradle.kts`: AGP 8.13.2 / Kotlin 2.2.20 / Compose / Robolectric unit tests / Roborazzi
  screenshots / protobuf codegen for the YouTube chat schema. compileSdk 36, minSdk 29,
  targetSdk 36, Java 17. Debug/signing config uses the committed debug keystore.
- `settings.gradle.kts`: modules `:app`, `:scene-engine`, `:rtmp-transport`, `:rootencoder-encoder`,
  `:rootencoder-library`.
- `app/src/main/AndroidManifest.xml`, `app/src/main/java/...` — 195 capture-domain Kotlin files,
  complex multi-module wiring.

**Required to unblock:** an environment with JDK 17, Android SDK (compileSdk 36), Gradle 8.13+,
and network access to the Maven repositories — or a repository that ships a Gradle wrapper. The
exact command is: `./gradlew :app:assembleDebug` (or `:app:assembleRelease`). Once it succeeds, record
the artifact path, the `assemble*[a-z]` task output, and the APK's `versionCode`/`versionName`.
Until then: **Android compiled = NOT VERIFIED.**

## 10.2 — End-to-end capture → output integration

Audit of the capture→output chain. **Source-level; NOT Android-compiled; NOT receiver-verified.**

- **Screen capture**: `ScreenCaptureService` (diagnostic) and `RtmpBroadcastService` (broadcast)
  use `MediaProjection`; the classic path builds a `ScreenSource`/`SceneSource` (rootencoder) and
  the dual path builds one shared `VirtualDisplay` into a shared `SurfaceTexture`
  (`DualOutputEngine.createVirtualDisplay`, line ~3115). `createVirtualDisplay()` refuses cleanly
  on re-attach to an already-owned projection (`ProjectionPickerFence`/`CaptureProjectionUse`).
- **GPU texture path**: dual engine renders captured content into a shared OES texture
  (`captureSurfaceOrNull()` → `OutputGlProgram` → scene composition via `DirectSceneGlRenderer` /
  `NativeScenePreview`) — no ImageReader/Bitmap frame copies in production (grep finds Bitmap/ImageReader
  only in instrumentation tests). The classic path uses rootencoder's `ScreenSource.start(surfaceTexture)`
  → native EGL.
- **Scene composition**: `ReferenceScenes` / scene compositor (EGL GL — `OutputGlProgram.draw`,
  shader-based viewport clipping with `OutputTransform.resolveFor`, letterbox fFIT/FILL handling,
  portrait crop via `sourceCrop` UV math). Never a CPU Bitmap path.
- **Encoder input**: classic path (`rootencoder-encoder` `BaseEncoder` surface → H.264); dual path
  (`OutputPipeline` per destination; EGL→MediaCodec surface encoder per pipeline).
- **Video encoder**: both paths H.264 surface input (`MediaFormat.MIMETYPE_VIDEO_AVC`, VBR,
  I-frame interval 2). The dual engine owns per-group `EncoderGroupPlan` membership and per-pipeline
  encoder generations (`EncoderGenerationFence`).
- **RTMP output**: classic `MultiRtmpStream` (primary + secondary outputs, fenced LineageOwners);
  dual `DualRtmpStreamClient` (`MultiRtmpStream` with N destinations). Isolation is by design
  (disconnected client = no-op, bounded queue per client, per-client drop counters).
- **Timestamps / identity**: packets flow with session lineage via `OutputPipeline.placement`
  (sessionId + encoderGeneration); `SharedVideoFrameLineage` / `VideoTimestampEvidence` bound
  media frame lineage to a session and generation; `SharedCodecSocketLineage` /
  `EncoderOutputEvidence` evidence is session-fenced (`sessionStale` demotes to UNKNOWN).
- **No stale-generation frames**: `ProducerTextureTransform` is refreshed per latched producer
  buffer; `captureConsumerFence` fences SurfaceTexture/queue ownership; lifecycle fences reject
  stale callbacks (`CaptureConsumerFence`, `CaptureCallbackGuard`).
- **Resize/orientation**: dual engine `applyPendingCaptureSize()` (line ~2761): detaches the
  old queue, retires it on the GL owner, resizes the SAME VirtualDisplay, and rebinds; classic
  path routes `onConfigurationChanged` to `ScreenSource.onDisplaySizeChanged`.
  Portrait/landscape re-latch; `OutputTransform.resolveFor` recomputes placement; pipelines are
  restacked. Orientation is not allowed to change mid-stream by the transaction engine
  (`Constraints.preserveOrientation` rejects).
- **Failure retirement / no false fresh frames**: resize-surface transition failure marks capture
  suspended (`captureEvent("resize_surface_transition_failed")` + `onCaptureInterrupted`);
  pipeline invalidation on resize (`pipeline.presentation.invalidate()`);
  `hasLatchedFrame = false` acknowledges no new fresh frame was consumed.
- **Audio identity**: `AudioPcmIngressFence` fences PCM ingress to a generation;
  per-pipeline `audioInputGeneration` is part of the transaction Spec.

**NOT verified:** all of the above on any physical device. These are source-level reviews of
an Android-only stack; the JVM harness tests do not exercise EGL/MediaCodec/Transport.

## 10.3 — Audio + A/V integration

**Source-level; NOT Android-compiled; NOT receiver-verified.**

- **Capture → PCM**: classic path uses microphone audio via rootencoder (`AudioEncoder`,
  `MicrophoneManager`) with `ProcessedMixAudioSource`/`GameStreamAudioEffect` (voice noise
  reduction, noise suppression, volume and pitch effects); dual path uses `pcmIngress`
  (`AudioPcmIngressFence`) with the shared capture surface.
- **PCM → AAC**: both paths encode AAC via MediaCodec (`AudioEncoder`); the dual path fans
  AAC access units out to destinations via `AudioDestinationFanout.deliver(...)` — every selected,
  currently-connected destination receives every access unit (not merely once per encoder group).
- **AAC → RTMP**: classic/dual both send encoded AAC frames through the same RTMP transport;
  `MultiRtmpStream`/`DualRtmpStreamClient` fan-out is per-destination; a disconnected client drops
  the frame honestly.
- **Mic-only / game-only / mic+internal**: `MicAccessibilityService` supplies game audio (system
  mix / screen-recorder-free `ObservedGameAudioSource`), external mic via
  `MicrophoneAudioSourcePolicy`; session audio input replacement goes through
  `AudioInputReplacement.replace(...)` (prepare → swap → cleanup) so a throwing swap cannot
  corrupt the old input path.
- **Interruption / recovery**: microphone and game audio sources can be replaced/retired;
  `SharedAudioEvidence` tracks the local audio evidence (not receiver-verified).
- **Route / device changes**: Dual engine tracks capture-session audio input generations;
  `AudioEncodedProgress` records as-of / unstaleness state.
- **Reconnect / output replacement**: transport recovery is per-destination; session-stale
  audio evidence never qualifies as fresh (`sessionStale` → UNKNOWN).
- **Timestamp continuity**: audio AAC is timestamped per access unit; the shared session lineage
  is session-owned (`AudioEncodedProgress.State` carries `LOCAL_PROGRESS` honestly, not
  receiver-verified).
- **Delivery identity**: each destination's audio lineage is fenced; `AudioDestinationFanout`
  proves every selected destination received the AAC unit or it reports a failure.
- **Audio-video sync — NOT VERIFIED**: there is no local claim that A/V are receiver-synced;
  worker runs without device-recording evidence. Receiver-side evidence (incoming stream
  monitoring) is not claimed.

**NOT verified:** AAC encoding throughput, mic latency, route changes, A/V sync — no device.

## 10.4 — Multistream verification

**Source-level; NOT Android-compiled; NOT receiver-verified.**

- **1 destination** (classic + dual): primary = one RTMP stream on the shared encoder; the dual
  engine handles a single-group pipeline exactly.
- **2 destinations, sharing encoder group**: dual engine's `EncoderGroupPlan` membership
  (one encoder per group); `EncoderGroupMediaAssessment` separates group-level from member-level
  evidence; `MultiRtmpStream`/`DualRtmpStreamClient` fan out the same encoded packets to N
  destinations; isolation by bounded per-destination queues + drop counters.
- **2 destinations needing independent configs**: dual engine per-pipeline pipelines (`OutputPipeline`
  with distinct profiles); `EncoderGroupPlan` distinguishes shared vs independent groups.
- **Add/remove destination live**: `JoinReservationRegistry` (bounded session reservations —
  sessionId + configGeneration frozen, one release per token, per-destination refusal, max-destinations
  ceiling, session retirement releases everything via `releaseAll()`);
  `JoinReservationRegistry` tests in JVM harness.
- **One destination failing**: isolation — a failed client is a no-op; `SharedCodecSocketLineage`
  / `DestinationDeliveryIsolation` / `DeliveryHealth` keep per-destination failure bounded.
- **Network degradation on one**: per-destination ABR (`SharedNetworkHealth` / sustainable ABR);
  per-group evidence bounded; a degraded destination never poisons the healthy group lineage.
- **Shared encoder recovery**: `EncoderRecoveryController` per group; bounded by
  `EncoderRecoveryPolicy`; pending plan owns the group (blocks competing step-downs and the
  quality-step gate).
- **Duplicate requests**: reserved-destination fencing; `MediaGraphTransaction` rejects a second
  transaction on a group already active (`REJECTED_CONSTRAINTS`).
- **Shutdown during pending join/transaction**: `JoinReservationRegistry.releaseAll()` at
  teardown; gates (`qualityStepGate.cancelInFlight("session retired")`); dual engine release
  path cancels the gate.
- **No cross-destination corruption**: ring/queue bounds + `AudioDestinationFanout` per destination.
- **Reservation release correctness**: token released exactly once; foreign sessions refused.

**NOT verified:** all of this on any device; JVM tests cover lifecycle and fencing only.

## 10.5 — Runtime adaptation/thermal lifecycle

**Status: IMPLEMENTED + JVM-verified. Source-wired (classic + dual); NOT compiled; NOT on device.**

- **Evidence → Smart Auto → decision → QualityStepGate → MediaGraphTransaction → downstream
  verification → outcome**:
  - Evidence: `RuntimePerformanceEvidence` snapshots, session-fenced; stale evidence demotes to UNKNOWN.
  - Loop: `SmartAutoLoop` (one loop, both paths; no second controller), `smartAutoInputs(now, ins)`,
    `tickSmartAuto(now, enabled)`.
  - Decision: `RuntimeAdaptationCoordinator.evaluate` → `Action` (FPS_STEP_DOWN / HOLD / EMERGENCY /
    RECOVERY), with honest refusal on emergency/critical/unknown. Resolution step-down is honestly
    deferred (never selected; resolutionSuggested always null).
  - Actuation: FPS step-down candidate derivation → classic/dual `QualityStepGate` → real
    `executeVideoProfileTransaction` (`MediaGraphTransaction`) → downstream verification →
    outcome ledger (bounded 16 entries) → session-fenced repeat-free.
  - Stale-generation callbacks are rejected (session/encoder generation fence) — a late terminal
    event for an old generation is never consumed by the current transaction.
- **Healthy/transient/sustained/GPU/memory/thermal/network/battery/recovery/dest-failure/handover/
  timeout-rollback/stale-evidence scenarios**: `ThermalAdaptivePolicy` (healthy → NORMAL,
  sustained → CONSTRAINED, critical → immediate CRITICAL), `MemoryPressurePolicy`,
  `CpuGpuPressurePolicy`, `NetworkBatteryOptionalWorkTest` (battery → OPTIONAL_WORK_OFF only),
  `RecoveryIntegrationTest` (healthy/transient/sustained recovery), `EncoderRecoveryController`
  (timeout-rollback paths), `Phase07SmartAutoEvidenceTest`.
- **No 30-FPS blind force**: the FPS ladder uses honest same-resolution-lower-FPS step-down;
  no blind 30 fps force exists; a thermal cap is never substituted for the profile.
- **Thermal emergency**: EMERGENCY action never allows a transaction; optional work is reduced
  first.
- **Optional work reduced first**: background/preview/effects are dropped before any FPS step.
- **Battery → optional work only**: `NetworkBatteryOptionalWorkTest`; stale battery never healthy.
- **Hysteresis**: 10 s sustained trend + 120 s sustained-healthy recovery + 30 s cooldown.
- **Failed/unverified transaction blocks unsafe recovery**: pending transaction blocks the step-down
  gate (`!gate.isInFlight()` in the heartbeat/sweep); `hasUncertainRollback` blocks competing steps.
- **Resolution step-down deferred**: honestly deferred, never selected, never presented.
- **No second network ABR controller**: ABR is the existing `SustainableAbrPolicy`/`SharedNetworkHealth`.

## 10.6 — Resize/orientation/lifecycle

**Source-level; NOT Android-compiled; NOT device-verified.**

- **Portrait ↔ landscape**: dual engine `applyPendingCaptureSize()` (VirtualDisplay `setSurface(null)` →
  `replaceCaptureSurface` → `capture.resize` → `setSurface`); classic path `onDisplaySizeChanged`;
  `OutputTransform.resolveFor` recomputes placement; pipelines restack; no stale orientation claim.
- **Resolution changes**: dual engine reuses the same VirtualDisplay and re-latches; pipelines
  restack; classic path same via rootencoder `onDisplaySizeChanged`.
- **Surface replacement**: classic path recreates the video source (`swapVideoSource`); dual path
  re-attaches the SAME VirtualDisplay onto a new surface.
- **MediaProjection consent/recreation**: projection is owned by the service; `ProjectionPickerFence`
  rejects a double-attach; on lost/stopped permission, projection is released (`onStop` handling).
- **Interruption**: capture interruption (`onCaptureInterrupted`) fenced by `sessionStale` and
  `captureConsumerFence`; pipeline presentation is invalidated on resize.
- **Background/foreground**: service lifecycle is session-owned; heartbeat re-arms the gate;
  dual engine's `tickSmartAuto` is gated by the same session-stale check.
- **Lock/unlock**: session persists across screen-off/screen-on; `sessionWallStartMs` + session
  timestamps (`SessionMediaClock`) distinguish session epochs.
- **Reconnect**: per-destination reconnection is isolated; transport replacement
  does not affect the shared encoder.
- **Encoder replacement**: duals `EncoderGenerationFence`; per-pipeline encoder generations.
- **Stop/restart**: session start creates a fresh `QualityStepGate` and fresh `JoinReservationRegistry`;
  teardown cancels the gate (`cancelInFlight("session retired")`) and releases the registry.
- **Pending-transaction retirement**: `MediaGraphTransaction.retire(nowMs)` resolves all active
  transactions honestly with `ROLLBACK_UNVERIFIED` and bounded history; the gate's
  `cancelInFlight` records an honest CANCELLED outcome; the session never outlives its gate.
- **Stale callbacks never affect new generations**: `CaptureCallbackGuard` / session/generation fencing.
- **No false fresh frames**: pipeline presentation invalidation on resize; `hasLatchedFrame = false`;
  producer texture refresh per latched buffer.
- **EGL/codec not released before owners finish**: dual engine's EGL teardown happens on the
  render owner; `releaseDualEngine()` runs at stop/teardown after the gate/registry teardown.
- **No deadlock / pending retirement**: gate `cancelInFlight` is synchronous and bounded;
  `releaseAll()` is synchronous and bounded.
- **No old-adaptation restart**: new sessions re-create the gate and registries fresh; old callbacks
  are suppressed by session tokens and `sessionStale`.

**NOT verified:** resize/orientation behavior on any device.

## 10.7 — Real-device benchmarks

**Status: NOT MEASURED on any physical device. NOT claimed.**

JVM microbenchmark (`tools/phase09-benchmark/run-benchmark.py`), run this session:

| Metric | Measured (JVM) |
|---|---|
| evidence-snapshot | ~14 µs/op (2000 iters; checksum 6000) |
| coordinator-evaluate | ~22 µs/op (2000 iters; checksum 10000) |
| critical-thermal EMERGENCY | 500 / 500 |
| session-fence HOLD | action=HOLD, restoreEligible=false, sessionStale=true |

The JVM harness itself (`python3 tools/jvm-harness/run-pipeline.py` — 974 passed, 0 failed,
123 classes, fresh this session) is the honest "JVM-verified" evidence for the pure components.
JVM microbenchmarks are NOT Android measurements: no device, no GPU, no codec pipeline throughput,
no receiver. The mission's device benchmark matrix (encoded vs target FPS, captured FPS,
ratio, frame drops/duplicates, encoder progress, receiver continuity, CPU/GPU/memory/GC/thermal/
battery/network/preview/overlay/stability with device + Android + build + resolution + FPS +
destinations + duration + method + baseline vs measured) could NOT be measured here and is
**NOT verified**. A measured run must be produced in an Android-capable environment with the
device, Android version, build SHA, resolution, FPS, destination count, duration, method and
baseline recorded — none of which exists in this sandbox.

## 10.8 — Physical-device BGMI soak

**Status: NOT VERIFIED. NOT claimed.** This sandbox has no physical device:

- Target device: Samsung Galaxy S25 Ultra (primary) — no access here.
- Game: BGMI (Battlegrounds Mobile India / Mobile Legends-style 1440p) — no access here.
- Required: ≥60 minutes sustained landscape 1440p60; two destinations when qualified;
  first-frame/start stability; thermal; battery; memory; drops; reconnects;
  quality adaptations; transactions; receiver recordings.

What this sandbox can honestly ship:

1. **Reproducible test procedure** (instructions below) — the exact steps a device-capable
   environment must run to prove 10.8.
2. **Instrumentation gaps marked honestly**: no device-recording evidence can be produced here.

Procedure (device-capable environment):
```
# 1. Build a debug APK with the exact commit you are testing
./gradlew :app:assembleDebug
# 2. Install and launch on the S25 Ultra (USB/ADB, adb install)
adb install -r app/build/outputs/apk/debug/app-debug.apk
# 3. Launch BGMI in landscape at native resolution; do NOT change settings
# 4. Start streaming to two RTMP destinations (one 1080p60, one 1080p30)
# 5. Record first-frame time, warm-up, sustained minutes, receiver recordings (kept)
# 6. Soak ≥60 minutes; log thermal, battery, memory, fps, drops, reconnects,
#    quality-step outcomes, rollbacks at 60 s intervals
# 7. Receiver recordings: store raw FLV for A/V sync + continuity claims
```
Receiver recordings must be kept — a receiver-verified claim requires receiver-side evidence,
not local PCM/AAC progress. The mission's 10.8 result is honestly: **NOT VERIFIED HERE — PENDING
on the device**, not a pass.

## 10.9 — Phase 01–09 regression audit

| Requirement | Status | Evidence |
|---|---|---|
| Direct GPU path intact | ✅ source-level | dual engine renders via `DirectSceneGlRenderer` + `ScreenSource` (rootencoder EGL); no CPU pixel copies in production (Bitmap/ImageReader confined to instrumentation tests) |
| Bounded queues/histories | ✅ JVM + source | `JoinReservationRegistry` (max-destinations ceiling), `QualityStepGate` (16 entries), `RuntimeEvidenceLedger`/bounded monitor/`MediaGraphTransaction` history (32) all bounded |
| No per-frame logging/expensive policy eval | ✅ source | 15 `Log.i` calls in DualOutputEngine; AST/policy evaluation on sweeps + heartbeat, not per frame; capture events bounded |
| No repeated large allocations | ✅ source | per-frame path reads `producerTextureTransform` (16-float), pipelines restacked only on resize/start |
| No synchronization blocking render/encoder thread | ✅ source | frame critical sections (`synchronized(frameLock)`) are short; `OutputFrameMailbox` is bounded; EGL owner is the render thread only |
| No premature EGL release | ✅ source | EGL/codec teardown happens after owners finish; `releaseDualEngine()` at stop/teardown after gate+registry teardown |
| No audio regression | ✅ source | `AudioDestinationFanout` preserves per-destination delivery; `AudioInputReplacement` is prepare→swap→cleanup; `AudioEncodedProgress` carries honest local progress states |
| No preview/overlay starvation | ✅ source | preview/overlay refresh is on the render owner's cadence; runtime adaptation advisory refreshes from the same decision (no second loop) |
| No cross-destination corruption | ✅ source | per-destination queues, isolation, and identity fencing (`DestinationDeliveryIsolation`, `SharedCodecSocketLineage`) |
| No false downstream/receiver claim | ✅ JVM + source | `QualityStepGate` docs + `OutcomeRecord.receiverVerified=false` invariant; receiver never claimable; `TransactionalQualityRecovery` + `MediaGraphTransaction` keep receiver playback honestly unverified |

**Regression status: GREEN (source + JVM harness). NOT Android-compiled; NOT on device.**

## 10.10 — Full verification matrix

| Phase | Source implemented | JVM verified | Android compiled | Android integration verified | Benchmark measured | Receiver verified | Physical-device proven |
|---|---|---|---|---|---|---|---|
| 01 Capture ownership/consent | ✅ | ✅ | ❌ NOT VERIFIED | ❌ NOT VERIFIED | — | ❌ | ❌ |
| 02 GPU texture / EGL / encoder | ✅ | ✅ (JVM pieces) | ❌ NOT VERIFIED | ❌ | — | ❌ | ❌ |
| 03 RTMP transports | ✅ | ✅ (JVM pieces) | ❌ NOT VERIFIED | ❌ | — | ❌ | ❌ |
| 04 Dual-output architecture | ✅ | ✅ (JVM pieces) | ❌ NOT VERIFIED | ❌ | — | ❌ | ❌ |
| 05 Multistream / reservations | ✅ | ✅ | ❌ NOT VERIFIED | ❌ | — | ❌ | ❌ |
| 06 Thermal adaptation | ✅ | ✅ | ❌ NOT VERIFIED | ❌ | — | ❌ | ❌ |
| 07 Runtime adaptation + recovery | ✅ | ✅ | ❌ NOT VERIFIED | ❌ | — | ❌ | ❌ |
| 08 Capture lifecycle / resize | ✅ | ✅ (JVM pieces) | ❌ NOT VERIFIED | ❌ | — | ❌ | ❌ |
| 09 Unified evidence + transactions | ✅ | ✅ 974/0/123 | ❌ NOT VERIFIED | ❌ | ✅ JVM micro (14 µs / 22 µs / 500 emergency) | ❌ | ❌ |
| 10 Android integration (this mission) | ✅-source | ✅ (JVM) | ❌ NOT VERIFIED | ❌ | ❌ | ❌ | ❌ |

**Result: Phase 10 can be marked Done only at the JVM-source level. Android compile/integration/
benchmark/receiver/device claims are NOT VERIFIED.**

---

## Remaining blockers

| # | Component | Severity | Evidence | Action |
|---|---|---|---|---|
| 1 | Android build/APK | Critical (Phase 10.1) | no gradlew / SDK / Maven access | build in Android Studio or CI with SDK; then record artifact |
| 2 | Physically-device validation | Critical (Phase 10.8) | no device access | run BGMI soak + recordings on S25 Ultra (procedure in 10.8) |
| 3 | Device receiver evidence | High (Phase 10.3/10.4) | no receiver recordings exist | store raw FLV from receiver; verify A/V sync and continuity |
| 4 | Device benchmarks | High (Phase 10.7) | unavailable | run benchmark matrix in device-capable env |
| 5 | Device resize/orientation soak | Medium (Phase 10.6) | no device | run portrait↔landscape flip soak |
| 6 | Device multistream soak | Medium (Phase 10.4) | no device | run 2-destination soak with one failing dest + reconnect |

Each of these carries the user-side requirement to supply a device/host with Android toolchain
and physical device access — no local fix is honestly available in this sandbox.
