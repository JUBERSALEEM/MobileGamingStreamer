# Phase 03B final source closure — post-implementation audit, closure answers and acceptance procedure

Date: 2026-12-15 (UTC)
Branch: `arena/5d8f3871-mobilegamingstreamer`
Implementation baseline: `7090f2d5c298f25b20c44efe4c6002f10cf614df` (clean at start of this turn; worktree modified and **not committed** at audit time)
Status: **SOURCE CLOSURE COMPLETE / ANDROID QUALIFICATION BLOCKED / PHYSICAL DEVICE + RECEIVER PLAYBACK PENDING**

Independent statuses (never merged):

| Status | Meaning | Current state |
|---|---|---|
| `SOURCE` | Repository source changes, fresh cross-checks and deterministic local checks | **COMPLETE** (with two `SOURCE` items intentionally scoped as pure-policy/JVM tests blocked from compilation) |
| `ANDROID QUALIFICATION` | Kotlin/Java compile, unit tests, Android instrumentation/EGL/OES pixel tests | **BLOCKED** — no `java`, `javac`, `kotlinc`, `gradle`, Android SDK or `adb` locally; CI/workflow dispatch prohibited |
| `PHYSICAL DEVICE` | S25 Ultra + lower-tier device recordings, thermals, recovery | **DEVICE PENDING** |
| `RECEIVER PLAYBACK` | Receiver-side decode/playback recordings and ffprobe thresholds | **MISSING / DEVICE PENDING** |

No CI dispatch, APK/AAB build, PlayRelease/signing, version bump, Google Play submission, physical-device claim or receiver-playback claim was performed. No reset, force-push, amend or history rewrite.

---

## Stage A/B — fresh post-implementation audit method

1. Enumerated every `VideoPipelineProbe` identity/generation accessor, every `BaseEncoder` callback and drain entrypoint, every `StreamBase`/`DisplayBase` lifecycle method, every classic/dual stall watchdog and every `StreamHealthSample` construction site across the entire repository (never assuming a single caller or subclass).
2. Verified single sources of truth: one monotonic `VideoPipelineProbe` allocator with owner-scoped registry; one `CodecCallbackOwnership` fence per `BaseEncoder` codec; `DeliveryStats.generation` + `lastVideoMs`/`lastAudioMs` for stall detection; `OutputReconnectPolicy`, `EncoderGenerationFence`, `TransportSnapshotFence`, `activeSessionToken` retained as their respective authorities.
3. Verified monitor/clock consistency: `VideoPipelineProbe` owner registry and allocator share `lock` (no `@Synchronized` vs `synchronized(lock)` split); all socket-clock timestamps share `SystemClock.elapsedRealtime()` across `DeliveryStats`, lineage matchers, health monitors, watchdogs and diagnostics.
4. Verified Kotlin visibility boundaries manually because no local compiler exists (public signatures never expose `internal` types).
5. Re-ran all deterministic local checks; manifest hashes recomputed for modified upstream-adaptation files.

### Second defect matrix (post-implementation cross-check)

Entries P1–P8 and D-A1–D-A15 are the pre-implementation matrix; D-A16–D-A18 were discovered during this fresh post-implementation audit and corrected.

