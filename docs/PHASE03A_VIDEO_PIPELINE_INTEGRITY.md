# Phase 03A — Production video pipeline integrity

Date: 2026-12-15 (UTC)
Branch: `arena/5d8f3871-mobilegamingstreamer`
Baseline / Phase 03 commit: `c957486c11a58b20ab1c460b3ce52b6bfae7205b` ("Harden Phase 03 provider identity, diagnostics and failure classification")
Phase 02 qualification evidence preserved: run `#921` `verify_only` PASS, run `#922` `release_verification_only` PASS, qualified SHA `7bc0b164c91612b44448b6bbde8365768615f1bc`.

> Scope boundary: Phase 03A only. No Phase 04, no redo of Phase 01/02/03 (except a demonstrated integration defect), no APK/release publication, no Google Play submission, and **no CI dispatch/rerun** under the global freeze. Local commit and remote synchronization are reported separately. No speculative bitrate/resolution/FPS changes, no blanket quality cap, no ImageReader/Bitmap/CPU frame-copy path, and no expensive continuous diagnostics or visual effects were added.

## Screenshot and six-category attribution

The user's YouTube livestream screenshot shows a sharp central gameplay area with heavily blurred/blocky upper and lower portrait bands. It is a **reference for investigation, not proof of a specific internal MGS failure**. No device or receiver recording exists in this workspace, so no receiver validation is claimed.

| Category | Evidence from the production code | Status |
|---|---|---|
| A — YouTube portrait background processing | Portrait scenes deliberately set `BackgroundMode.BLUR` (`StudioModels.kt:517,970`) so a landscape game fills a portrait frame behind a sharp foreground copy; `SceneBackground.blurRadiusFraction` documents the intended soft ground. The screenshot is consistent with this design or with YouTube-side portrait processing; the two cannot be separated without a receiver recording. | **DEVICE PENDING** |
| B — Actual gameplay frame corruption | Central sharp foreground uses `DirectSceneGlRenderer` (OES matrix + explicit Y flip + full-canvas fast path for `DIRECT_SCREEN`) or `OutputGlProgram` (UV crop + full-quad draw). No corruption demonstrated in code or local tests. Local screen recording is required to rule out capture-time corruption. | **PARTIAL — DEVICE PENDING** |
| C — GPU texture / geometry | One demonstrated defect: `OutputGlProgram.draw()` passed top-left `destTop` directly to `glViewport` (bottom-left GL origin). Fixed in this phase with regression tests. The main shared portrait scene path uses `DirectSceneGlRenderer`, whose clip/vertices already convert Y; the viewport defect affects the non-reference shared/independent placement path (1-pixel shift on odd letterbox totals; wrong origin for asymmetric placements). No GPU defect demonstrated that explains the screenshot's blurred bands. | **COMPLETE (code + local tests) — DEVICE PENDING (visual)** |
| D — Encoder quality / bitrate | `OutputPipeline.startEncoder()` requests `COLOR_FormatSurface` AVC, configured bitrate, FPS, `KEY_ROTATION=0`, requested I-frame interval and VBR on API ≥ 29; Smart Auto adapts from hardware/workload evidence with no blanket low-res/FPS cap. `RootEncoder` `VideoEncoder` additionally sets BT.709 VUI. No demonstrated encoder defect; actual encoded bitrate/quality/thermal behaviour is device-only. | **PARTIAL — DEVICE PENDING** |
| E — H.264 / RTMP delivery | `OutputPipeline.drain()` takes SPS/PPS from `INFO_OUTPUT_FORMAT_CHANGED`, verifies actual crop+rotation via `OutputOrientationContract.mismatch`, gates transport on config + keyframe + `VideoBacklogPolicy` + `EncoderFrameAdmission`; `H264Packet` emits an AVC sequence header (`VideoSpecificConfigAVC`), 4-byte NAL length prefixes, IDR/keyframe tagging and CTS=0 (no B-frames); `RtmpSender` isolates packetizer ownership per destination. No demonstrated packetization/delivery defect. | **PARTIAL — DEVICE PENDING** |
| F — Receiver playback | Requires actual YouTube/other receiver recording. No recording exists. | **BLOCKED / DEVICE PENDING** |

