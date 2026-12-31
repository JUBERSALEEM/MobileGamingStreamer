# Complete Thermal, Multistream, YouTube Login & Release-Readiness Audit (Phases 1–9)

**Repository:** `JUBERSALEEM/MobileGamingStreamer`
**Branch:** `arena/5d8f3871-mobilegamingstreamer` (base `ee51f7fc492fdb330154e1c103dab9c8f6bfb892`)
**Audit-start HEAD = remote HEAD:** `46e7ec6cf6a52495da683cea6a1ef5d224e6ba0d` (clean tree, no active CI runs at audit start)
**Final HEAD = remote HEAD:** `43e055134c96ff782ef52c65f5d27751cd721522` (clean tree)
**Latest CI:** `51697051788` (`Android CI and APK Release`, `verify_only=true`, `skip_emulator=true`) — **SUCCESS** in 10m53s, `scene-verification` all JUnit XML scanned with no failing testcases, compile + JVM + lint + scene render verified. No APK/AAB built or published; version `0.5.84` / `95` unchanged.

**RELEASE VERDICT: `NOT READY`**

The verdict is `NOT READY` solely because verification that cannot be performed from source/CI remains absent: physical-device thermal and multistream endurance, real 60→30/15 encoded-frame measurement at a receiver, real Google sign-in / YouTube account connection, app background/interruption behaviour, and Play/privacy/sign-off gates. No APK was built or published under the standing owner authorization. The source-level defects identified by this audit were fixed and pass hosted JVM/compile/lint verification at `43e0551`; those fixes are **not** a device PASS.

---

## 0. Evidence taxonomy (never conflated)

| Label | Meaning in this report |
| --- | --- |
| `SOURCE VERIFIED` | Actual source and call sites read; static wiring confirmed. |
| `JVM/CI PASSED` | Hosted `verify_only` (`51697051788`) passed compile, JVM tests, lint, scene render; local 433-test static discovery passed. |
| `DEVICE PENDING` | Requires a physical Android device; **no result claimed**. |
| `OWNER ACTION REQUIRED` | Requires Google Cloud OAuth configuration, account sign-in, or build authorization. |
| `BLOCKED` | Not available in this sandbox (no JDK/Gradle/Android SDK/emulator/ADB; no direct egress; APK prohibited). |

Explicit non-claims: preview FPS reduction is **not** encoded FPS reduction; compilation/JVM PASS is **not** streaming success; OAuth review-expiry extension is **not** complete YouTube authentication; historical emulator failures are **not** converted into passes by removing the qualification workflow. No secrets, tokens, keys, or private credentials are stored or printed in this report.

---

## 1. Phase 1 — Repository, branch, HEAD, CI state

| Item | Exact value |
| --- | --- |
| Remote | `https://github.com/JUBERSALEEM/MobileGamingStreamer.git` |
| Branch | `arena/5d8f3871-mobilegamingstreamer` |
| Audit-start local/remote HEAD | `46e7ec6cf6a52495da683cea6a1ef5d224e6ba0d`, clean tree |
| Current local/remote HEAD | `43e055134c96ff782ef52c65f5d27751cd721522`, clean tree |
| Commits in this audit | `cb80945c0b46beb5ae353aaa408d5fb00d5de8da` (startup/thermal admission fix), `9eae71c` (internal visibility fix), `46e7ec6` (JUnit imports), `43e0551` (neutral-UNKNOWN evidence guard + coherent encoded-FPS actuator) |
| Active CI at audit start | None. No workflow was cancelled, restarted, duplicated, or interfered with. |
| Latest CI | `51697051788` SUCCESS (`verify_only=true`, `skip_emulator=true`); earlier `51695629175`, `51694917152`, `51694467545` failed and were superseded by fixes; historical `51628858810` emulator qualification failed. |

No force-push, reset, branch switch, or overwrite of another agent's changes occurred. The user-directed removal of `.github/workflows/phase03b-execution-qualification.yml` (`5ff2d66`) remains in effect; the JVM/emulator qualification loop was **not** restarted.

---