| ID | Defect | Resolution / fresh cross-check |
|---|---|---|
| P1-A..F | Classic/shared generation leaks on failed `prepareVideo`, `stopStream` reprepare failure, `stopRecord`, `release`, `resetVideoEncoder` callbacks, reset failure | `StreamBase.prepareVideo` clears on `videoSource.init` failure/exception and on any `prepareVideoEncoder` false/exception; `reprepareEncodersWithFreshGeneration()` issues generation only on success; `stopRecord`/`stopStream` clear only when no sibling recording/stream keeps the codec alive; `release()` uses internal teardown (never `prepareEncoders`) with final `finally` clear; `resetVideoEncoder()` installs `DiagnosticCodecGenerationHook` before `restart()` and clears on failure/exception; `DisplayBase` mirrors every path. **SOURCE FIXED** |
| P2 | `BaseEncoder` retired `MediaCodec.Callback` methods and synchronous drain can fire after `join(500)` timeout | `CodecCallbackOwnership<T>` immutable `(instance, generation)` token; `setCallback()` registers before `codec.setCallback`; `initCodec()` captures the token; all 4 async callbacks and `getDataFromEncoder(owned, tokenGeneration)` (including dequeue→`inputAvailable`, `formatChanged`, `outputAvailable`) fence ownership; `stop()` retires before `join`/`release`; G711 explicitly exempted. **SOURCE FIXED** |
| P3 | `MultiRtmpStream` uses global current codec generation and can install stale SPS/PPS/VPS on new clients | `onVideoInfoImp` uses `diagnosticCodecEvidenceGeneration()` from its own `StreamBase` owner and `recordDiagnosticParameterSet`; `onDiagnosticCodecGenerationRetired()` clears `latestVideoInfo`; `addExtraOutput` applies cached parameter sets only when its owner generation > 0 and installs current resolution/fps/codec/audio info. `RtmpBroadcastService` reads `display.diagnosticCodecEvidence()` instead of global `probe.currentCodecGeneration()`. **SOURCE FIXED** |
| P4 | Dual evidence/global clear/format recorded before ownership fence; shared destinations must resolve to group owner | `VideoPipelineProbe` unified owner registry (`beginOwnerCodecGeneration`, `ownerCodecEvidence`, `recordOwnerVideoFormat`, `recordOwnerParameterSetCodec`, `clearOwnerCodecEvidence`, bounded `MAX_OWNERS=24`, single `lock`); `OutputPipeline` owns one generation per codec lineage, established before `created.start()` and before `startDrain` on candidate switch, with format/parameter-set recording inside `codecControlLock` ownership checks; `DualOutputEngine` clears only its own outputs and resolves `diagnosticCodecEvidence(slot)` via `groupFor(id).first().id`; `configure(true/false)` never erases live evidence. **SOURCE FIXED** |
| P5 | Video stall uses aggregate bytes/bitrate/queue/sent-frame counters; audio-only traffic masks video stall | `VideoStallDetector` + `OutputProgressWatchdog` use only `DeliveryStats.generation` + `lastVideoMs`/`lastAudioMs`; `DualOutputEngine.armProgressWatchdog` prunes inactive watchdogs and triggers video recovery only on `videoStalled`; classic shared `StreamHealthMonitor` `STALLED`/progress is gated by `videoStallVerdict` from `DeliveryStats`; `ExtraOutputSlot` supplies the same verdict; video-only, audio-only and full stalls are distinguished. **SOURCE FIXED** |
| P6 | Hypothetical `OutputTransform` geometry in diagnostics | `DualOutputEngine.diagnosticActualPlacement(slot)` returns the exact `OutputTransform.Placement` passed to `OutputGlProgram.draw`; `DirectSceneGlRenderer.diagnosticActualGeometry(outputId)` records real drawn pixels and is exposed by `ReferenceSceneSource`; `RtmpBroadcastService` publishes `OUTPUT_GL_PROGRAM_ACTUAL`, `SCENE_PLAN_ACTUAL`, `DIRECT_SCREEN_ACTUAL` or `NOT_AVAILABLE` — never a resolved hypothetical transform. **SOURCE FIXED** |
| P7 | Missing sharp-foreground-over-intentional-blur GPU/OES pixel test | `Phase03BSharpForegroundGpuTest` (Android instrumentation) exercises real OES texture over `BackgroundMode.BLUR`, high-frequency foreground bars, portrait/landscape/aspect changes, changing OES frames, scene replacement and output retirement. **SOURCE ADDED / ANDROID RUN BLOCKED** |
| P8 | Colour/keyframe/codec honesty | `SpsColorPatcher` remains safe on malformed SPS/PPS/VPS and emits BT.709 only from parsed VUI; `applyBitrateMode` selects CBR when advertised, VBR fallback; `OutputPipeline` caches generation-bound SPS/PPS for replacement transports and gates `setVideoInfo` inside `EncoderGenerationFence`; verified codec identity comes from codec MIME and parameter-set NAL headers. **SOURCE CONFIRMED** |
| D-A1 | `Probe.configure(false)` wipes live codec identity | `configure()` only toggles sampling and clears sample slots; never touches `ownerIdentities`. **FIXED** |
| D-A2 | Single global singleton shared by classic and dual owners | Owner-scoped registry with `StreamBase-*`, `DisplayBase-*`, `dual-*` and `classic` keys; one monotonic allocator. **FIXED** |
| D-A3 | Owner `clearDiagnosticCodecGeneration` / `clearCodecEvidenceGeneration` globally clear evidence | `clearOwnerCodecEvidence(ownerId)` removes only that owner's entry; teardown never erases another owner. **FIXED** |
| D-A4 | `publish()` applies one global evidence to all dual slots | `destinationCodecEvidence = activeDualEngine?.diagnosticCodecEvidence(index) ?: codecEvidence` resolves each destination to its group owner. **FIXED** |
| D-A5 | `getSentVideoFrames` increments before socket write | Re-checked current `RtmpSender.kt`: `videoFramesSent.incrementAndGet()` and `successfulPacketWrite` both run inside `RtmpSocket.flushPacket`'s `onWritten` callback after `flush`. **NOT A DEFECT IN CURRENT SOURCE**; detectors never use frame counters regardless. |
| D-A6 | `progressWatchdogs` never pruned | `progressWatchdogs.keys.retainAll(liveOutputs.map { it.first }.toSet())` each tick; cleared on capture suspension. **FIXED** |
| D-A7 | Failure counters keyed on `sessionStartElapsedMs` | `sessionEpoch = activeSessionToken.takeIf { it > 0L && active }` used for ledger and `PipelineRecording.publish`. **FIXED** |
| D-A8 | `lastPositiveBitrateMs` masks video stall | Bitrate no longer supplies `lastPositiveAtMs` to `recoveryDriver.onWatchdogTick`; `VideoStallDetector` verdict governs `StreamHealthMonitor.STALLED` in production. **FIXED** |
| D-A9 | Duplicate recovery on the same outage | `DualOutputEngine.transportLost` checks authoritative generation under `stateLock` and `supersedeTransport()` increments generation; no duplicate recovery introduced. **CONFIRMED** |
| D-A10 | Capture-interruption grace and bounded reconnect regression | `CaptureSessionPolicy.isVideoFlowing(captureState.phase)` still exempts capture interruption; `OutputReconnectPolicy`/`StreamConnectionPolicy` unchanged. **CONFIRMED** |
| D-A11 | Stale watchdog snapshots | `VideoStallDetector.observe` rejects `nowMs < startedAtMs` on the same generation and re-baselines on generation change; `observeSharedVideoStall` rejects mid-read generation changes. **FIXED** |
| D-A12 | `StreamBase.onVideoInfo` forwards stale SPS/PPS/VPS before forwarding | `GetVideoData.onVideoInfo` returns when `diagnosticCodecGeneration <= 0L`; `DisplayBase.onVideoInfo` and `MultiRtmpStream.onVideoInfoImp` gate likewise. **FIXED** |
| D-A13 | `getVideoData` / `onVideoFormat` record evidence before fence | `OutputPipeline` format evidence captured inside `codecControlLock` with active ownership; `StreamBase`/`DisplayBase` `onVideoFormat` return when generation <= 0. **FIXED** |
| D-A14 | `created.start()` before ownership assignment in dual codec | `OutputPipeline.startEncoder()` calls `beginCodecEvidence()` before `created.start()` and clears on catch. **FIXED** |
| D-A15 | Source-text pins treated as runtime proof | Test classification below separates executed deterministic Python checks from static pins and blocked JVM/Android instrumentation. **DOCUMENTED** |
| D-A16 | Mixed clock domains (`System.nanoTime` vs `SystemClock.elapsedRealtime`) comparing `DeliveryStats.lastVideoMs` against watchdog/diagnostic `nowMs` | Unified all socket-clock timestamps to `SystemClock.elapsedRealtime()` in `DeliveryStats`, lineage matchers, health monitors, watchdogs, `VideoStallDetector` and diagnostics; updated two static clock pins. **FIXED** |
| D-A17 | Public Kotlin signatures exposing `internal` types (`VideoStallDetector.Verdict`, `DirectSceneGlRenderer.ActualOutputGeometry`) | `VideoStallDetector` made public; `ReferenceSceneSource.diagnosticActualGeometry()` made `internal`. **FIXED** (manual compiler-equivalent check; compile still blocked) |
| D-A18 | `stopStream()`/`stopRecord()` retiring a codec generation while a sibling recording/stream remains live | Clear conditioned on `!isRecording` (StreamBase/DisplayBase `stopStream`) and `!isStreaming` (StreamBase/DisplayBase `stopRecord`). **FIXED** |

