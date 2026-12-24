# Phase 03B — Video output clarity and continuity audit (root causes + fixes)

Date: 2026-12-15 (UTC)
Branch: `arena/5d8f3871-mobilegamingstreamer`
Starting HEAD: `e9a108e78c69b0614d3307532cd2c7ab32c14a4a` (Phase 09 APK-only release `v0.5.83`)
Scope: video output sharpness/colour, missing or mislabelled IDR frames, and broadcast stop/pause on silent sockets.
Status: **CODE FIXES APPLIED (COMPLETE in source + local Python harness) / ANDROID COMPILE + DEVICE + RECEIVER VERIFICATION BLOCKED / DEVICE PENDING**.

## Why Phase 03A was not enough — honest assessment

Phase 03A (`docs/PHASE03A_VIDEO_PIPELINE_INTEGRITY.md`) read the production path and fixed one real geometry bug (`OutputGlProgram` top-left → bottom-left `glViewport` conversion), but then classified almost every quality and continuity category as `PARTIAL — DEVICE PENDING` and treated structural inspection as verification. Two of its claims were wrong and are corrected here:

1. It claimed "RootEncoder `VideoEncoder` additionally sets BT.709 VUI". In this checkout `forceBt709Color` defaults to `false` in `rootencoder-encoder/src/main/java/com/pedro/encoder/video/VideoEncoder.java:88` and is **never enabled** by the app. Neither encoder path requested BT.709 colorimetry.
2. It stated "No demonstrated packetization/delivery defect" without testing access units containing in-band parameter sets or leading AUD/SEI NALs. `H264Packet` had a real IDR-dropping defect (03B-1 below).

No prior phase had a local screen recording, an RTMP receiver capture, or a YouTube receiver recording; therefore no phase could establish that visible blur, pixelation, cuts, or pauses were *fixed*. This report does not claim that device-level symptoms are resolved — it documents concrete code defects found by reading the real path, fixes applied with deterministic reproductions, and the exact evidence still required.

## Issues found and fixes applied

| ID | Symptom explained | Concrete root cause | Fix applied and why | Status |
|---|---|---|---|---|
| **03B-1** | Sudden "pixel cut", macroblock corruption, frozen/black flashes at keyframe cadence | `H264Packet.createFlvPacket()` inspected only `nals[0]` for IDR and returned immediately when that NAL was SPS/PPS (`rtmp-transport/.../H264Packet.kt`). MediaCodec access units that start with AUD/SEI/SPS/PPS before the IDR slice were either dropped entirely or tagged as inter frames (0x27), so receivers could not decode the IDR. | Filter SPS/PPS NALs individually (they are redundant with the AVCC sequence header), scan **all** remaining picture NALs for IDR (NAL type 5) or `info.isKeyFrame`, and emit the remaining NALs in order. Sequence header is emitted only once there is a picture. | **COMPLETE (source + harness)**; live receiver proof **DEVICE PENDING** |
| **03B-2** | Soft/shimmering edges, blocky blurred bands, unstable fine text at 1080p/1440p | Every active fragment shader declared `precision mediump float`. On FP16 fragment precision (10-bit significand), UV spacing near 1.0 is 2^-11 ≈ 0.00049 → 0.53 px at 1080 and 0.70 px at 1440; the separable blur's smallest `stepUV` (~0.00125) quantizes to a few FP16 steps, causing uneven/blotchy background bands and sub-pixel jitter. | Conditional `#ifdef GL_FRAGMENT_PRECISION_HIGH precision highp float; #else precision mediump float; #endif` in the 5 active-path shaders (`DirectSceneGlRenderer`, `OutputGlProgram`, `EnhancedSdrFilterRender`, `camera_fragment.glsl`, `simple_fragment.glsl`). Uses one pass, no CPU/readback, no extra allocation, and keeps the mediump fallback for GPUs without highp. | **COMPLETE (source + harness)**; rendered visual proof **DEVICE PENDING** |
| **03B-3** | Uneven/over-smeared blurred portrait bands | `DirectSceneGlRenderer.render()` computed blur pass-1 `blurX = blurRadiusFraction * min(w,h) / sw / 4`, using the **capture** width `sw`, while pass-2 `blurY` divided by output `height`. Pass 1 stretches source UV across `cover.width` FBO pixels, so the true horizontal radius was `radiusPx * cover.width / sw`. For a 16:9 capture covering a 1080×1920 portrait frame, horizontal blur was ~3.16× the vertical radius (also depended on capture resolution). | Extracted pure `DirectSceneBlur.radiusPixels()` / `stepUv()`; pass 1 uses the cover quad's FBO width and pass 2 uses output height, so both axes apply the same radius in output pixels. No extra pass or texture readback. | **COMPLETE (source + harness)**; rendered visual proof **DEVICE PENDING** |
| **03B-4** | Washed/incorrect colour and soft/macroblocked gameplay on motion | Two different encoder configurations: classic `MultiRtmpStream` → RootEncoder `VideoEncoder` used CBR but never enabled `forceBt709Color(true)` (defaults false), while dual `OutputPipeline` used VBR with no `KEY_COLOR_*` keys and sent raw hardware SPS/PPS. Hardware encoders commonly default to BT.601/SMPTE170M for 720p/1080p, so receivers decode YUV with the wrong matrix; VBR can starve bitrate on static→motion transitions. | Classic path: call `stream.forceBt709Color(true)` before `prepareVideo`. Dual path: shared `configureVideoFormat()` sets BT.709 color standard/transfer/limited range (API 24+), `applyBitrateMode()` selects CBR when the chosen hardware codec advertises it (VBR fallback), and cached SPS VUI is patched to BT.709 via the existing `SpsColorPatcher` before `setVideoInfo`. Aligns both paths without changing bitrate targets, resolution, or FPS. | **COMPLETE (source + harness)**; SPS VUI / received colour proof **DEVICE PENDING** |
| **03B-5** | "Stop/pause" broadcast ending after brief uplink stalls, requiring fresh screen-capture consent | `StreamConnectionPolicy.STREAM_STALL_TIMEOUT_MS = 20_000` + `WatchdogAction.STOP_STALLED` called `stopBroadcast(STALL_STOP)` directly when socket bytes stopped for 20 s. The existing bounded socket-only `StreamRecoveryDriver` (5 attempts, 2–30 s backoff, 120 s episode) was only entered on `onConnectionFailed`, never on socket-write silence — a TCP socket that stayed open but stopped draining killed the session and discarded MediaProjection consent. | `STOP_STALLED` now calls `recoveryDriver.onConnectionFailed("socket_write_silence", ...)` first, reusing the existing bounded policy (non-terminal reason, `retryPending` dedupe, `MAX_ATTEMPTS`, `OVERALL_TIMEOUT_MS`, `reTry` + keyframe request on the socket only). Only budget exhaustion stops the broadcast; capture, encoders, mixer and consent are untouched on the retry path. | **COMPLETE (source + harness)**; network recovery proof **DEVICE PENDING** |