## 2. Phase 2 — Highest-priority thermal audit (measurement → policy → plan → actuator → applied configuration → measured output)

### 2.1 Honest measurement layer

- `DeviceVitals.kt` (`readStartupConditions`, `readThermal`, `readThermalConstraints`): reads OS thermal status (`PowerManager.THERMAL_STATUS_*`, API 29+), `PowerManager.getThermalHeadroom(10)` finite 10-second forecast, `BatteryManager` **battery temperature** (explicitly labeled *battery proxy, not SoC/CPU temperature*), battery percent, power-save mode, `ActivityManager.MemoryInfo.lowMemory` and available/total RAM, `/proc/self/stat` **estimated** app CPU share. GPU load, SoC temperature, and end-to-end A/V sync offset are documented as absent — never fabricated.
- `RuntimePerformanceEvidence.kt`: `Severity` composition from fresh device/streaming/network/audio/preview/multistream/transaction evidence. Committed fix + `43e0551` guard ensure a stale or `UNKNOWN` battery-temperature proxy never overrides a clean platform thermal reading; this resolved the 3 CI failures in `51695629175`.
- `ThermalWorkloadMonitor.kt` / `RtmpBroadcastService.kt:515` / `DualOutputEngine.kt:1515-1520` / `PipelineRecording.kt:411`: local monitor budget is published as `previewFps` / `localMonitorBudgetFps`, separate from encoded caps. `NativeScenePreview.kt:147` gates preview draws with `frameClock.take(elapsedRealtimeNanos(), ThermalWorkloadMonitor.previewFps)` and `ThermalWorkloadMonitor.sceneEffectsAllowed`; `ReferenceSceneSource.kt:384-414` uses its own capture `OutputFrameClock` and `preview.draw`. **Reducing preview FPS does not reduce encoded FPS.**

### 2.2 Policy and workload plan

- Pre-start `SessionAdmission.kt:106-180` (`safetyFrom`, `evaluate`): UNSAFE for OS status 4..6, battery ≥480 deci-C, or headroom ≥0.95; CONSTRAINED for status 2..3, battery ≥430 deci-C, headroom ≥0.9, power-save, or low memory. CONSTRAINED batches exceeding `62_208_000` px/s or `12_000` kbps are `TEMPORARILY_REFUSED` with `THERMAL_MEMORY` and all destinations in `safetyBlockingIds`; saved profiles unchanged.
- `ThermalAdaptivePolicy.kt`: `WARNING` sets `encodedCapFps = constrainedEncodedCap` and `effectsOff`; level escalation feeds `RuntimeAdaptationCoordinator` / `SmartAutoAdvisory`.
- `EncodedWorkloadGovernor.kt` (`update`): sustained pressure (≥10 s) or OS status ≥3 / forecast ≥0.9 caps at `min(requested, max(15, requested / 2))` (60→30, 30→15); critical OS status ≥4 caps at 15; cooling restores one 15-FPS step only after 120 s of stable, non-forecast-constrained, cool evidence. Resolution, bitrate, and audio are unchanged.
- `OutputFramePacing` / `AsiCoordinator.GroupPlan`: produces per-group `commandedFps` and `commandedSlots`; `DualOutputEngine.kt:346-371` validates and atomically applies to `OutputFrameClock` + `OutputFrameMailbox` via `OutputPacingActuation.applyBatch`, with verified rollback, then calls `ThermalWorkloadMonitor.publishEncodedCaps(...)`.
- OS emergency: `RtmpBroadcastService.kt:591-597` stops the broadcast on thermal status ≥5 in the common heartbeat path (both classic and dual engines).

### 2.3 Actuator: the critical defect found and fixed