## Production path map (what was actually audited)

1. **Standard single-output / shared RootEncoder output**: `RtmpBroadcastService.buildVideoSource()` constructs `ReferenceSceneSource` (not `ScreenSource`), owning one `SurfaceTexture` (OES), one EGL context/window surface, one `VirtualDisplay` and one `DirectSceneGlRenderer` (`MGS-NativeScene` handler). It latches `updateTexImage()` + `getTransformMatrix(matrix)`, draws the scene into the library surface via `eglSwapBuffers`, and lets `GlStreamInterface` copy GPU-to-GPU into the encoder surface.
2. **Independent GPU multistream**: `DestinationSceneGlRenderer` + `SceneCompositorGL` / `SceneCompositor` render per-destination scene canvases and sample them through `OutputGlProgram` into each codec input surface; `OutputTransform.resolveFor()` supplies top-left pixel placement.
3. **Shared dual-output engine**: `DualOutputEngine` owns one `SurfaceTexture(sharedTextureId)` and EGL context; each due pipeline is drawn either through `DirectSceneGlRenderer` (`referenceContext != null`) or through `OutputGlProgram.draw()` with UV crop from `Placement.sourceCrop` (V-flipped to bottom-left UV) and destination rectangle from `Placement.destination`.

`ScreenCaptureService` and `H264SurfaceEncoder` are **diagnostic-only** code and were explicitly excluded from production conclusions.

## Demonstrated defect and fix

**Defect — missing top-left → bottom-left OpenGL viewport origin conversion.** `OutputTransform` returns top-left pixel `Rect`s (`FIT` centred, `FILL`/`CROP` full canvas). `DualOutputEngine.drawPipeline()` correctly converts the crop V (`v0 = 1 - crop.bottom/sh`, `v1 = 1 - crop.top/sh`), but passed `placement.destination.top` directly to `OutputGlProgram.draw()`, which called `glViewport(destLeft, destTop, destWidth, destHeight)` — a bottom-left origin. Full-canvas `FILL`/`CROP` and symmetrically centred integer `FIT` hid the mismatch; half-up rounding on an odd letterbox total (e.g. `1080×1080` source into `1080×1081` canvas → `top=1, height=1080`) shifted the picture by one pixel, and any asymmetric placement would have been vertically displaced.

**Fix.** Added pure `OutputTransform.bottomLeftViewport(outputWidth, outputHeight, destination)` returning `Rect(left, outputHeight - top - height, width, height)` with bounds checks, and used it in `OutputGlProgram.draw()`. No dependency, build-system change, resolution/bitrate/FPS change, extra GPU pass, or image readback was introduced.

**Demonstration.** A local JVM harness with `android.opengl.GLES20`/`GLES11Ext` stubs called the real `OutputGlProgram.draw()` on a top-band placement `(0,0,1080,400)` in a `1080×1200` canvas:
- Baseline `HEAD` (`c957486`): emitted `glViewport(0, 0, 1080, 400)` → `converted viewport` check failed (`OLD_EXIT=1`).
- With this fix: emitted `glViewport(0, 800, 1080, 400)`, plus `glViewport(0, 0, 1080, 1080)` for the odd-letterbox case and unchanged `656` for centred `1080×1920` FIT (`OUTPUT_GL_PROGRAM_VIEWPORT_OK`).

**Regression tests** (`app/src/test/java/com/jubersaleem/mobilegamingstreamer/capture/OutputViewportTest.kt`, 8 tests): asymmetric top/bottom placement; full-canvas and centred invariance; odd-letterbox 1-pixel case; FIT letterbox/pillarbox at five resolutions; FILL/CROP coverage at four orientations/resolutions; all supported rotations; `DestinationProfile` orientation/quality changes; out-of-canvas rejection. Existing `OutputTransformTest` (26 tests) remains green.

**Non-defect checked and reverted.** Quarter-turn crop mapping in `OutputTransform.mapRotatedCropToSource` was suspected of swapping `sourceWidth`/`sourceHeight`; full coordinate derivation showed the 90°/270° branches are self-consistent for counter-clockwise-positive source rotation. No change was kept.

## Detailed audit findings