## Diagnosed causes deliberately NOT changed (need device evidence first)

These are real code behaviours that can contribute to the reported symptoms but are intentional, tested design choices. Changing them without device/queue telemetry would be a speculative quality or power regression:

1. **10 FPS idle repeat floor** — `FramePacing.REPEAT_INTERVAL_NS = 100_000_000L` and `OutputFrameClock` use 10 FPS when no fresh capture frame arrives. Static or slow-updating scenes on the dual/direct path therefore repeat at 10 FPS, whereas classic `setForceRender(true, fps)` repeats at the selected profile FPS. This can look like stutter, but `MultistreamCadenceTest.idleClockKeepsLowPowerRepeatFloor`, `OutputClockIsolationTest.staticMinuteHasBoundedWakeCountNotEightMillisecondPolling`, and `idleWaitsForRepeatButRetainedFrameAndAnimationWakeAtTheirDeadline` explicitly pin the low-power floor. Needs a local screen recording vs RTMP capture comparison before any change.
2. **Backlog video withholding** — `VideoBacklogPolicy.highWaterFor(fps) = fps + 47` (~1 s of A/V) withholds video on queue pressure until an IDR arrives and the queue falls to ≤ 25% (~0.25 s); `KeyframeCadence.TARGET_US = 2 s`. On a jittery uplink this produces audio-continues/video-pauses gaps. This is intentional anti-burst protection pinned by `VideoBacklogPolicyTest` and `aLongStallCannotGrowTheQueuePastItsCapacity`. Needs per-destination queue/drop telemetry from the device.
3. **Portrait blurred bands** — `SceneBackground(mode = BackgroundMode.BLUR, blur = 0.55f)` is intentional for vertical scenes (`StudioModels.kt:517,970`; `SceneBackground.kt`): the landscape game fills the portrait canvas softly behind a sharp foreground copy. The Phase 03A screenshot's blurred bands are consistent with this design or YouTube portrait processing; without a local screen recording + RTMP recording they cannot be attributed. 03B-3 fixes blur *asymmetry/quantization*, not the deliberate background blur itself.
4. **Mailbox age cutoff** — `OutputFrameMailbox.MAX_AGE_NS = 250 ms` drops frames whose producer-to-consumer path exceeds 250 ms on independent GPU outputs, which can cause cuts under heavy GPU/thermal load. Needs device GPU-fence wait evidence.

## Regression tests added

- `scripts/test_phase03b_video_clarity.py` — **11 tests, 11 passed**: deterministic baseline-vs-fixed reproductions of in-band SPS/PPS + IDR dropping, AUD/SEI + IDR mislabelling, parameter-set-only frames, plain IDR/P-slice invariance, portrait blur radius asymmetry, FP16 UV quantization at 1080p/1440p, conditional-highp presence in all 5 shaders, BT.709/CBR wiring on both encoder paths, and bounded socket-only recovery for silent-socket stalls.
- `app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/DirectSceneBlurTest.kt` — 3 pure-Kotlin tests (radius from short edge, equal horizontal/vertical output-pixel radius on portrait canvas, zero/degenerate span safety).
- `rtmp-transport/src/test/java/com/pedro/rtmp/flv/video/H264PacketAccessUnitTest.kt` — 4 JVM tests exercising the real `H264Packet` with synthetic Annex-B access units (in-band SPS/PPS + IDR, leading AUD/SEI + IDR, parameter-set-only, plain inter frame).
- `rtmp-transport/upstream-manifest.json` — updated `localSha256` for the deliberately adapted `H264Packet.kt` and documented the Phase 03B adaptation; upstream hash unchanged.

## Local validation (exact counts)

| Check | Result |
|---|---|
| `scripts/test_phase03b_video_clarity.py` | **11 / 11 OK** |
| Full `python3 -m unittest discover -s scripts -p 'test_*.py'` | **433 discovered / 424 passed / 0 failed / 9 BLOCKED** (the same 9 `SystemExit: Missing local JVM/Kotlin compiler` loader errors) |
| `scripts/verify_rtmp_transport.py` | **PASS** — `68 exact + 8 adaptations` |
| `scripts/verify_rootencoder_lineage.py` (encoder + library) | **PASS** — `147 exact + 2 adaptations`, `76 exact + 2 adaptations` |
| `scripts/verify_scene_engine_upstream.py`, `scripts/check_duplicate_imports.py` | **PASS** |
| `git diff --check` | **PASS** |
| Kotlin/JVM compilation and the 7 new Kotlin regression tests | **BLOCKED** — no local `java`/`kotlinc`/Android SDK/Gradle; global CI freeze (no workflow dispatch/rerun authorized) |

## Evidence still required (DEVICE PENDING / BLOCKED)

To attribute the user-visible symptoms and close these gates, capture on the target device with a fixed 5–10 minute gameplay scene:
1. **Local screen recording** (Android screen recorder) during a live stream — separates capture/composition from encoding/delivery.
2. **RTMP receiver capture** (`ffprobe` + saved MP4 from a local/LAN RTMP receiver) — actual resolution, `r_frame_rate`/`avg_frame_rate`, achieved bitrate, `pix_fmt`, `colour_primaries`/`color_transfer`/`color_space` (expect BT.709 = 1/1/1), SPS VUI, IDR cadence, PTS monotonicity, and missing-frame gaps.
3. **YouTube landscape vs portrait receiver recording** — separates intentional portrait background blur / YouTube processing from MGS encoding.
4. **Uplink stall drill** — induce a 20–30 s socket-write stall without closing TCP and verify `socket_write_silence` triggers bounded socket-only reconnect (up to 5 attempts / 120 s) instead of terminating MediaProjection consent.
5. **Single vs dual output comparison** — compare classic vs dual encoder colour/bitrate/keyframe behaviour and queue/drop telemetry.

## Scope and non-claims

- No version bump, APK/AAB build, workflow dispatch, PlayRelease task, Google Play submission, or production signing credentials. CI freeze remains active.
- Direct GPU texture-to-encoder path, RootEncoder integration, low-allocation streaming, ABI support, RTMP security hardening, YouTube chat quota controls, session fencing and destination isolation are preserved. No ImageReader/Bitmap/CPU frame copy, no blanket resolution/FPS/bitrate cap, no speculative dependency upgrade.
- **No claim that user-visible blur, pixelation, cuts or pauses are resolved** without the device and receiver recordings above. All physical-device, receiver, thermal, six-hour and 16 KB runtime results remain `DEVICE PENDING` / `MISSING`; Phase 06/07/08 qualification gates remain open.

---

## Phase 03B follow-up — deep framing, quality and diagnostic corrections

Date: 2026-12-15 (UTC)
Starting HEAD: `dc663a1cc97bdf19728d58c36e2654eac502d315`
Branch: `arena/5d8f3871-mobilegamingstreamer`
Status: **CODE CORRECTIONS + LOCAL DETERMINISTIC VALIDATION COMPLETE / ANDROID COMPILE BLOCKED / DEVICE + RECEIVER PENDING**