- **Root cause:** `rootencoder-encoder/.../input/video/FpsLimiter.java` drops frames offered earlier than `interval - interval/4`; `VideoEncoder.java:489` gates `getInputFrame()` with `fpsLimiter.limitFPS(frame.getTimeStamp() * 1000)`; `GlTimestamp.kt` clamps source-vs-clock drift. The app previously called only `getGlInterface().setForceRender(true, admittedCap)`, leaving `VideoEncoder.fpsLimiter`, `videoEncoderRecord`, and `GlTimestamp` at the prepared rate — so a 60→30/15 policy did **not** reduce actual encoder input cadence.
- **Fix (`43e0551`):** `StreamBase.kt:296` `setRuntimeEncodedFpsCap(capFps: Int?): Int` clamps to prepared `videoEncoder.fps` (never raises above it) and coherently sets `videoEncoder.setForceFps(applied)`, `videoEncoderRecord.setForceFps(applied)`, `glInterface.forceFpsLimit(applied)`, and `glInterface.setForceRender(true, applied)`. Called at start preparation (`RtmpBroadcastService.kt:3347`, `activeProfile.fps`) and on governor-admitted cap changes (`RtmpBroadcastService.kt:631`, `admittedCap`, inside `AsiCoordinator.executeSharedForceRender` with retry/rollback and no lock-held exception leakage). Resolution and bitrate are not changed.
- **Independent DualOutputEngine path:** custom `OutputPipeline` (`MediaCodec` surface encoder) has no `StreamBase` limiter; its actuator is the presentation `OutputFrameClock` + `OutputFrameMailbox` pacing limit (`OutputPacingActuation.kt`, `DualOutputEngine.kt:361-367`), which reduces frames submitted to the encoder surface, with `OutputPipeline.measuredFps()` and `EncodedWorkloadGovernor` providing observation. `OutputPacingActuation`'s doc explicitly limits atomicity to in-memory controls, **not** codec output or receiver playback. This is an honest source-level distinction, not an inferred device PASS.

### 2.4 Applied configuration and measured output

- Applied values are published through `ThermalWorkloadMonitor.publishForceRender` / `publishEncodedCaps` and `PipelineRecording`, with `configKey` (`DeviceCapabilityQualification.configKey`), `encoderGeneration`, `measuredFps`, and `windowMs` fencing the `.Snapshot`. `OutputFrameClock.setFps` recomputes phase/slack from `lastPresentNs` without catch-up bursts.
- **Measurement gap:** no physical 60→30/15 encoded-frame or receiver-side measurement exists. Whether the admitted cap yields the expected downstream FPS under sustained heat on real hardware remains `DEVICE PENDING`.

---

## 3. Phase 3 — Multistream lifecycle and failure isolation

Verified structurally (`SOURCE VERIFIED`):

| Concern | Evidence | Assessment |
| --- | --- | --- |
| Validation | `DestinationProfileRules.validate`, `SessionAdmission.evaluate` (duplicate ids, invalid profiles), `DestinationRouting` | Fails closed before any side effect. |
| Encoder topology | `MultiRtmpStream.kt:23-42` extends `StreamBase`: one capture session, one video encoder, one audio encoder, primary + secondary (+ extra) RTMP clients; `DualOutputEngine` / `OutputPipeline` for independent encoder groups | Shared engine preserves single-stream path; independent groups isolate differing profiles/orientations. |
| Capture ownership | `SharedVideoFrameLineage`, `SharedCodecSocketLineage`, `CaptureOwnership`, `CaptureConsumerFence`, `MediaGraphTransaction`, lineage retire in `MultiRtmpStream.stopStreamImp:404-415` | Retires codec/socket generations; no stale SPS/PPS/VPS reuse. |
| RTMP/TLS | `MultiRtmpStream` allows only `rtmp://`/`rtmps://` primary/secondary; `rtmp-transport/.../VerifiedTlsTcpStreamSocket.kt:159` + `TlsPeerHostnameVerifier` + `TcpTunneledSocket.kt:316-317` verify certificate and peer hostname | TLS verification not weakened; no custom trust-all manager in app. |
| Audio sync | `AudioDestinationFanout`, `AudioEncodedProgress`, `AudioPcmIngressFence`, `DeviceVitals` explicit "no client-measurable A/V sync offset" | Honest proxies only; real sync `DEVICE PENDING`. |
| Backpressure / retries | `VideoBacklogPolicy`, `StreamConnectionPolicy.kt:58-105` (`MAX_ATTEMPTS=5`, 2–30 s backoff, 120 s episode bound, permanent failure markers for auth/TLS/malformed endpoint), `DualRtmpStreamClient.reTrySecondary`, `setPrimaryReTries`/`setSecondaryReTries` | Destination-scoped retry; terminal failures not retried. |
| Retirement / destination failure | `DestinationDeliveryIsolation`, `JoinReservationRegistry`, `ExtraOutputSlot`, `OutputPipeline.supersedeTransport` | No shared-encoder teardown on one destination failure in source. |
| Orientation / background | `MultiRtmpStream` `setStreamIsPortrait`, `OrientationAssignment`, `MultiOutputCompatibility`, foreground service with 2 s handler heartbeat and 5 s `STREAM_HEALTH_CHECK_INTERVAL_MS`; no `WakeLock` in app source | Orientation conflicts rejected in source; background interruption/Doze behaviour `DEVICE PENDING`. |

