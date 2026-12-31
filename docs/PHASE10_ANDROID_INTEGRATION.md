# Phase 10 — Android Integration, Benchmarking and Real-Device Validation

**Current release candidate:** branch `arena/5d8f3871-mobilegamingstreamer`, hosted-tested source SHA
`d9e86b7d160419f08c8ffcd17f5aedec65498a14`, version `0.5.80` / versionCode `91`. Hosted
`Android CI and APK Release` run **#902 / 50097896909** built that SHA. Its `release-build` job
(154461390109) passed the configured Android unit-test/execution gates, lint, `assembleRelease`,
signer verification, and package attestation. Its API 34 emulator job (154476979655) **failed**:
APK identity/install passed and a launch intent was sent, but all screenshot retries returned
`no devices/emulators found`; subsequent PID retries failed, `adb devices` showed no emulator, and
boot-state/activity diagnostics could not reach the device. Logcat timed out (exit 124). No
process-alive, screenshot, or script-complete evidence was recorded. Emulator launch remains
**NOT VERIFIED**. Earlier runs #900 and #901 also failed emulator verification (the #900 job hit its
40-minute limit; #901 reported ADB `error: closed`).

Verified package evidence from run #902's release-build and emulator annotations:

- APK filename: `MobileGamingStreamer-0.5.80-release.apk`; package
  `com.jubersaleem.mobilegamingstreamer`; versionCode `91`; min/target SDK `29` / `36`.
- Standalone APK size: `68,044,291` bytes (reported by the emulator job after downloading the exact
  artifact; distinct from the compressed Actions artifact archive).
- APK SHA-256: `b52abd3b89a076b320aa535f56db5e8d52767ce2efb770f26cb5a53d44471daf`.
- Signer certificate SHA-256: `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b`.
- `apksigner`, `zipalign`, native-page inspection, and packaging byte-equality checks passed. One
  packaging warning remains: the busiest DEX contains 65,524 method references (near the 65,536
  per-DEX limit); five DEX files contain 275,133 methods / 44,853 classes in total.
- Direct APK artifact `MobileGamingStreamer-Arena-release.apk` (ID `17139022225`, archive size
  22,713,325 bytes) and support bundle (ID `17139711762`, 21,857,356 bytes) are linked from the run.
  Emulator boot diagnostics artifact `emulator-diagnostics-release` (ID `17139581456`, 4,089 bytes)
  was uploaded. Download attempts from this sandbox returned EOF; the standalone size and digest
  above are workflow annotations, not independent local checks.
- Run URL: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/50097896909
- The workflow reported **no existing release `v0.5.80`; nothing was attached**. No release/tag was
  published by this verification. The optional workspace-copy step did not create a local APK.

Run #899 / `50063790094` exposed a stale `DarkClayDefaultTest` expectation. Commit `05a451c`
corrected the `.20f` card and `.12f` control mixes while retaining `.14f` for the action; the full
hosted test step passed in #900, #901, and #902. No version bump was made.

Run #902 exercised the bounded ADB reconnect/retry handling and failure diagnostics added after
#901. The retry did not restore a device; the script now records the no-device state and uploads the
emulator boot log, but launch remains unverified. Local POSIX shell/workflow syntax and fake-ADB
recovery/failure tests pass; these are not real emulator evidence. No physical S25 Ultra, BGMI
session, sustained-stream test, or receiver-side evidence is available. Smart Auto's actual choice
remains to be observed and recorded on the device; 1440p60 and two outputs are test targets, never
settings to force. The JVM harness and benchmark do not substitute for Android/physical/receiver
validation.

> **Historical audit below:** the detailed source-level Phase 10 review was originally captured at
> HEAD `277e6ec`. Its statements that no hosted Android build or APK had been produced are
> superseded by the candidate run above. The local sandbox still lacks Gradle/Android SDK; hosted CI
> supplied the Android build. Source inspection still does not prove capture, encoding, streaming,
> receiver quality, or physical-device behavior.

---

## 10.1 — Android compilation / packaging