All five Phase 03B fixes above (`H264Packet` IDR access units, conditional `highp`, `DirectSceneBlur` symmetric radius, BT.709/CBR dual paths, `socket_write_silence` bounded recovery) remain intact and were re-verified.

### New confirmed defects and corrections

| ID | Confirmed source-level defect | Correction implemented and why |
|---|---|---|
| **03B-6** | `OutputPipeline.applyBitrateMode()` guarded CBR at API ≥ 29, while `KEY_BITRATE_MODE` and `CodecUtil.isCBRModeSupported` are available from API 21 (matching classic RootEncoder `VideoEncoder`). API 21–28 devices with CBR-capable encoders stayed on default VBR on the dual path. | Guard lowered to `Build.VERSION_CODES.LOLLIPOP`, with CBR only when the actual codec advertises it and explicit VBR fallback. No bitrate target or FPS cap changed. |
| **03B-7** | Recording and streaming colour metadata disagreed on the classic path: `VideoEncoder.sendSPSandPPS()` patched the streaming SPS VUI to BT.709 when `forceBt709Color(true)`, but `DisplayBase.getVideoData.onVideoFormat()` passed the raw hardware `csd-0` to `recordController` for local MP4 recording. Hardware that ignores `KEY_COLOR_*` produced BT.601 MP4 alongside BT.709 RTMP. | Added `VideoEncoder.isBt709Forced()` and patched `csd-0` via `SpsColorPatcher.patchMediaFormatColorToBt709()` once on format arrival in `DisplayBase`. Both upstream adaptation manifests updated with exact local SHA-256. No per-frame work or frame copy. |
| **03B-8** | Two independent retry budgets were not aligned: `StreamRecoveryDriver` budgets 5 attempts per episode, while `RtmpClient.reTries` decrements monotonically across all reconnects and `shouldRetry()` requires `reTries > 0`. After earlier transient disconnects, a 20 s silent-socket stall could be refused by `reTry()` and stop the session even though the driver had attempts left. | `socketRetrier` / `secondarySocketRetrier` realign the transport's retry budget to the driver's remaining attempts immediately before `reTry()` (`DualRtmpStreamClient.setPrimaryReTries` / `setSecondaryReTries` keep sibling destinations isolated). Socket-only: capture, encoders and MediaProjection untouched. Strict per-episode count/backoff/deadline caps remain. |
| **03B-9** | The exported diagnostic report (`DiagnosticsReport`) had no structured framing/rendering/encoder/transport/audio/health evidence and no explicit separation of local stage event rates from receiver playback FPS or configured vs encoded vs delivered bitrate. | Added typed optional evidence sections to `DiagnosticsReport.Input`, rendered with `NOT AVAILABLE` for missing metrics, explicit boundary lines, and `safe()` redaction on every string field. `PipelineRecording.textReport()` populates them only from real bounded session counters; `PipelineDiagnosticsCard` exposes explicit user-controlled **SAVE TEXT REPORT**. No automatic upload, no high-frequency frame-loop logging. |
| **03B-10** | `PipelineRecording` exported no source/canvas/crop/destination/rotation/scaling/frame-size mismatch or socket-recovery phase/attempt/stalled-time evidence, so a failed destination could not be distinguished from rendering or encoder starvation. | Extended `PipelineRecording.Destination` with framing + recovery fields (allowlisted enum states only), `framing` and `recovery` JSON subobjects, `abi` in header, and bounded enum-only watchdog/recovery events (`STALL_RECOVERY_SCHEDULED`, `STREAM_RETRY_FIRED`, `WATCHDOG_STOP`). `RtmpBroadcastService.publish()` supplies real `OutputTransform.resolveFor()` geometry and driver state. |

### Framing, crop, rotation and viewport audit result

Audited `OutputTransform.kt`, `OutputGlProgram.kt`, `CaptureTextureTransform.kt`, `DualOutputEngine.drawPipeline()`, `DirectSceneGlRenderer.kt`, `DestinationSceneGlRenderer.kt`, `FitMath.place` and `DestinationProfileRules.dimensionsOf`. **No additional geometry defect was demonstrated:** the Phase 03A bottom-left `glViewport` conversion is intact, `FitMath` FILL mirrors FIT correctly, and the top-left crop → bottom-left V flip → `CaptureTextureTransform.compose` chain agrees across 573 deterministic placement checks (14 source/output pairs × 3 modes, 10 pairs × 4 rotations × 3 modes × 4 pan/tilt boundaries, simultaneous multi-aspect destinations, odd canvas dimensions). FIT preserves aspect with symmetric bars (odd remainder <= 1 px per documented half-up rounding), FILL/CROP cover with centred pan/tilt bounded to frame edges, and rotated crop coordinates map back to the original texture without double-swapping dimensions.

Source-level uncertainty (not changed without device evidence): production `DualOutputEngine` always calls `OutputTransform.resolveFor()` with `rotationDegrees = 0`; display/sensor rotation arrives via `SurfaceTexture.getTransformMatrix`. `DirectSceneGlRenderer` computes `aspect = sw/sh` from capture dimensions, so if a producer matrix ever supplies a 90°/270° rotation itself, the blur cover quad's aspect assumption would need device verification. No speculative rotation rewrite was made.

### Foreground / background validation

The background blur quad sets `blurX`/`blurY` through `DirectSceneBlur`; foreground layer quads are drawn with default `blurX = 0f, blurY = 0f`, so the shader's blur branch is bypassed for foreground gameplay. `direct GPU texture → encoder` remains intact; `DirectSceneGlRenderer` has no `ImageReader(` or screen-frame `Bitmap.createBitmap` path before its cached non-capture background helper. Highp conditional precision and symmetric blur radius from Phase 03B remain.

### SPS / colour / bitrate review

`SpsColorPatcher` parses the full SPS VUI before any byte write and returns the original buffer on malformed/truncated/missing-VUI SPS; repeat patching is idempotent (writes constant 1 to primaries/transfer/matrix only when `colour_description_present_flag=1`). H.264 and H.265 branches are intact upstream files. Dual `OutputPipeline` is AVC-only; classic `VideoEncoder` handles both AVC and HEVC when `forceBt709Color(true)`. Recording now uses the same patch before `MediaMuxer.addTrack`.

### Local validation (exact counts for this follow-up)