---

## 4. Phase 4 — YouTube / Google login

**Separate layers (never conflated):**

1. **Code fix (`cb80945`, source verified):** `StartupReviewTransaction.kt` fingerprint now hashes only publication identity (mode, session settings, broadcast metadata, direct title/privacy, output id/label/saved/requested/sceneFingerprint, sorted endpointFingerprints). Volatile thermal/network/upload/encoder evidence is excluded. `MAX_REVIEW_AGE_MS=30_000L`, `MAX_AUTH_WAIT_REVIEW_AGE_MS=600_000L` while `awaitingYouTubeGrant`, `rebaseAfterAuth()` fails closed on consent change and refreshes only the clock on Google `Authorized`. `MainActivity.ensureAcceptedStartupReviewCurrent():646-677` shows the exact screenshot error text only when the consent snapshot genuinely changed or expired. CI JVM PASS at `43e0551`; **device verification pending.**
2. **OAuth configuration (`OWNER ACTION REQUIRED`):** `SigningIdentity.kt:90` `oauthClientLine(context)` prints `package=... sha1=...`; `YouTubeAuthActivity.kt:96,293` and `ChatAndroidWiring.kt:317-321` interpret GMS `AuthorizationClient` error 10 as an unregistered Android OAuth client in Google Cloud Console. There is **no** `google-services.json`, web client secret, or token in the repository (only `debug-signing/debug.keystore`). Code cannot create or fix the Cloud OAuth client registration.
3. **API authorization (`OWNER ACTION REQUIRED`):** `YouTubeAuthActivity` / `ChatAndroidWiring.authorizeSilently()` request `youtube.readonly` / `youtube` scopes; `AuthorizedYouTubeTransport.kt:22` refreshes only on explicit 401; `YouTubeSessionTelemetry.kt:170-172` maps 401→`RETRY_WITH_FRESH_TOKEN`, 403 quota→`SLOW_RETRY_KEEP_CACHE`, other 403→`STOP_PERMISSIONS`; `ChatApiErrors.kt:79` handles permission errors. Live-broadcast eligibility, quota, and channel permissions are runtime account properties.
4. **Runtime sign-in and real YouTube connection:** `DEVICE PENDING` / `OWNER ACTION REQUIRED`. No tokens or account data were accessed, stored, or logged.

---

## 5. Phase 5 — Audio/video/capture reliability and permissions

- `RtmpBroadcastService.kt:3329-3336` sets `echoCancellation` / `noiseSuppression = audioMode != AUDIO_MODE_GAME`; AEC/NS apply to microphone paths only, not game/playback capture. `AudioStudioEngine`, `GameStreamAudioEffect`, `ObservedGameAudioSource`, `AudioStartFailure` handle capture failures honestly.
- `MainActivity.kt` checks `MgsMicAccessibilityService.isEnabled` only for disclosures and `RECORD_AUDIO` on pending live/reauth; `PermissionDisclosures.MICROPHONE` explicitly states Accessibility is a microphone-compatibility path, does not read screen/window content, and **does not grant** Android microphone or media-projection consent. `AndroidManifest.xml` declares `FOREGROUND_SERVICE_MEDIA_PROJECTION`, `FOREGROUND_SERVICE_MICROPHONE`, `RECORD_AUDIO`, `POST_NOTIFICATIONS`, `SYSTEM_ALERT_WINDOW`, and `BIND_ACCESSIBILITY_SERVICE`.
- `CaptureCallbackGuard`, `CaptureFreshnessDeadline`, `CaptureMediaDeadline`, `CaptureResizeRecovery`, `CaptureFrameHealth`, `CaptureCleanup` cover stale/dead capture and resize without inventing frames. Device-level capture continuity and game-audio sync remain `DEVICE PENDING`.