### SurfaceTexture, timestamps, transform matrix, EGL and GL cleanup
- Both owners (`DualOutputEngine`, `ReferenceSceneSource.Session`) clear their arrival flag **before** `updateTexImage()` and call `getTransformMatrix()` immediately after; consumer fences (`CaptureConsumerFence`) reject callbacks from abandoned producer epochs.
- Stale/duplicate timestamps are handled by `CaptureFrameHealth` (`repeatedTimestampNotFresh`), `CaptureFreshnessDeadline`, `CaptureResizeRecovery` and `CaptureResizeReadiness`; post-resize buffers are explicitly drained or rejected.
- `DirectSceneGlRenderer` composes `producer × crop` in `CaptureTextureTransform`, flips Y in `clip()` (`height - b`) and `writeVertices()`, and implements explicit separable GPU `BackgroundMode.BLUR` (no CPU blur/bitmap copy for capture backgrounds).
- EGL is created once per session with `EGL_RECORDABLE_ANDROID` + `EGL_WINDOW_BIT`; resize rebinds the `SurfaceTexture`/`VirtualDisplay` surface rather than recreating the EGL context. Teardown uses `CleanupSteps`, `RetirementCoordinator` and a quarantine gate so GL objects are deleted only on the owning context and shared EGL is never destroyed under a live worker.
- `DestinationSceneGlRenderer` gates HWUI scene submission with `SceneSurfaceProducerGate` and distinguishes fresh vs repeated sampling; no uninitialized pixels are presented.

### MediaCodec, drain, backlog, overload and Smart Auto
- `OutputPipeline.startEncoder()` selects hardware AVC encoders via `EncoderCapabilityProbe`, uses `COLOR_FormatSurface`, VBR on API ≥ 29, and refuses silent fallback on unsupported combinations.
- `OutputPipeline.drain()` ignores `BUFFER_FLAG_CODEC_CONFIG` payloads by design (concatenated SPS+PPS cannot be passed to `setVideoInfo`), relies on `INFO_OUTPUT_FORMAT_CHANGED` for `csd-0`/`csd-1`, validates actual `crop-*`/`rotation` against the requested canvas, records `EncoderOutputCounter`/`frameLineage` inside a generation fence, and fans out with `DestinationDeliveryIsolation`.
- `VideoBacklogPolicy` gives each destination a bounded queue (~1 s high-water, 0.25× low-water, 2× capacity) and resumes only on a keyframe; `EncoderFrameAdmission` enforces unique monotonic PTS; `KeyframeCadence` requests a keyframe on long gaps; `OutputFrameClock` paces per output.
- `SmartAutoLoop`, `SharedEncoderSmartAuto`, `ThermalWorkloadMonitor` and `AsiCoordinator` adapt bitrate/FPS from hardware and local evidence; no blanket low-resolution/FPS cap was introduced and no expensive per-frame diagnostics were added.
- Actual encoded resolution/bitrate/FPS/keyframe interval/PTS and thermal behaviour require a device run: **DEVICE PENDING**.

### H.264 packetization, RTMP delivery and multistream isolation
- `H264Packet.createFlvPacket()` emits an AVC sequence header first (`VideoSpecificConfigAVC` records profile/compatibility/level, SPS and PPS), sets `cts = 0` (consistent with no B-frames), extracts NAL units with 4-byte length prefixes, tags IDR/keyframes, and skips redundant in-band SPS/PPS. `RtmpSender.setVideoInfo()` installs a fresh packetizer on codec-config updates under `packetizerResetLock`.
- `RtmpSender.enableVideoOwnership()` + `SenderVideoOwnership` + `EncoderFrameAdmission` keep per-frame packetizer ownership stable across reconnects and format changes; `VideoBacklogPolicy` prevents bursty stalls on one destination from affecting another.
- No demonstrated packet-order, NAL-prefix, CTS or codec-config defect. Live ingest/receiver proof remains **DEVICE PENDING**.

## Reproducible device / receiver comparison plan (DEVICE PENDING / BLOCKED)

No physical device, emulator instrumentation, YouTube ingest or receiver recording was performed in this phase. Execute on the target Android device (Galaxy S25 Ultra class) with the same game and a fixed 5–10 minute scene:

1. **Local screen recording (capture baseline)**: Android built-in screen recorder of the phone while streaming; verify central gameplay sharpness and whether upper/lower bands are already blurred/blocky **before** encoding. Separates capture/composition (B/C) from encoder/network (D/E) and receiver (A/F).
2. **Encoder/local receiver recording**: capture the RTMP output with a local (`127.0.0.1` on-device or LAN) RTMP receiver + `ffprobe` / saved MP4; record actual width×height, `r_frame_rate`, `avg_frame_rate`, bitrate, `pix_fmt`, color metadata, SPS/PPS, IDR interval and PTS monotonicity; inspect frames with `ffmpeg -vf showinfo` and stills. Separates D/E from A/F.
3. **YouTube landscape vs portrait**: publish the same stream to YouTube, watch in landscape and portrait on the same receiver, and capture receiver-side screen recording or YouTube Studio / downloaded replay stills. Compare whether blur/blockiness is identical to #2 (then A/F) or only appears on YouTube portrait (then A/F processing, not MGS encoding).
4. **Single vs multistream**: repeat #2 and #3 with (a) single landscape output, (b) single portrait output, (c) dual landscape + portrait shared output, (d) independent GPU multistream; record CPU/GPU load, memory, thermal throttling, `SwapPressure`, dropped frames, `VideoBacklogPolicy` drops, end-to-end latency and A/V sync. Confirms isolation and Smart Auto behavior.
5. **Orientation/resize drill**: rotate the phone and trigger captured-content resize during an active stream; verify no upside-down/offset letterbox, no frozen/stale frame, and no black frames after `replaceCaptureSurface`/`replaceInputSurface`.

Pass criteria: central gameplay in #1/#2 matches with no corruption; #2 shows configured geometry/bitrate/IDR cadence and monotonic PTS; #3 difference is attributable with an actual recording; #4 shows no cross-destination burst/stall or AV drift; #5 preserves orientation and freshness. Without these recordings, categories B/D/E/F and the screenshot's cause remain **DEVICE PENDING**.

## Local validation performed

| Check | Result |
|---|---|
| Focused Kotlin/JVM compile + tests (`OutputTransformTest`, `OutputViewportTest`) | **PASS** — 34 tests, 0 failed (real Kotlin 2.2.20 compiler + JDK 25, git-ignored `.cache` toolchain) |
| Real `OutputGlProgram.draw()` GL-stub viewport harness (baseline vs fixed) | **PASS** — baseline fails, fixed emits converted viewport |
| Comprehensive local Kotlin/JVM harness (165 main + 143 test sources, 144 test classes) | **PASS** — 1,232 tests, 0 failed (2 pre-existing warnings) |
| Python unittest sweep (excluding `_FailedTest.test_audio_learning_context`) | **PASS** — 304 tests |
| `scripts/test_play_privacy_boundaries.py` | **PASS** — 9 tests |
| `scripts/verify_rtmp_transport.py`, `verify_rootencoder_lineage.py`, `verify_scene_engine_upstream.py` | **PASS** — pinned upstream manifests unchanged (69+7, 147+2, 76+2, 48 exact + 17 adaptations) |
| `scripts/check_duplicate_imports.py` | **PASS** — 979 Kotlin files, 0 duplicate imports |
| `git diff --check` | **PASS** |
| Android Gradle build / lint / Robolectric / CI | **NOT VERIFIED** — no Android SDK/Gradle locally; global CI freeze |
| `scripts/test_audio_learning_context.py` | **BLOCKED** — unrelated nested harness missing JVM `kotlinx-coroutines-core-jvm` in reconstructed local toolchain; no repo dependency added |
| Physical device, Android screen recording, RTMP/YouTube receiver recording, thermal/latency/AV sync | **DEVICE PENDING / BLOCKED** |

## 18-item Phase 03A status report