| Check | Result |
|---|---|
| `scripts/test_phase03b_framing_matrix.py` | **9 / 9 OK** (573 deterministic placement checks + 6 production-source contract tests) |
| `scripts/test_phase03b_video_clarity.py` | **11 / 11 OK** (existing Phase 03B regressions, unchanged) |
| Full `python3 -m unittest discover -s scripts -p 'test_*.py'` | **442 discovered / 433 passed / 0 failed / 9 BLOCKED** (`SystemExit: Missing local JVM/Kotlin compiler`) |
| `verify_rtmp_transport.py`, `verify_rootencoder_lineage.py`, `verify_scene_engine_upstream.py` | **PASS** — `68 exact + 8 adaptations`; `147 exact + 2`, `75 exact + 3`; `48 exact + 17 adaptations` |
| `test_play_privacy_boundaries.py`, `verify_play_signing.py --source`, `verify_streaming_wiring.py`, `check_duplicate_imports.py` | **PASS** — 9/9, 2/2, 9/9 wiring entrypoints, 985 files / 0 duplicate imports |
| `py_compile`, `git diff --check` | **PASS** |
| Kotlin/JVM compilation and new JUnit tests (`OutputFramingMatrixTest`, `PipelineRecordingTextReportTest`, extended `DiagnosticsReportTest`) | **BLOCKED** — no local `java`/`kotlinc`/Android SDK/Gradle; CI freeze |

### Evidence still required (DEVICE PENDING)

Local screen recording, local RTMP receiver capture (`ffprobe` BT.709 VUI/IDR/PTS/bitrate), YouTube landscape vs portrait receiver comparison, silent-socket stall drill, dual-destination isolation under stall, and thermal/6 h runtime remain **DEVICE PENDING / MISSING**. No CI, APK/AAB build, PlayRelease or Play submission was executed.

---

## Phase 03B diagnostics-correction follow-up (six independent-review defects)

Date: 2026-12-15 (UTC)
Starting HEAD: `e8bf9988578159240588e4a7954da06f9262370a`
Branch: `arena/5d8f3871-mobilegamingstreamer`
Status: **SOURCE CORRECTIONS + DETERMINISTIC LOCAL VALIDATION COMPLETE / ANDROID COMPILE BLOCKED / DEVICE + RECEIVER PENDING**

All Phase 03B and prior follow-up production fixes remain intact (`H264Packet` IDR access units, conditional `highp`, symmetric `DirectSceneBlur`, BT.709/CBR parity, `socket_write_silence` bounded recovery, API ≥ 21 CBR guard, classic MP4 `csd-0` BT.709 parity, retry-budget alignment, bottom-left `glViewport`, direct GPU texture-to-encoder path). Six diagnostics defects reported by independent review are corrected below without changing video rendering, encoding or transport policy.

### Exact field meaning, source, freshness and limitations

| Diagnostic field | What it measures / source | Freshness and boundary | Limitation |
|---|---|---|---|
| `selectedWidth`/`selectedHeight`/`selectedFps`/`selectedVideoKbps`/`selectedCodec` | Requested/selected `DestinationProfile` from the session plan | Bound to the published destination slot and session epoch | Configuration only; never proof of encoder output |
| `sourceWidth`/`sourceHeight` | Dual: `DualOutputEngine.diagnosticSourceDimensions()` actual captured frame size. Classic/shared: verified `MediaFormat` canvas from `DisplayBase.diagnosticVideoFormat()`, matching the `VirtualDisplay` created at encoder width/height (API 34 rotation 0) | Published with the same service-session snapshot | Not a display-pixel or receiver measurement; classic source is inferred from the verified virtual-display/encoder canvas, not a separate producer probe |
| `canvasWidth`/`canvasHeight`, `encoderWidth`/`encoderHeight` | Dual: `OutputPipeline.verifiedCanvas()` from `INFO_OUTPUT_FORMAT_CHANGED` (`crop-right/left`, `crop-bottom/top`) fenced to the active encoder generation. Classic: `DisplayBase.diagnosticVideoFormat()` `MediaFormat` dimensions/crop once the codec reports its format | Active codec generation only; `NOT AVAILABLE` until format arrives | Never populated from `selectedWidth/Height`; not receiver decode dimensions |
| `scaling`, `rotationDegrees`, `cropRect`, `destinationRect` | `OutputTransform.resolveFor()` placement for dual destinations only; top-left pixels | Same published snapshot | Classic/shared does not run `OutputTransform`; these remain `NOT AVAILABLE` rather than fabricated |
| `frameSizeMismatch` | `requested != verified` only when both exist | Same published snapshot | `NOT AVAILABLE` while verified canvas is missing |
| `writeFailureCount` | Bounded (max 64), session-scoped count of real `DeliveryStats.Event.WRITE_FAILED` milestones observed for this destination and transport generation, ignoring duplicate timestamps or later non-failure milestones | Reset on session boundary or new transport generation; `NOT AVAILABLE` on stale/foreign snapshot | Counts observed failure milestones, not individual socket syscalls or retries |
| `stalledMs` | `now - DeliveryStats.lastVideoMs` from the destination's own current-generation socket-progress snapshot | Current session/generation and bounded clock-skew check; `NOT AVAILABLE` before any confirmed video write or on stale generation | Audio-only progress (`lastAudioMs`, `audioPackets`) never resets video stall; `0` means a fresh video write, not receiver playback |
| `verifiedCodec` / `encoder` identity | `MediaFormat.KEY_MIME` from `DisplayBase`/`OutputPipeline` plus observed AVC SPS (NAL 7 / `0x67`) or HEVC VPS (`0x40`) header from real parameter-set callbacks, published via bounded `VideoPipelineProbe` fields | Current session; `NOT AVAILABLE` when no codec-output/parameter-set evidence exists | AVC/H.264 and HEVC/H.265 are the only allowed identities; never inferred from `VideoCodec.H264` default or requested profile; no codec-name leakage or device strings |
| `encodingStatus`, `packetProgress` | Lifecycle: `StreamBase.isAudioEncoderRunning()` / `DualOutputEngine.diagnosticAudioLifecycle()` (`AudioEncoder.isRunning`); packet progress: `AudioEncodedProgress.State` from real AAC codec output plus `DeliveryStats.audioPackets` | State sample ≤ 15 s old | Separate states: `encoder active, packets confirmed`, `encoder initialized, no packet progress`, `encoder packets progressing`, `encoder stopped / not active`, `NOT AVAILABLE`. MediaProjection consent alone never proves an active encoder; no PCM-to-AAC lineage, audibility or A/V sync proof |
| `configuredBitrateBps` | Requested video bitrate × 1000 | Current selection | Configuration command only |
| `encodedBitrateBps` | Latest valid compressed codec-output window (`EncoderOutputEvidence.Window.bitrateBps`) from `AsiCoordinator` `executedBitrates`, selected by newest `endMs` with `commandSubmittedAtMs` tie-break | ≤ 15 s old, positive finite, matching ASI session id and encoder generation, no future timestamp; `NOT AVAILABLE` otherwise | Never a bitrate setter command, target readback, causality proof or receiver throughput |
| `deliveredBitrateBps` | `DeliveryStats.video5.bitrateBps` socket bytes written for this destination | Current transport generation | Local socket writes, not receiver throughput |

All free-text fields pass through `sanitizeDiagnosticText` both at `publish()` and render time; fixed enum/numeric allowlists prevent RTMP URLs, stream keys, tokens, credentials or private headers from entering either JSON or plain-text exports. Export remains explicit user-triggered (`SAVE JSON REPORT`, `SAVE TEXT REPORT`, user-shared intent); no automatic upload or background export.