---

## 6. Phase 6 — Device compatibility and conservative workload

- No forced 1440p60: `DestinationProfileRules.DEFAULT_QUALITY = "1440p"`, `DEFAULT_FPS = 30`; rungs limited to 720p/1080p/1440p × 30/60, max 1440p by policy. `DeviceCapabilityQualification` and `EncoderWorkloadAdmission` qualify actual codec configs; `LocalWorkloadQualification` / `AdaptiveWorkloadLearning` learn from measured local evidence.
- `SessionAdmission.evaluate` refuses high pixel/upload batches under CONSTRAINED thermal/memory evidence and UNSAFE conditions for all devices, preserving saved profiles; `EncodedWorkloadGovernor` reduces 60→30 and 30→15 under sustained pressure.
- **Remaining exposure:** when OS thermal status and battery temperature are unavailable (`UNKNOWN`), pre-start admission does not apply a conservative pixel cap solely for `UNKNOWN` thermal evidence (upload-unknown does apply `conservativeWhenUploadUnknown = true`). Low-end device behaviour is therefore source-guarded but `DEVICE PENDING`.

---

## 7. Phase 7 — CI/test triage

| Layer | Status | Explanation |
| --- | --- | --- |
| Source/static Python | **PASSED** | 433 tests, 0 failures, 0 errors; upstream lineage OK (48 exact + 17 adaptations, RTMP 68+8, encoder 145+5, library 75+3), 995 Kotlin files, 0 duplicate imports. |
| CI compile / lint / JVM / scene render at `43e0551` | **PASSED** | `51697051788` `scene-verification` SUCCESS, no failing testcases in JUnit XML. |
| Historical broad JVM suite | **PASSED with one flake** | `361/361` PASS on clean runs; one `TcpTunneledSocketTest` flake on `51571923042`. |
| Production compilation / AAB / APK | **NOT BUILT (owner restriction)** | No APK/AAB built or published; version `0.5.84`/`95` unchanged. |
| Emulator instrumentation | **NOT PASSED** | Historical `SmokeLaunchTest.appLaunchesWithoutCrash` empty `<failure></failure>` and `device 'emulator-5554' not found`; API 35 emulator disappearance. Removing the qualification workflow did not turn these into passes; do not rerun without explicit authorization. |
| Local JVM harness | **BLOCKED** | 9 Python harness scripts require a local JVM/Kotlin compiler absent from the sandbox; no weakened tests. |
| Physical device / receiver / thermal | **DEVICE PENDING** | No fabricated measurements. |

---

## 8. Phase 8 — Classified findings (file/method, behavior, caller evidence, root cause, user consequence, correction, required test, safe-now)

### CRITICAL