| # | Item | Status |
|---|---|---|
| 1 | Identify real production single-output, independent GPU multistream and shared RootEncoder paths; exclude `ScreenCaptureService` / `H264SurfaceEncoder` diagnostics | **COMPLETE** |
| 2 | OpenGL viewport origin conversion (top-left vs bottom-left) | **COMPLETE** — defect demonstrated, fixed, harness-verified |
| 3 | Source/destination rectangles, FIT/FILL/CROP, letterbox/pillarbox | **COMPLETE** (code + local tests) |
| 4 | Clipping, portrait/landscape, resolutions/orientation changes with regression tests | **COMPLETE** (code + local tests); **DEVICE PENDING** for rendered visual proof |
| 5 | SurfaceTexture `updateTexImage` timing and `getTransformMatrix` | **COMPLETE** (code audit); **DEVICE PENDING** for device timing |
| 6 | Timestamps, stale-frame handling, texture coordinates and orientation | **COMPLETE** (code audit); **DEVICE PENDING** for producer behaviour |
| 7 | EGL lifecycle, recreation, synchronization, buffer ownership and GL cleanup | **COMPLETE** (code audit); **DEVICE PENDING** for device rebind stress |
| 8 | Preserve direct GPU texture-to-encoder architecture (no ImageReader/Bitmap/CPU frame copy) | **COMPLETE** |
| 9 | MediaCodec configuration (surface AVC, bitrate/FPS/I-frame/colour) | **COMPLETE** (config audit); **DEVICE PENDING** for actual colour/VUI on shared path |
| 10 | Actual encoded resolution/FPS/bitrate/keyframe interval/PTS | **MISSING / DEVICE PENDING** — no encoder recording |
| 11 | Drain speed, queue growth, backpressure, overload, thermal and Smart Auto preservation | **COMPLETE** (code audit); **DEVICE PENDING** for thermal/overload proof |
| 12 | SPS/PPS, AVC sequence header, NAL prefixes, keyframes/IDR, CTS | **COMPLETE** (code audit); **DEVICE PENDING** for byte-level stream proof |
| 13 | Packet order, codec-config updates, reconnect and destination queues | **COMPLETE** (code audit); **DEVICE PENDING** for live reconnect proof |
| 14 | Multistream isolation (independent and shared) | **COMPLETE** (code audit); **DEVICE PENDING** for dual streaming proof |
| 15 | Screenshot A–F attribution with evidence, no unverified "fixed" claim | **COMPLETE** — categories A/F unresolved without receiver recording |
| 16 | Reproducible device/receiver comparison plan (local vs encoder vs YouTube landscape/portrait vs single/multistream) | **COMPLETE** (plan); execution **DEVICE PENDING / BLOCKED** |
| 17 | Focused regression tests + feasible local Kotlin/JVM, Python, source integrity, duplicate-import and `git diff --check` checks | **COMPLETE** |
| 18 | Preserve low CPU/memory/heat/latency/AV sync, Phase 03A boundary, CI freeze and docs/roadmap update | **COMPLETE** (code/scope); CI qualification **BLOCKED — global CI freeze** |

## Cross-phase note (Phase 03B follow-up, 2026-12-15)

Row D above stated "RootEncoder `VideoEncoder` additionally sets BT.709 VUI". At HEAD `e9a108e` (v0.5.83), `forceBt709Color` defaulted to `false` and was never enabled by the app, so neither encoder path requested BT.709. Phase 03B enabled it on the classic path and added BT.709 keys + SPS VUI patching on the dual path; the Phase 03B follow-up additionally aligned recording `csd-0` colour with streaming. The earlier sentence is retained for history and corrected here; no Phase 03A conclusion about physical-device or receiver playback is upgraded by this note.

---

## Phase 03B final source closure cross-reference (2026-12-15)

Phase 03B final closure preserves all Phase 03A pipeline integrity corrections (bottom-left GL viewport conversion, H.264/H.265 parameter sets, BT.709 patching, foreground/background blur separation, shader precision, encoder CBR/VBR selection, bounded RTMP backlog/keyframe gating, independent destination recovery, eight destination diagnostic slots, session/transport generation fencing and honest `NOT AVAILABLE`). It adds immutable per-codec callback ownership, owner-scoped codec evidence, video-specific `DeliveryStats.lastVideoMs` stall detection and actual active-path rendering geometry; full details in [`PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT`](PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT.md). Android compilation, device and receiver gates remain unchanged and pending.