### Corrections applied

1. **Framing evidence**: added classic/shared verified `DisplayBase.diagnosticVideoFormat()` and shared `MediaFormat` MIME, dual per-destination `OutputPipeline.verifiedCanvas()`/`activeEncoderGeneration()`, and per-destination source/verified canvas/resolved placement in `RtmpBroadcastService.publish()`. `canvasWidth/Height` is genuine codec evidence only; `DiagnosticsReport.FramingEvidence.isolatedDestination = true` isolates per-output geometry from any multi-destination blend.
2. **Video stall duration**: `DiagnosticEvidence.videoStallMs()` uses `DeliveryStats.lastVideoMs` from the correct destination snapshot, checks session and generation freshness, rejects no-video-progress as `NOT AVAILABLE`, and is never reset by `lastAudioMs`/`audioPackets`. Primary and secondary are computed independently.
3. **Write failure evidence**: `DiagnosticEvidence.WriteFailureCounter` counts real `WRITE_FAILED` milestones per destination/transport generation with bounded capacity and session reset, replacing the fabricated 0/1 `failure` flag.
4. **Actual codec identity**: removed hardcoded `codec = "avc"`. `DiagnosticEvidence.videoStallMs`-adjacent `codecEvidence()`/`describeCodec()` allow only `avc (H.264)` and `hevc (H.265)` from verified MIME/parameter-set evidence; requested codec is labelled `selected ... (encoder unverified)` when unverified, or `NOT AVAILABLE` when absent.
5. **Audio encoder status**: removed `projectionActive`-derived `"active session"`. Real `AudioEncoder.isRunning()`/`StreamBase.isAudioEncoderRunning()` and `AudioEncodedProgress.State` feed distinct lifecycle/packet-status strings with ≤ 15 s freshness; stale-session state is `NOT AVAILABLE`.
6. **Encoded bitrate selection**: replaced `lastBitrateCommands.firstOrNull()` with `DiagnosticEvidence.latestEncodedBitrateBps()`, sorting by newest `endMs`, enforcing timestamp/session/encoder-generation freshness and rejecting non-finite, zero or negative values; configured commands are never presented as measured output.

### Local validation (exact counts)

| Check | Result |
|---|---|
| `scripts/test_phase03b_framing_matrix.py`, `scripts/test_phase03b_video_clarity.py` | **9/9 OK**, **11/11 OK** (regressions intact) |
| Full `python3 -m unittest discover -s scripts -p 'test_*.py'` | **442 discovered / 433 passed / 0 failed / 9 BLOCKED** (`Missing local JVM/Kotlin compiler`) |
| `verify_rtmp_transport.py`, `verify_rootencoder_lineage.py`, `verify_scene_engine_upstream.py` | **PASS** — 68 exact + 8 adaptations; 147 exact + 2 and 75 exact + 3; 48 exact + 17 adaptations |
| `verify_play_signing.py --source`, `verify_streaming_wiring.py`, `check_duplicate_imports.py` | **PASS** — 2/2, 9/9 entrypoints, 988 files / 0 duplicate imports |
| `py_compile`, `git diff --check` | **PASS** |
| New/extended Kotlin JUnit tests (`DiagnosticEvidenceTest`, `PipelineRecordingCorrectionTest`, `PipelineRecordingTextReportTest`, `DiagnosticsReportTest`) | **BLOCKED** — no local `java`/`javac`/`kotlinc`, Android SDK or Gradle; CI freeze |

### Evidence status

Local encoder/capture/socket evidence is now separated in the exported report from receiver playback evidence (`receiver FPS NOT AVAILABLE`). Receiver decode settings, actual user-visible blur/cut/stop/pause resolution, device/receiver playback, thermal, six-hour and 16 KB runtime remain **DEVICE PENDING / MISSING / BLOCKED**. No Phase 03B full validation or "video output fixed" claim is made from source-level checks.

---

## Phase 03B final diagnostics correction (four independent-review defects on `b7fc914`)

Date: 2026-12-15 (UTC)
Starting HEAD: `b7fc9145c5d6c05b8b7ec67aca9cb24daccd388a`
Branch: `arena/5d8f3871-mobilegamingstreamer`
Status: **SOURCE CORRECTIONS + DETERMINISTIC LOCAL VALIDATION COMPLETE / ANDROID COMPILE BLOCKED / DEVICE + RECEIVER PENDING**

All Phase 03A/03B production video pipeline fixes from `dc663a1`, `e8bf998` and `b7fc914` remain intact. Four lifetime/freshness/honesty defects in the diagnostics layer are corrected below; no rendering, encoding or transport policy was changed.

### Four corrections

1. **Persistent write-failure counter lifetime** — `RtmpBroadcastService` now owns `DiagnosticEvidence.DestinationFailureLedger(3)` across the service session; `DiagnosticEvidence.WriteFailureCounter` tracks `sessionEpochMs` and `transportGeneration` separately, counts only strictly newer `WRITE_FAILED` milestones (never duplicate observations of the same timestamp), resets on a genuinely new session or transport generation, rejects stale callbacks, and keeps primary, secondary and extra destinations isolated. `reset()` runs when no active session matches.
2. **Codec-evidence session freshness** — `VideoPipelineProbe.CodecIdentityEvidence(generation, formatMime, formatWidth, formatHeight, formatCodecName, parameterSetCodec)` replaces the global mutable MIME/parameter-set fields. `configure()`, `clearCodecIdentity()`, `beginCodecGeneration()`, `DisplayBase.stopStream()`, `StreamBase.prepareVideo()`/`release()`, `DualOutputEngine.startLocked()`/`releaseInternal()` and `OutputPipeline.switchToCandidateCodec()` all clear or advance the generation. Every `recordVideoFormat()` and `recordObservedParameterSetCodec()` call site now passes its encoder/capture generation; late callbacks from retired generations are ignored. `DisplayBase.diagnosticVideoFormat(generation)` returns null unless the generation matches. Requested/selected codec never becomes verified codec; missing current-session evidence prints `NOT AVAILABLE`.
3. **Classic source-dimension honesty** — classic/shared `sourceWidth`/`sourceHeight`, `scaling`, `rotationDegrees`, `cropRect` and `destinationRect` are now `NOT AVAILABLE` because no independent producer-source measurement exists. Verified codec canvas remains in `canvasWidth`/`canvasHeight`/`encoderWidth`/`encoderHeight` with `sourceDimensionsBasis = CODEC_CANVAS_ONLY` and `geometryEvidenceBasis = CODEC_CANVAS_ONLY`. Dual-output producer-measured placements retain `PRODUCER_MEASURED` basis; no placement is ever generated from substituted codec canvas dimensions.
4. **Real transport-generation comparison** — `OutputPipeline.diagnosticTransportGeneration()`, `DualOutputEngine.diagnosticTransportGeneration(slot)` and `MultiRtmpStream.diagnosticTransportGeneration(slot)` expose the authoritative expected generation per destination. `DiagnosticEvidence.generationMatch(snapshot, expected)` returns `MATCH`, `MISMATCH` or `UNKNOWN` (never defaults to true) and is separate from `sessionMatches`. Stale delivery snapshots, failure milestones, video/audio progress, `stalledMs`, `writeFailureCount`, `deliveredBitrateBps` and audio `packetProgress` are rejected; primary, secondary and extra destinations have independent generation state.