| ID | Location & callers | Behavior / root cause / consequence | Proposed correction | Required test | Safe now? |
| --- | --- | --- | --- | --- | --- |
| **C1** | `StartupReviewTransaction.kt:183-210` `fingerprint`, `MainActivity.kt:646-677` `ensureAcceptedStartupReviewCurrent`, `:3546-3618` `readStartupReviewEnvironment` | **Exact screenshot failure** "BROADCAST STARTUP / Startup needs attention / Stream setup changed or the review expired before startup completed. Review the plan again before starting." Root cause: volatile preflight/encoder/upload/network/thermal evidence was hashed into the consent identity and the 30 s review age expired during interactive Google sign-in. Consequence: false startup refusal with unchanged setup. | Already applied in `cb80945`: consent identity hashes publication identity only; `MAX_AUTH_WAIT_REVIEW_AGE_MS=600_000L` during `awaitingYouTubeGrant`; `rebaseAfterAuth()` fails closed on consent change; fresh safety re-evaluated by admission/runtime policies. | Real Google sign-in on a warm device followed by `HIDE`/`RETRY SETUP` and live startup; confirm no false expiry and no acceptance of changed setup. | **Source-fixed, JVM/CI PASSED; DEVICE PENDING** |
| **C2** | `StreamBase.kt:296` `setRuntimeEncodedFpsCap`; `RtmpBroadcastService.kt:631` (T04), `:3347` (start prep); `VideoEncoder.java:489`, `FpsLimiter.java`, `GlTimestamp.kt` | Thermal/governor 60→30/15 caps previously changed only GL forced-render cadence (`setForceRender(true, cap)`), leaving `VideoEncoder.fpsLimiter`, `videoEncoderRecord`, and GL timestamps at the prepared rate. Consequence: actual encoder input and downstream load did not fall with admitted caps, undermining overheating protection. | Already applied in `43e0551`: coherent cap across `videoEncoder.setForceFps`, `videoEncoderRecord.setForceFps`, `glInterface.forceFpsLimit`, `setForceRender`, clamped to prepared FPS; never raises above prepared rate or changes resolution/bitrate. | Physical device + receiver: verify encoded/measured FPS drops 60→30 and 30→15 under sustained thermal pressure, with rollback/recovery and no resolution/bitrate mutation. | **Source-fixed, JVM/CI PASSED; DEVICE PENDING** |

### HIGH

| ID | Location & callers | Behavior / root cause / consequence | Proposed correction | Required test | Safe now? |
| --- | --- | --- | --- | --- | --- |
| **H1** | `SessionAdmission.kt:106-180`, `DeviceVitals.kt` `readThermalConstraints` | If OS thermal status and battery temperature are both unavailable (`UNKNOWN`), pre-start admission does not impose a conservative pixel ceiling (upload-unknown does). Consequence: a lower-end/unsupported-sensor device may start a heavy 1440p30 or 60-FPS batch without pre-start thermal headroom. | Add a conservative `UNKNOWN`-thermal pixel ceiling tied to `isLowRamDevice`/measured capacity if physical low-end testing confirms a problem; avoid speculative tightening now. | Low-RAM / API <29 device with thermal sensors unavailable: verify startup workload and temperature under 30-min load. | **Not changed (evidence-driven; DEVICE PENDING)** |
| **H2** | `SessionAdmission.safetyFrom`, `RuntimePerformanceEvidence.kt` (battery proxy), `DeviceVitals.kt` | Battery temperature (430/450/480 deci-C) and `getThermalHeadroom(10)` are proxies/forecasts, not SoC temperature; thresholds are not calibrated per device. Consequence: possible false CONSTRAINED/UNSAFE refusals or overly permissive starts on devices with different sensor placement. | Keep explicit "battery proxy, not SoC" wording; calibrate thresholds from multi-device thermal measurements before tightening. Neutral-UNKNOWN guard already applied in `43e0551`. | Multi-device thermal chamber/long-run correlation of battery temp, headroom, OS status, and measured encoded FPS. | **Guard fixed; calibration DEVICE PENDING** |
| **H3** | `SigningIdentity.kt:90`, `YouTubeAuthActivity.kt:96,293`, `ChatAndroidWiring.kt:317-321`, `ChatAndroidWiring.kt:186` | OAuth error 10 is an external Google Cloud Console Android OAuth client registration mismatch (`package` + SHA-1), not a code defect. No `google-services.json` or client secret exists in the repo. Consequence: Google sign-in cannot succeed on an unregistered build. | Owner registers `SigningIdentity.oauthClientLine()` in Google Cloud Console and enables YouTube Data API v3 for that OAuth client; app diagnostic text already tells the exact identity without secrets. | Real device Google account picker + consent + `youtube.readonly`/`youtube` grant + YouTube Live create/bind/go-live. | **OWNER ACTION REQUIRED / DEVICE PENDING** |
| **H4** | `OutputPacingActuation.kt:1-20`, `DualOutputEngine.kt:346-371`, `OutputPipeline.kt:169,394-400,408-419` | Independent dual-engine thermal caps actuate in-memory `OutputFrameClock`/`OutputFrameMailbox` controls; `MediaFormat.KEY_FRAME_RATE` stays at requested FPS and no codec readback confirms output cadence. Consequence: per-group cap correctness depends on downstream measured FPS and receiver observation. | Keep honest in-memory-only boundary; require per-group `measuredFps()` verification before claiming dual-engine thermal compliance; add codec-level actuator only if measurements show a gap. | Dual-output thermal step-down on physical device: per-group `measuredFps`, `deliveryStats`, and receiver frame rate. | **Honest boundary documented; DEVICE PENDING** |

