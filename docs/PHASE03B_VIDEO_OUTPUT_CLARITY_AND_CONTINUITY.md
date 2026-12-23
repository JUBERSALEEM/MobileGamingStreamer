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