### Exported evidence layers

The plain-text report now explicitly separates: requested configuration, selected configuration, verified codec/canvas evidence (`CODEC_CANVAS_ONLY` or `PRODUCER_MEASURED` basis), producer-measured geometry (`NOT AVAILABLE` on classic/shared), local encoder/capture evidence, transport delivery evidence (with `transport generation MATCH/MISMATCH/UNKNOWN`), and receiver playback evidence (`receiver FPS NOT AVAILABLE`). Unknown values remain `NOT AVAILABLE`; local measurements are never presented as receiver proof.

### Local validation (exact counts)

| Check | Result |
|---|---|
| `scripts/test_phase03b_framing_matrix.py`, `scripts/test_phase03b_video_clarity.py` | **9/9 OK**, **11/11 OK** |
| Full `python3 -m unittest discover -s scripts -p 'test_*.py'` | **442 discovered / 433 passed / 0 failed / 9 BLOCKED** (`Missing local JVM/Kotlin compiler` or missing Kotlin 2.2.20/JDK) |
| `verify_rtmp_transport.py`, `verify_rootencoder_lineage.py`, `verify_scene_engine_upstream.py` | **PASS** — 68 exact + 8 adaptations; 147 exact + 2 and 75 exact + 3; 48 exact + 17 adaptations |
| `verify_play_signing.py --source`, `verify_streaming_wiring.py`, `check_duplicate_imports.py` | **PASS** — 2/2, 9/9 entrypoints, 988 files / 0 duplicate imports |
| `py_compile`, `git diff --check` | **PASS** |
| New/extended Kotlin JUnit tests (`DiagnosticEvidenceTest` 9, `PipelineRecordingCorrectionTest` 5, `PipelineRecordingTextReportTest`, `DiagnosticsReportTest`) | **BLOCKED** — no local `java`/`javac`/`kotlinc`, Android SDK or Gradle; CI freeze |

### Remaining limitations

Android build qualification and physical-device/receiver acceptance remain separate and **BLOCKED / DEVICE PENDING**. No Phase 03B full validation, user-visible blur/cut/stop/pause resolution, or "video output fixed" claim is made from source-level checks.

---

## Phase 03B final two-defect correction (on `c3760bb`)

Date: 2026-12-15 (UTC)
Branch: `arena/5d8f3871-mobilegamingstreamer`
Status: **SOURCE CORRECTIONS + DETERMINISTIC LOCAL VALIDATION COMPLETE / ANDROID COMPILE BLOCKED / DEVICE + RECEIVER PENDING**

All Phase 03A/03B video pipeline fixes and the prior four diagnostics corrections remain intact. Two independent-review defects are corrected:

### Defect 1 — all 8 destinations have independent, stable failure counters

- `DiagnosticEvidence.DestinationFailureLedger` now defaults to `CustomDestinationPolicy.MAX_DESTINATIONS` (8) and is keyed by authoritative 1-based destination slot `1..8`, not list position. Invalid indices return `null` (`NOT AVAILABLE`) rather than clamping into another destination's counter.
- `RtmpBroadcastService` constructs the ledger with `CustomDestinationPolicy.MAX_DESTINATIONS` and maps statuses through `buildDiagnosticDestinations()`: primary → slot 1 / transport 0, secondary → slot 2 / transport 1, extras → `ExtraOutputSlot.index + 3` / `ExtraOutputSlot.index + 2`. Extra counters follow the engine-assigned stable index even if outputs are added, removed or reordered, and never alias by list ordering.
- `PipelineRecording.publish()` now accepts up to `MAX_DESTINATIONS` (8) instead of truncating to 3, and every destination's failure count, `generationMatch`, stall, recovery and framing are reported independently.
- Genuine session boundaries reset the ledger (`startBroadcast` and inactive `publish()`), never ordinary diagnostics publications. Session epoch, authoritative transport generation, strict `WRITE_FAILED` timestamp deduplication and stale-callback rejection are preserved.

### Defect 2 — classic/shared codec generation initialized before callbacks

- Classic/shared lifecycle traced: `RtmpBroadcastService` creates `MultiRtmpStream` (extends `StreamBase`, NOT `DisplayBase`), calls `StreamBase.prepareVideo(...)` → `videoSource.init(...)` → `beginDiagnosticCodecGeneration()` → `glInterface.setEncoderSize(...)` → `videoEncoder.prepareVideoEncoder(...)`, then `startStream()` → `startStreamImp()` / `startEncoders()` → encoder/GL surface, which trigger `GetVideoData.onVideoInfo` / `onVideoFormat`; reset via `resetVideoEncoder()`, stop via `stopStream()`, release via `release()`. The committed `c3760bb` called `display?.diagnosticVideoFormat(generation)` on `MultiRtmpStream`, but that method existed only on the parallel `DisplayBase` class, so classic/shared MIME/canvas evidence was unavailable.
- `VideoPipelineProbe.newCodecGeneration()` issues a monotonic, unique positive generation and clears previous evidence atomically. `configure(true)` (explicit mid-session report start) preserves the active generation's verified evidence; `configure(false)`, `clearCodecIdentity()` and `stopStream()`/`release()` clear it.
- `StreamBase` (the actual classic/shared owner) now exposes `diagnosticVideoFormat(generation)` and `diagnosticCodecEvidenceGeneration()` bound to its authoritative `diagnosticCodecGeneration`, records MIME/canvas in `GetVideoData.onVideoFormat` only for that positive generation, and uses `newCodecGeneration()` at `prepareVideo`, clears/begins fresh generations in `stopStream()` and `resetVideoEncoder()`, and clears on `release()`.
- `DisplayBase` (parallel upstream display owner) calls `beginCodecEvidenceGeneration()` **before** `videoEncoder.prepareVideoEncoder(...)`, clears on failed preparation, refreshes on `resetVideoEncoder()` success, and clears on `stopStream()`. Its `onVideoFormat` and `onVideoInfo` fence observations to the current positive `codecEvidenceGeneration`, rejecting retired callbacks; `diagnosticVideoFormat(generation)` returns the format only for the exact current generation. Dual-output generation behavior is unchanged.

### New regression tests and local results