### MEDIUM

| ID | Location & callers | Behavior / root cause / consequence | Proposed correction | Required test | Safe now? |
| --- | --- | --- | --- | --- | --- |
| **M1** | `MultiRtmpStream.kt:310-324` `startExtraStream` | Unlike `startStreamImp:386` and `startSecondaryStream:231`, a non-RTMP extra endpoint returns silently without calling a `ConnectChecker.onConnectionFailed`. Consequence: user receives no explicit protocol error for extra outputs. | Route invalid extra endpoints to the output's checker/error surface, mirroring secondary; do not loosen protocol validation. | Unit test for extra-output invalid protocol plus physical extra-output attach. | **Not changed (minimal safe scope; LOW exposure)** |
| **M2** | `DualRtmpStreamClient.kt:28,41-48`, `StreamConnectionPolicy.kt:58-105`, `VideoBacklogPolicy.kt` | Destination-specific retry/backpressure isolation is structurally present, but no physical kill-one-output drill exists. Consequence: real socket/ingest failure behaviour on a live stream is unmeasured. | No speculative change; validate on device. | Physical YouTube + RTMP dual stream: kill one ingest, prove sibling continuity and independent retry, then restore. | **Source verified; DEVICE PENDING** |
| **M3** | `DestinationProfile.kt:105-106`, `SessionAdmission.kt:170-180` | Default 1440p30 (not 1440p60) can still exceed constrained admission ceilings; refusal message directs user to lower matching profiles without mutating saved profiles. Consequence: user must choose a lower rung under thermal pressure, by design. | Keep conservative refusal; no forced resolution/60-FPS changes. | Constrained thermal startup with default 1440p30 → refusal → 720p30 success. | **Safe now** |
| **M4** | `AndroidManifest.xml:4-15`, `PermissionDisclosures.kt`, `MainActivity.kt` | Accessibility is honestly disclosed as microphone compatibility, not projection/audio consent; `FOREGROUND_SERVICE_CAMERA` is declared without a `CAMERA` use-permission (manifest hygiene). Consequence: no permission escalation, minor unused declaration. | Remove unused `FOREGROUND_SERVICE_CAMERA` in a separate hygiene change if no upcoming camera feature; keep disclosures intact. | Manifest/lint check plus permission-grant/deny drills. | **Safe now (no weakening)** |
| **M5** | `.github/workflows/android-build.yml`, CI run history | Historical emulator instrumentation failed (`SmokeLaunchTest` empty failure, `emulator-5554 not found`); 9 JVM-harness Python scripts blocked locally. Consequence: no emulator or physical execution certification. | Do not restart JVM/emulator qualification loop without explicit user authorization; keep `verify_only` as the source/CI gate. | Authorized physical-device acceptance or explicitly authorized CI qualification. | **BLOCKED / DEVICE PENDING** |

### LOW