---

## Stage E — closure answers (Parts 1–11)

1. **Lifecycle generations**: every failed `prepareVideo`, `stopStream` reprepare failure, `stopRecord`, `release`, `resetVideoEncoder` replacement and reset failure clears/establishes the owner generation atomically; `release()` never re-prepares encoders; replacement generation is established between `prepareVideoEncoder()` and `restart()`; sibling recording/stream generations stay untouched.
2. **`BaseEncoder` ownership**: immutable `(codec, generation)` token; all four `MediaCodec.Callback` methods and synchronous drain/format calls fenced; retired callbacks rejected before `join(500)`; `join(500)` never treated as proof; G711 explicitly exempted.
3. **Unified registry**: one monotonic allocator and one `ownerIdentities` map under `lock`; classic, `DisplayBase`, and all dual owners share it; bounded retention (`MAX_OWNERS = 24`), explicit retirement, `configure(true/false)` never erases live evidence, teardown never erases another owner.
4. **Classic/shared**: `StreamBase` gates `onVideoInfo`/`onVideoFormat` before forwarding; `MultiRtmpStream` uses its own `StreamBase` owner generation only; `latestVideoInfo` cleared on retirement; new replacement transports never receive stale SPS/PPS/VPS (before and after configuration cases).
5. **Dual**: independent groups own independent owner evidence; shared destinations resolve to their group leader owner; ownership is established before codec start/drain; format and parameter-set evidence fenced under `codecControlLock`; stale candidate drain cannot contaminate the active owner; codec generation and transport generation remain distinct.
6. **Video-specific stall detection**: `DeliveryStats.lastVideoMs` + `DeliveryStats.generation()` only; never aggregate bytes/bitrate/queue/sent-frame counters; audio-only traffic cannot mask a video-only stall; `VIDEO_ONLY_STALL`, `AUDIO_ONLY_STALL`, `FULL_STALL` distinguished; finite startup/no-first-video grace (`maxOf(stallMs, startupGraceMs)` + startup bound), capture-interruption grace and bounded reconnect preserved; stale snapshots rejected; watchdog state pruned; no duplicate recovery; failure counters keyed on `activeSessionToken`.
7. **Actual rendering geometry**: dual path publishes the exact `OutputTransform.Placement` passed to `OutputGlProgram.draw`; classic path publishes `DirectSceneGlRenderer` actual drawn pixels (`SCENE_PLAN_ACTUAL` / `DIRECT_SCREEN_ACTUAL`) or `NOT_AVAILABLE`; FIT/FILL/CROP/STRETCH and rotations preserved; no hypothetical geometry.
8. **Direct GPU OES path**: no CPU bitmap/ImageReader screen-frame copying added; `DirectSceneGpuTest` (existing) and `Phase03BSharpForegroundGpuTest` (new) cover sharp foreground over intentional blurred background, portrait/landscape/aspect changes, changing OES frames, scene replacement and texture/cache retirement on Android instrumentation.
9. **Codec/colour/keyframes**: generation-bound parameter sets, safe malformed SPS/PPS/VPS handling, verified-only BT.709, CBR-when-supported with VBR fallback, IDR/keyframe gating, current config installed on replacement transports.
10. **Phases C–E**: per-group cross-checks, fresh post-implementation audit + second defect matrix above, closure answers above, full behavioural test classification below.
11. **Phases F/G**: acceptance procedure below and docs/report updates in `docs/PHASE03B_VIDEO_OUTPUT_CLARITY_AND_CONTINUITY.md`, `docs/PHASE03A_VIDEO_PIPELINE_INTEGRITY.md`, `docs/STREAMING_INCIDENT_FOLLOWUP_0_5_82.md`, `docs/ROADMAP.md`.