- `DiagnosticEvidenceTest` (10 tests): adds `everySupportedDestinationSlotHasAnIndependentPersistentCounter` covering slots 1–8, duplicates, two failures, generations, session reset, stale callbacks and cross-slot isolation.
- `ClassicCodecGenerationTest` (5 tests): unique generation issuance, stale callback rejection, mid-session `configure(true)` preservation, stop/restart non-inheritance, `DisplayBase`/`StreamBase` lifecycle source pins, and ledger-capacity/stable-extra-slot source pins.
- `PipelineRecordingCorrectionTest` (7 tests): adds 8-destination report isolation and current-generation classic MIME/canvas evidence with `NOT AVAILABLE` producer source.
- Local Python checks repeated unchanged: framing matrix 9/9, clarity 11/11, privacy 12/12, full discovery **442 / 433 passed / 0 failed / 9 BLOCKED**, upstream lineage/manifest PASS, transport/scene-engine/signing/wiring/duplicate-import PASS, `py_compile` and `git diff --check` PASS.
- Kotlin/JVM and Android compilation/tests remain **BLOCKED** locally (no JDK/Kotlin/Gradle/Android SDK; CI freeze). Device and receiver acceptance remain **DEVICE PENDING / MISSING**; Phase 03B is not declared complete.

---

## Phase 03B final source closure (on `7090f2d5`, 2026-12-15)

Detailed fresh post-implementation audit, second defect matrix, closure answers and acceptance procedure: [`PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT`](PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT.md).

Implemented source closure (uncommitted at audit time; no CI, APK/AAB build, version bump or Play submission):

- **Lifecycle ownership**: `CodecCallbackOwnership` fences all four async `MediaCodec.Callback` methods and synchronous drain in `BaseEncoder`; `StreamBase`/`DisplayBase` clear/begin owner-scoped generations on every prepare/reset/stop/release failure path; replacement generation is established by `DiagnosticCodecGenerationHook` before `restart()`.
- **Unified evidence registry**: `VideoPipelineProbe` now owns one monotonic allocator and one owner-scoped registry under `lock`; classic `StreamBase`, `DisplayBase` and every dual `OutputPipeline` share it; `configure(true/false)` never erases live evidence and teardown never erases another owner. `MultiRtmpStream` uses only its own owner generation and clears `latestVideoInfo` on retirement.
- **Dual ownership**: `OutputPipeline` establishes evidence before codec start/drain, fences format and parameter-set evidence inside `codecControlLock`, clears on retirement; `DualOutputEngine` resolves shared destinations to their group leader owner.
- **Video-specific stall detection**: `VideoStallDetector`, `OutputProgressWatchdog`, `DualOutputEngine`, `StreamHealthMonitor`, `ExtraOutputSlot` and `RtmpBroadcastService` use `DeliveryStats.generation()` + `lastVideoMs`/`lastAudioMs` only; audio-only traffic cannot mask a video-only stall; watchdog state is pruned; failure counters are keyed on `activeSessionToken`. All socket-clock timestamps now share `SystemClock.elapsedRealtime()`.
- **Honest geometry**: active `OutputTransform.Placement` from `OutputGlProgram.draw` (dual) and actual `DirectSceneGlRenderer` drawn pixels or `NOT_AVAILABLE` (classic/shared); no hypothetical geometry.
- **GPU/OES qualification source**: new `Phase03BSharpForegroundGpuTest` covers sharp foreground over intentional blurred background, portrait/landscape/aspect changes, changing OES frames, scene replacement and output retirement.
- **Local validation**: framing 9/9, clarity 11/11, privacy 12/12, full Python discovery **442 / 433 passed / 0 failed / 9 BLOCKED**, upstream manifest lineage 146+4 / 75+3 / 68+8 / 48+17, signing/wiring/duplicate-import checks, `py_compile` and `git diff --check` PASS. New JVM behavioural tests (`CodecCallbackOwnershipTest`, `VideoStallDetectorTest`, `OutputProgressWatchdogTest`) and Android instrumentation are written but **BLOCKED** from compilation/execution locally.

`SOURCE` closure is complete; `ANDROID QUALIFICATION` is BLOCKED, `PHYSICAL DEVICE` is DEVICE PENDING and `RECEIVER PLAYBACK` is MISSING. No "video output fixed" claim is made.

### Final callback retirement race correction (on `a8326d7`)