| ID | Location & callers | Behavior / root cause / consequence | Proposed correction | Required test | Safe now? |
| --- | --- | --- | --- | --- | --- |
| **L1** | `NativeScenePreview.kt:147`, `ReferenceSceneSource.kt:384-414`, `PipelineRecording.kt:411` | Preview budget (`localMonitorBudgetFps`) is separate from encoded caps; previously easy to conflate. Consequence: misleading diagnostics if presented as encoded reduction. | Keep naming and UI wording distinct; never describe preview FPS reduction as encoded FPS reduction. | Diagnostics assertion on preview vs encoded cap fields. | **Safe now** |
| **L2** | `RtmpBroadcastService.kt` (2 s handler heartbeat, 5 s health check), `AndroidManifest.xml` | No `WakeLock` in app source; relies on foreground service during backgrounding/screen lock. Consequence: OS interruption risk on aggressive OEMs. | Measure on physical device before adding any wake-lock or aggressive policy. | Backgrounding + screen-lock + projection-revocation endurance drill. | **DEVICE PENDING** |
| **L3** | `DeviceVitals.kt` header docs, `AudioEncodedProgress`, `AudioDeliveryHealth` | End-to-end A/V sync offset is not client-measurable; only proxies shown. Consequence: no false sync claim, but no verified sync certification. | Keep proxy labeling; verify audibly on device. | 30-minute mic/game audio alignment listen test. | **Safe now / DEVICE PENDING** |
| **L4** | `rtmp-transport/src/test/.../TcpTunneledSocketTest.kt` | One historical JVM flake in `51571923042`; clean runs and `51697051788` passed. Consequence: non-deterministic test noise, not a production defect. | Monitor, do not weaken or delete the test. | Repeated authoritative CI JVM runs when authorized. | **PASSED at `43e0551`** |

---

## 9. Phase 9 — Consolidated readiness verdict

**Verdict: `NOT READY`**

### What is genuinely complete and verified
- **Source audit (Phases 1–8):** actual source and call sites inspected for thermal path, both encoder topologies, multistream lifecycle/isolation, YouTube/OAuth layers, permissions, device compatibility, and CI triage.
- **Minimal safe fixes committed and pushed at `43e0551`:**
  1. Screenshot startup consent-expiry fix (`cb80945`) — publication-only fingerprint, auth-wait window, rebase after grant.
  2. Fresh battery-proxy evidence guard so stale/`UNKNOWN` battery temperature never flips clean platform thermal evidence to `UNKNOWN` (`43e0551`).
  3. Coherent runtime encoded-FPS actuator `StreamBase.setRuntimeEncodedFpsCap` wired into classic start preparation and T04 governor caps (`43e0551`).
  4. Tightened pre-start thermal/battery/headroom/power-save/low-memory admission (`cb80945`).
- **Hosted verification:** `51697051788` SUCCESS (`verify_only=true`, `skip_emulator=true`) — production and instrumentation compilation, broad Gradle JVM tests, lint, scene render, no failing JUnit XML. Local static discovery: 433 tests, 0 failures, 0 errors; upstream lineage hashes verified.

### What blocks a ready verdict
1. **Physical thermal / encoded-FPS proof absent:** 60→30/15 must be measured at the encoder and receiver on a real device under sustained heat for both shared `MultiRtmpStream` and independent `DualOutputEngine`.
2. **YouTube login / live startup unverified:** OAuth error 10 requires owner Cloud Console Android OAuth client registration; interactive sign-in, real YouTube account connection, broadcast creation/bind/go-live are `OWNER ACTION REQUIRED` / `DEVICE PENDING`.
3. **Multistream physical isolation, background interruption, orientation, audio sync, and endurance unverified** (`DEVICE PENDING`).
4. **Emulator instrumentation never passed**; historical failures must not be relabeled. No APK/AAB built or published per standing owner authorization; Play/privacy/signing sign-off remains open.

### Required owner next steps (no CI loop restarted by this audit)
1. Register the exact `SigningIdentity.oauthClientLine()` in Google Cloud Console and enable YouTube Data API v3; sign in on the target device and confirm the screenshot failure is gone.
2. Authorize a single controlled build/install (or physical-device session) and measure: encoded FPS/receiver rate under 60→30/15 thermal caps, dual-output failure isolation, battery temperature vs OS thermal status/forecast, and background/interruption recovery.
3. Only after those physical measurements, decide whether any conservative `UNKNOWN`-thermal or dual-engine codec-actuator adjustment is warranted, and separately authorize any final release qualification or APK/AAB build.

No credentials, tokens, stream keys, or private signing material appear in this report or were created during the audit.