### Full behavioural test classification

| Class | Tests | Execution status |
|---|---|---|
| Deterministic Python behavioural/harness suites actually executed | `unittest discover -s scripts -p 'test_*.py'` **442 discovered / 433 passed / 0 failed / 9 BLOCKED**; framing matrix **9/9** (573 placements), clarity **11/11**, privacy **12/12**, streaming wiring **4/4** + 9 entrypoints, `verify_rtmp_transport` 68+8, `verify_rootencoder_lineage` 146+4 / 75+3, `verify_scene_engine_upstream` 48+17, signing source audit + secret scan PASS, duplicate imports 0/993, `py_compile`, `git diff --check` | **EXECUTED / PASS** (9 compiler-blocked tests not passed, not counted as green) |
| JVM behavioural tests for exact production logic (Android-free) | `CodecCallbackOwnershipTest` (4), `VideoStallDetectorTest` (6), `OutputProgressWatchdogTest` (5), plus 33 `StreamHealthMonitorTest` cases | **SOURCE WRITTEN / JVM COMPILATION BLOCKED** — no `java`/`javac`/`kotlinc`; never claimed passed |
| Android instrumentation / EGL/OES pixel tests | `DirectSceneGpuTest`, `DestinationSceneGpuTest`, new `Phase03BSharpForegroundGpuTest`, `ProjectionCapturePixelTest`, `SceneCompositorPixelTest` | **SOURCE WRITTEN / INSTRUMENTATION BLOCKED** — no Android SDK/`adb`; never claimed passed |
| Static source-text pins / manifest hashes | `verify_*` lineage scripts, `test_media_lineage_fanout_wiring.py`, `test_shared_audio_evidence_wiring.py`, etc. | **EXECUTED AS INTEGRITY CHECKS ONLY** — explicitly not proof of Android runtime behaviour |
| Physical-device and receiver playback | Section below | **DEVICE PENDING / MISSING** |