Independent Stage E review found two `BaseEncoder` retirement races: (A) callbacks entering after `stop()` began but before `callbackOwnership.retire(codec)` could pass `owns()` during `stopImp()`, and (B) callbacks admitted just before retirement could continue into `sendBuffer`/`formatChanged`/`queueInputBuffer` after retirement and `join(500)` timeout. Corrected with a two-phase execution lease fence in `CodecCallbackOwnership` and `BaseEncoder`: `beginRetirement(codec)` at stop entry, unblock and `awaitQuiescence` before codec release, per-callback `beginExecution`/`endExecution` leases with `isActive` downstream re-checks, and `reloadCodec` only after lease release and ownership re-check. Added `BaseEncoderCallbackRetirementTest` (6 Android instrumentation cases exercising actual `BaseEncoder` async/synchronous dispatch and concurrent stop) and expanded `CodecCallbackOwnershipTest` (9 JVM cases). Full trace, Stage C/D re-audit and Stage E reassessment: [`PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT`](PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT.md#final-callback-retirement-race-correction-on-a8326d7). `SOURCE` COMPLETE; `ANDROID QUALIFICATION` BLOCKED, `PHYSICAL DEVICE` / `RECEIVER PLAYBACK` PENDING.

### Full lifecycle and race verification correction (on `40ad3dd`, 2026-12-15)

The stricter lifecycle boundary requires that no callback or synchronous drain operation belonging to a retired codec can access released codec resources, forward stale video/audio/format data, or trigger recovery against a replacement codec. Source review of `40ad3dd` found four remaining defects, now corrected:

- **Teardown ordering**: `stopImp()` (which releases `VideoEncoder.inputSurface` and clears lineage) ran BEFORE quiescence; now `stopImp()` and `codec.flush()`/`stop()`/`release()` execute only inside `completeTeardown()` after all admitted operations have exited.
- **Fail-closed quiescence**: `awaitQuiescence()` was `void` and ignored `TIMED_OUT`/`INTERRUPTED`; now returns explicit `QUIESCENT`, `TIMED_OUT` or `INTERRUPTED`, preserves the interrupt flag, reports cleanup status honestly via `getLastTeardownResult()`, and hands non-quiescent or re-entrant teardown to one daemon cleanup thread (no unbounded wait on Android lifecycle/callback threads; `join(500)` is not correctness proof).
- **Synchronous dequeue lease**: `getDataFromEncoder` previously performed `dequeueInputBuffer`/`dequeueOutputBuffer` before acquiring a lease; now a single lease covers the entire drain (all synchronous `MediaCodec` operations) and prevents new drain operations after retirement.
- **Re-entrant stop**: `awaitQuiescence()` excluding the caller thread was NOT a safe re-entrancy fix; now `hasActiveExecution(Thread)` defers teardown until the callback's own lease ends, and replacement registration serializes with deferred cleanup so stale cleanup cannot destroy a replacement codec. `reloadCodec` and `VideoEncoder.setParameters` paths are generation-bound by leases.

`CodecCallbackOwnershipTest` expanded to 12 JVM cases and `BaseEncoderCallbackRetirementTest` to 16 deterministic Android instrumentation cases with entry, retirement-start (`onRetirementStarted`) and release/teardown observations and bounded waits. **Classification**: Python/static checks PASS (442 discovered / 433 passed / 0 failed / 9 compiler-blocked; framing 9/9, clarity 11/11, privacy 12/12, wiring/lineage/manifests/git diff --check PASS), but all JVM and Android instrumentation race cases are **BLOCKED / NOT EXECUTED** (no local JDK/Kotlin/Gradle/Android SDK; no CI dispatch). Python simulations and static pins are NOT behavioural proof of Android `MediaCodec` safety. `SOURCE` is **PARTIAL / IN PROGRESS** (the earlier COMPLETE line above is superseded); `ANDROID QUALIFICATION` **BLOCKED / NOT RUN**; `PHYSICAL DEVICE` and `RECEIVER PLAYBACK` **NOT RUN / PENDING**. No crisp/stable/continuous video-quality claim.

### Final recovery / reset deadlock correction (on `ea28af6`, 2026-12-15)

At `ea28af6`, `BaseEncoder.reloadCodec()` held an execution lease while calling `reset()` → `stop(false)` → `deferTeardown`, and `setCallback()` → `ensureRetirementSettled()` then waited for that deferred cleanup, producing a circular wait that could fail replacement preparation. Corrected with two-stage generation-bound recovery ownership:

1. **Stage 1 (under short lease)**: validate exact failing `(MediaCodec, generation)`, apply transient/recoverable/`CodecErrorCallback` policy and `canReset()` budget, and atomically reserve recovery ownership once per failing generation (`recoveryReservedGeneration`).
2. **Lease release**: `endExecution(lease)` in `finally` before any teardown wait.
3. **Stage 2 (one bounded daemon recovery owner, no lease)**: revalidate `codec`, generation, `stopEpoch`, `closed` and teardown state under `teardownLock`, transfer teardown ownership (`teardownClaimedByRecovery`) so application stop/release cannot interleave, call `reset()` → `stopForReset()` → prepare replacement → register new generation before any callback/configure/start, and re-check `stopEpoch`/`closed` afterwards to tear down a replacement if stop/release won the race. `BaseEncoder.release()` closes the encoder to automatic recovery and is wired into `StreamBase.release()`/`DisplayBase.release()`.

Failure states are honest via `getLastRecoveryResult()`; preparation failure cleans any partial codec and leaves no active generation. `ensureRetirementSettled()` fails closed on a caller holding an active lease. Added `BaseEncoderRecoveryLifecycleTest` (12 deterministic Android instrumentation cases) and 3 additional `CodecCallbackOwnershipTest` JVM cases.

**Classification**: Python/static checks PASS (442 / 433 passed / 0 failed / 9 compiler-blocked; framing 9/9, clarity 11/11, privacy 12/12, lineage 145+5 / 75+3, wiring/manifests/git diff --check PASS), but all JVM and Android instrumentation cases remain **BLOCKED / NOT EXECUTED** locally (no JDK/Kotlin/Gradle/Android SDK; no CI dispatch). `SOURCE`: **PARTIAL / IN PROGRESS**; `ANDROID QUALIFICATION`: **BLOCKED / NOT RUN**; `PHYSICAL DEVICE` and `RECEIVER PLAYBACK`: **NOT RUN / PENDING**. No crisp/stable/continuous video-quality claim.

### Final source-closure correction (on `e655e23`, 2026-12-15)

Independent review of `e655e23` found a `stopForReset()` quiescence lock-holding risk (B1), instrumentation compile defects (B2), an incorrect post-retirement ownership assertion (B3), and a recovery executor lifecycle leak after successful recovery (B4). The fresh full audit additionally found and corrected a dual-epoch finalization hazard (D-A40: concurrent early-returning `stop()` invalidating its own teardown) and a partial-codec leak on prepare failure (D-A41: `releaseUnpreparedCodec` in `VideoEncoder`/`AudioEncoder` catches).

Production lock order is now strictly acyclic: `teardownLock` is held only for short reservation and finalization state mutations — NEVER across quiescence waits, thread joins, executor termination or deferred cleanup; `recoveryLock` is held only briefly for generation reservation; the `CodecCallbackOwnership` monitor is released during `wait()`. Teardown finalization revalidates codec identity, post-generation, `stopEpoch` and ownership before clearing state. Recovery uses monotonic per-generation reservation (`recoveryReservedGeneration`), `recoveryEpoch` invalidation, and one bounded daemon recovery executor that is shut down when idle (`activeRecoveryTasks == 0`) and recreated on demand under `teardownLock`; rejected submissions deterministically yield `RECOVERY_EXECUTOR_REJECTED`.

`BaseEncoderRecoveryLifecycleTest` expanded to 20 deterministic Android instrumentation cases (including B3 retirement-contract correction, B1 `stopForReset` quiescence concurrency, B4 executor shutdown/recreation/rejection, audio lifecycle and callback-thread stop/reset fail-closed) plus 15 `CodecCallbackOwnershipTest` JVM cases. All are **BLOCKED / NOT EXECUTED** locally (no JDK/Kotlin/Gradle/Android SDK; no CI dispatch). Python/static checks PASS (442 / 433 passed / 0 failed / 9 compiler-blocked; framing 9/9, clarity 11/11, privacy 12/12, lineage 145+5 / 75+3, wiring/manifests/`git diff --check` PASS) and are NOT behavioural proof. `SOURCE`: **PARTIAL**; `JVM`: **BLOCKED / NOT RUN**; `ANDROID`: **BLOCKED / NOT RUN**; `PHYSICAL DEVICE` and `RECEIVER PLAYBACK`: **PENDING / NOT RUN**. No crisp/stable/continuous video-quality claim.

### Final recovery-ownership correction (baseline `22483bf`)

Stage A verification **disproved** the prior assumption that `22483bf`'s recovery teardown path was safe: `runRecovery(RESET)` pre-set `teardownInProgress = true`, and `stopForReset()` consumed `teardownClaimedByRecovery` but returned early on that same `teardownInProgress` flag, so the exact failing codec was never retired, quiesced, `stopImp()`'d or released before the replacement was registered. **CONFIRMED DEFECT**, reproduced by deterministic instrumentation case 21 (`recoveryOwnedTeardownIsConsumedExactlyOnceAndRetiresOldCodec`, `onRetirement` latch). **CORRECTED**: `stopInternal` consumes the recovery claim as the teardown reservation itself and executes the full retirement/quiescence/teardown; `isRecoveryInvalidated()` stops `VideoEncoder.reset()`/`AudioEncoder.reset()` from installing a replacement after a competing stop/release; failure cleanup avoids duplicate `stopImp()`. All video-output/clarity/continuity protections remain intact. `SOURCE`: **CORRECTED / STATICALLY AUDITED**; `JVM` and `ANDROID`: **BLOCKED / NOT RUN** (no toolchain, no CI); device/receiver **PENDING / NOT RUN**. Python/static checks are not behavioural proof.