**Current status:** hosted Android release compilation/assembly, unit tests, lint, signer verification,
and package attestation **passed** for SHA `d9e86b7d160419f08c8ffcd17f5aedec65498a14` in run
#902 / `50097896909`. The API 34 emulator job `154476979655` failed after APK install/identity and
launch-intent notices: three screenshot attempts and repeated process checks found no connected
emulator (`adb devices` returned only its header); boot-state/activity diagnostics also could not
reach a device, and logcat timed out. The bounded retry/diagnostic change is hosted-tested, but no
screenshot/process-alive/script-complete evidence exists. Physical-device and receiver status remain
**NOT VERIFIED**.

**Local limitation:** this checkout has no Gradle wrapper or Android SDK; Maven repositories are not
reachable from this sandbox. Local Gradle reproduction is unavailable, so the hosted run is the
Android build evidence. The 974-test / 123-class JVM harness is a separate pure-Kotlin check and is
not the Android compile. The current hosted unit-test gate passed; its exact case count is not
recorded here because the run's JUnit logs were not available from the sandbox API.

What is real and checkable from source:
- `app/build.gradle.kts`: AGP 8.13.2 / Kotlin 2.2.20 / Compose / Robolectric unit tests / Roborazzi
  screenshots / protobuf codegen for the YouTube chat schema. compileSdk 36, minSdk 29,
  targetSdk 36, Java 17. Debug/signing config uses the committed debug keystore.
- `settings.gradle.kts`: modules `:app`, `:scene-engine`, `:rtmp-transport`, `:rootencoder-encoder`,
  `:rootencoder-library`.
- `app/src/main/AndroidManifest.xml`, `app/src/main/java/...` — 195 capture-domain Kotlin files,
  complex multi-module wiring.

The release APK artifact and support bundle are in the run above. Confirm the exact source SHA,
APK filename, SHA-256, and signer fingerprint against the verification annotations before installing.

## 10.2 — End-to-end capture → output integration

Audit of the capture→output chain. **Source-level review; the current candidate's release build compiled and packaged at SHA `d9e86b7d160419f08c8ffcd17f5aedec65498a14`; no physical-device or receiver validation is established.**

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

**Source-level review; hosted Android compilation passed for the current candidate; no physical-device or receiver validation is established.**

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

**Source-level review; hosted Android compilation passed for the current candidate; no physical-device or receiver validation is established.**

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

**Status: IMPLEMENTED + JVM-verified; hosted Android release compilation passed for the candidate SHA; not exercised on a physical device.**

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

**Source-level review; current candidate Android compilation passed; resize/orientation behavior is not device-verified.**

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
| evidence-snapshot | 16,733 ns/op (2,000 iterations) |
| coordinator-evaluate | 22,457 ns/op (2,000 iterations) |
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
- Required: at least 60 minutes on the longest safe configuration actually selected by Smart Auto;
  first-frame/start stability; thermal; battery; memory; drops; reconnects; quality adaptations;
  transactions; and receiver recordings. **1440p60 and two destinations are targets only** if Smart
  Auto and the device accept them; never force either setting to reach a checklist target.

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
# 3. Launch BGMI in landscape. Select Smart Auto and record its actual choice/reason.
# 4. Start with one test RTMP receiver at the profile Smart Auto selected; verify receiver output.
# 5. Add a second receiver only if the app/device accepts it; do not force 1440p60 or dual output.
# 6. Record first-frame time, warm-up, actual selected/output profile, soak duration and raw receiver recordings.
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

**Regression status:** source and JVM harness are green; hosted Android release compilation/package passed for the current candidate. No physical-device test has been run.

## 10.10 — Full verification matrix (current candidate evidence)