---

## Stage F — physical-device and receiver acceptance procedure (owner-executed, not claimed here)

Execute on a Samsung Galaxy S25 Ultra and at least one lower-tier Android device (API 21–28 and API 29+ coverage), with local screen recording, in-app/MGS diagnostic report (`PipelineRecording` text export), and receiver-side OBS/YouTube/receiver recording for each destination. No blanket resolution/FPS reduction is permitted as a fix; intentional portrait background blur is preserved unless receiver analysis proves it is wrong.

1. **Sharpness and continuity**: record ≥5 minutes of static (chat/menu) → rapid camera pan → rapid motion → static again for each destination and for classic/shared vs dual modes. Extract frames with `ffmpeg` and run `ffprobe -show_frames -show_entries frame=pict_type,pts_time` and `ffmpeg -vf freezedetect=n=-50dB:d=1.5` (plus SSIM/PSNR against the local recording). Acceptance: repeated identical decoded frames ≤1.5 s only when the producer is genuinely static; no frozen/stuck frame while the producer changes; no intermittent macroblock/blur bursts; restored sharpness within 2 s after motion stops.
2. **Static vs frozen distinction**: compare producer capture timestamps/scene changes against decoded frame hashes. Static gameplay legitimately produces near-identical frames; frozen output requires identical frames while capture/producer timestamps advance and encoder output remains active. Report both, never conflate them.
3. **Framing**: verify portrait (1080×1920 / 720×1280) and landscape (1920×1080 / 1280×720), rotations 0/90/180/270, FIT/FILL/CROP/STRETCH and dynamic resize, comparing receiver aspect and crop against `geometryEvidenceBasis` in the report (`OUTPUT_GL_PROGRAM_ACTUAL`, `SCENE_PLAN_ACTUAL`, `DIRECT_SCREEN_ACTUAL`, or `NOT_AVAILABLE`). No letterbox drift, upside-down texture or stretched gameplay.
4. **Codec/colour/keyframes**: `ffprobe -show_entries stream=codec_name,profile,color_primaries,color_transfer,color_space,bit_rate` and keyframe interval check. Expect H.264/AVC or H.265/HEVC matching the requested profile, BT.709 only when verified from patched SPS VUI, CBR when the device advertises CBR (VBR fallback otherwise), IDR/keyframe gap ≤4 s (configured 1–4 s window), and valid parameter sets on every reconnect.
5. **A/V sync**: `ffprobe` audio/video start_time and `ffmpeg -af astats` / lip-sync spot checks; audio must not continue alone during a video-only stall. Verify `VIDEO_ONLY_STALL` / `AUDIO_ONLY_STALL` classification in the diagnostic report matches observed receiver symptoms.
6. **Thermal/performance**: ≥30-minute run with `dumpsys battery` / thermal HAL sampling; no thermal emergency stop caused by new code; no unbounded watchdog/evidence growth; per-destination bitrate and CPU within pre-Phase 03B envelope.
7. **Isolation and recovery**: fail one destination (network drop or server reject) while siblings remain LIVE; verify sibling continuity, generation match, bounded reconnect (5 attempts, 2/4/8/16/30 s, 20 s attempt timeout), no duplicate recovery, no stale codec identity after recovery, and independent 8-destination failure counters.
8. **Evidence honesty**: local socket-write verification is never receiver playback proof; receiver FPS/pixel verification requires the receiver recording and `ffprobe`/`ffmpeg` results. Attach local recording, MGS text report, and receiver recording per destination to the qualification ticket.

**Acceptance is NOT granted by this document.** Until owner device and receiver recordings plus the above measurements exist, `ANDROID QUALIFICATION` is BLOCKED and `PHYSICAL DEVICE` / `RECEIVER PLAYBACK` are PENDING/MISSING.