The release build compiled and packaged the app/dependency graph at SHA
`d9e86b7d160419f08c8ffcd17f5aedec65498a14` (run #902). This proves compilation, not runtime
streaming. The release-build job passed; emulator install/identity and launch intent passed, but the
ADB device disappeared before screenshots and PID confirmation. Retries found no connected device;
boot-state/activity checks also failed and logcat timed out. No process-alive, screenshot, or
script-complete evidence is available. Emulator verification is separate from physical-device or
receiver proof.

| Phase | Source implemented | JVM verified | Android compiled | Android integration verified | Benchmark measured | Receiver verified | Physical-device proven |
|---|---|---|---|---|---|---|---|
| 01 Capture ownership/consent | ✅ | ✅ | ✅ release build #902 | ❌ runtime not verified | — | ❌ | ❌ |
| 02 GPU texture / EGL / encoder | ✅ | ✅ (JVM pieces) | ✅ release build #902 | ❌ runtime not verified | — | ❌ | ❌ |
| 03 RTMP transports | ✅ | ✅ (JVM pieces) | ✅ release build #902 | ❌ runtime not verified | — | ❌ | ❌ |
| 04 Dual-output architecture | ✅ | ✅ (JVM pieces) | ✅ release build #902 | ❌ runtime not verified | — | ❌ | ❌ |
| 05 Multistream / reservations | ✅ | ✅ | ✅ release build #902 | ❌ runtime not verified | — | ❌ | ❌ |
| 06 Thermal adaptation | ✅ | ✅ | ✅ release build #902 | ❌ runtime not verified | — | ❌ | ❌ |
| 07 Runtime adaptation + recovery | ✅ | ✅ | ✅ release build #902 | ❌ runtime not verified | — | ❌ | ❌ |
| 08 Capture lifecycle / resize | ✅ | ✅ (JVM pieces) | ✅ release build #902 | ❌ runtime not verified | — | ❌ | ❌ |
| 09 Unified evidence + transactions | ✅ | ✅ 974/0/123 | ✅ release build #902 | ❌ runtime not verified | ✅ JVM only (16,733 / 22,457 ns/op; emergency 500/500) | ❌ | ❌ |
| 10 Android integration | ✅ source | ✅ JVM | ✅ release build + packaging attestation | ❌ API 34 job failed: no connected ADB device, no app PID or screenshot | — | ❌ | ❌ |

**Current result:** Android compilation, unit-test gate, lint, APK packaging, signing, and package
attestation passed for SHA `d9e86b7`. The API 34 emulator accepted the APK and launch intent, then
became unavailable to ADB. Retries and device-state diagnostics confirmed no connected device;
process, screenshot, and logcat evidence did not complete. Run #902 failed overall. Physical S25
Ultra, BGMI, sustained-stream, Smart Auto selection, receiver, thermal, battery, and device-performance
checks remain **NOT VERIFIED**.


---

## Remaining verification gates

| # | Gate | Status | Required next evidence |
|---|---|---|---|
| 1 | API 34 emulator install/launch | **NOT VERIFIED:** run #902 job `154476979655` installed the package and sent the launch intent, but screenshot retries found no device, PID checks failed, boot-state/activity checks had no transport, and logcat timed out. A 4,089-byte emulator diagnostics artifact was uploaded; retrieval from this sandbox failed with EOF. | Inspect the boot diagnostics from run #902 (artifact ID `17139581456`) before deciding whether to adjust AVD settings or application code; require process-alive and script-complete evidence, not just install/intent notices. |
| 2 | S25 Ultra / BGMI behavior | NOT VERIFIED | Install the exact artifact and follow the Smart Auto-first checklist; capture actual selected/output settings and device measurements. |
| 3 | Receiver playback / audio / continuity | NOT VERIFIED | Use test receivers and retain raw receiver recordings and logs for each destination. |
| 4 | 60-minute soak, thermal, battery, network and performance | NOT VERIFIED | Measure on the S25 Ultra at the longest safe configuration Smart Auto actually selects. |
| 5 | Orientation, reconnect, destination-failure isolation | NOT VERIFIED | Exercise on device with receiver-side evidence; do not infer from unit/emulator tests. |

The Android build/packaging gate is **closed for SHA `d9e86b7`** by run #902; local reproduction
still needs Gradle/Android SDK access. Emulator runtime remains unverified pending diagnosis of the
lost ADB device; physical-device and receiver gates require hardware/test endpoints unavailable in
this workspace.
