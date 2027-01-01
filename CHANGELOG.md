## 0.5.95-dev
- Bump versionName from 0.5.94 to 0.5.95 and versionCode from 105 to 106 in lockstep across `app/build.gradle.kts`, `StudioStatus.kt` (`MgsVersionName`), `README.md`, `scripts/verify_play_signing.py` and `scripts/test_ci_toolchain_consistency.py`.
- Full broadcast-path audit follow-up (two concrete branch-introduced defects fixed):
  - `OutputPipeline.drain`: removed `if (withholdExpired) break`. Breaking out of the drain loop after the 8 s bounded keyframe withhold permanently terminated the drain thread without retiring the codec generation, and `openTransport()` never starts a replacement drain — so video stayed dead forever even after a later IDR or reconnect. The drain now keeps releasing output buffers and withholding deltas pending a sync frame; bounded keyframe retries and the 20 s socket-progress watchdog are unchanged.
  - `ReferenceSceneSource.Session.tick`: check `CaptureSizePolicy.requiresSurfaceRebind()` before clearing `hasFrame`. Same-orientation inset jitter previously invalidated a live frame, entered the destructive recovery rebind path, and could fail the 4 s `NO_FRESH_FRAME` deadline against the old startup timestamp.
  - Updated two stale unit-test expectations to current intentional contracts (`PreviewCpuPressureTest` display-refresh-aware preview cap, `OutputFrameClockAndKeyframeRetryTest` 1 s escalation cadence) and added static guards for both fixes.
- CI `verify_only` compile passed; full JVM test run blocked by Robolectric jar pre-cache network hang (run canceled). Static guards, Python suite and duplicate-import check pass. Device/receiver proof remains PENDING.

## 0.5.94-dev
- Bump versionName from 0.5.93 to 0.5.94 and versionCode from 104 to 105 in lockstep across `app/build.gradle.kts`, `StudioStatus.kt` (`MgsVersionName`), `README.md`, `scripts/verify_play_signing.py` and `scripts/test_ci_toolchain_consistency.py`.
- Deep root-cause fixes for "video stuck / fast-forward / broken pixels" regressions:
  - `VideoBacklogPolicy`: removed encoded-output soft delta shedding. Dropping an encoded delta frame breaks the decoder reference chain for every later P/B frame until the next IDR, producing broken pixels / macroblock garbage; transport backlog now withholds only at the hard watermark and resumes at a keyframe.
  - `OutputFrameClock`: PTS now advances incrementally by the exact number of elapsed ideal periods since the last committed presentation. Fixed (a) `setFps` re-anchoring producing a ~1 us PTS collapse on every ASI/thermal rate change, (b) `rollbackPresentation` rewinding `nextDueNs`/`presentedDueNs` and causing immediate catch-up frame bursts on refused submissions, and (c) stall resync period accounting; refused submissions now retry at their next ideal deadline with constant-rate PTS and no burst.
  - `OutputPipeline`: bounded keyframe withhold now pauses draining (logged once) instead of calling `reportDrainDeath` and killing/restarting a healthy codec generation every 8 s; terminal recovery stays with the existing socket-progress watchdog, matching `KeyframeRetryPolicy`'s contract.
  - `DualOutputEngine.applyPendingCaptureSize`: replaced risky in-place `SurfaceTexture.setDefaultBufferSize` + `VirtualDisplay.resize` with Android's documented atomic swap (`resize` + NEW fresh-sized `SurfaceTexture`/`Surface` + `setSurface(newSurface)` with NO `setSurface(null)`), publishing the consumer fence and arrival boundary only after `setSurface` so pre-swap buffers are never presented. Eliminates both the producer blackout and stale wrong-size buffer pixels.
- Local checks: 511 Python tests with 0 assertion failures (10 known JVM-wrapper/shallow-history errors), 1027 Kotlin files with 0 duplicate imports, toolchain consistency 8/8, Play signing source audit PASS. Physical-device and receiver validation remain PENDING.

## 0.5.93-dev
- Bump versionName from 0.5.92 to 0.5.93 and versionCode from 103 to 104 in lockstep across `app/build.gradle.kts`, `StudioStatus.kt` (`MgsVersionName`), `README.md`, `scripts/verify_play_signing.py` and `scripts/test_ci_toolchain_consistency.py`.
- Root-cause fix for delayed portrait vertical "splashing" on BOTH the phone screen and the stream: `DualOutputEngine.applyPendingCaptureSize()` called `capture.setSurface(null)` before replacing the capture `SurfaceTexture` and resizing the `VirtualDisplay`, which deliberately detached Android's mirrored producer (blinking the phone capture indicator and inserting a blank gap into every live output) whenever a real content-size or orientation change arrived minutes into a session. It now resizes the already-attached producer IN PLACE via `SurfaceTexture.setDefaultBufferSize` + `VirtualDisplay.resize`, with pre-resize buffers fenced by `CaptureResizeReadiness` and drained without presentation, and the existing 10 s freshness-deadline destructive `resizeRecovery` path retained as a bounded fallback for a genuinely blocked BufferQueue. No changes to encoding, pacing, clarity, thermal or ABR policies.
- Local checks: 511 Python tests with 0 assertion failures (10 known JVM-wrapper/shallow-history errors), 1027 Kotlin files with 0 duplicate imports, toolchain consistency 8/8, Play signing source audit PASS. Physical-device proof of the delayed portrait splash remains PENDING.

## 0.5.92-dev
- Bump versionName from 0.5.91 to 0.5.92 and versionCode from 102 to 103 in lockstep across `app/build.gradle.kts`, `StudioStatus.kt` (`MgsVersionName`), `README.md`, `scripts/verify_play_signing.py` and `scripts/test_ci_toolchain_consistency.py`.
- Deep senior audit fixes (on top of 0.5.91):
  - Multi-stream portrait/inset jitter no longer destructively rebinds the VirtualDisplay/SurfaceTexture; `CaptureSizePolicy.requiresSurfaceRebind` ignores same-orientation <=8% per-axis drift while real orientation flips or large bounds still rebind once, and `MainActivity` declares full `configChanges`.
  - Refused encoder submission now rolls back the uncommitted ideal PTS period (`OutputFrameClock.rollbackPresentation` + `lastPts()`), preserving constant-rate PTS gaps instead of skipping a 2x period in dual-output sessions.
  - `OutputFrameClock` uses `periodsSinceOrigin` with single-step stall resync and phase-preserving `setFps`, so adapted 45 Hz or 30 Hz siblings never perturb a healthy 60 Hz sibling's timestamp grid.
  - UV-span-correct shader clarity radius (`PixelClarity.texelStep(outputPixels, uvSpan)`) restores true 2K/1440p sharpness in portrait letterboxing where only part of the UV range is drawn; single-pass 0.45 / 1.5 px / smooth 0.06 limiter and 1440p 25 Mbps unchanged.
  - Bounded 8-second keyframe withhold deadline with `DRAIN_ERROR` recovery prevents an indefinite black stream when an IDR submission cannot drain.
  - Sustained multi-stream heat advisory survives a single dropped sample within the 15 s evidence fence; encoded-admission explanations now report `deviceHeatPressure` and `multiStreamAggregatePressure` honestly.
- Local checks: 510 Python tests with 0 assertion failures (10 known JVM-wrapper/shallow-history errors), 1027 Kotlin files with 0 duplicate imports. Physical-device and receiver proof remains PENDING.

## 0.5.91-dev
- Bump versionName from 0.5.90 to 0.5.91 and versionCode from 101 to 102 in lockstep across `app/build.gradle.kts`, `StudioStatus.kt` (`MgsVersionName`), `README.md`, `scripts/verify_play_signing.py` and `scripts/test_ci_toolchain_consistency.py`.
- Deep multi-stream/dual-stream quality and continuity root-cause fixes:
  - Pacing-only `RuntimeWorkloadEvidence.Indication.HANDOFF_DEFICIT` (the render owner intentionally waiting for the next ideal deadline or a refused mailbox lease) was passed to `EncodedWorkloadGovernor` as `encoderBelowBand = true`. After 6s/10s of pure pacing accounting a healthy 60 FPS encoder was capped to 30 FPS while `MediaFormat.KEY_FRAME_RATE` stayed at 60, then recovered in +15 FPS steps and oscillated again ("stuck then running / stop play stop play"). `AsiCoordinator.encoderDeficitEvidence` now requires a proven `PRESENTATION_DEFICIT` or `ENCODER_OUTPUT_DEFICIT` before lowering encoded FPS admission.
  - `DualOutputEngine.renderLoop` took `maxOf` over heterogeneous output clock deadlines and one shared `lastPtsNs`, mixing 60 Hz, 30 Hz and adapted 45 Hz grids into one shared timestamp sequence. That produced irregular PTS steps, variable-rate H.264 timing and receiver stutter/macroblock artifacts in dual-output sessions. Each `OutputFrameClock` now owns a single session-anchored constant-rate PTS sequence (`presentationNs(epochNs)`), preserved across `OutputPacingActuation` rollback; outputs in the same codec group start on the same grid and emit identical PTS. `BroadcastPreviewYield` now checks the maximum due-output lag instead of a shared PTS.
  - `FloatingControlService` STOP/CANCEL used `checkNotNull(displayedAttempt)` while `broadcastActive`/`broadcastStarting`, throwing when attempt identity was unavailable and leaving the STOP button disabled until the 6s timeout fired an unscoped retry. It now falls back immediately to unscoped `requestStop`, matching `MainActivity`.
- Added `MultiStreamQualityContinuityTest` (5 JVM tests) and updated static wiring guards. Local checks: 501 Python tests with 0 assertion failures, 9 known JVM-wrapper import errors because no local Kotlin compiler is present, 1020 Kotlin files with 0 duplicate imports, toolchain consistency 8/8, Play signing source audit PASS, release-readiness PASS. Physical-device and receiver proof remains PENDING.

## 0.5.90-dev
- Bump versionName from 0.5.89 to 0.5.90 and versionCode from 100 to 101 in lockstep across `app/build.gradle.kts`, `StudioStatus.kt` (`MgsVersionName`), `README.md`, `scripts/verify_play_signing.py` and `scripts/test_ci_toolchain_consistency.py`.
- Bounded STOP recovery: dual-output EGL/codec teardown that cannot prove GPU fence completion (quarantine or stalled worker) previously held the process-wide capture claim forever, leaving STOP stuck and blocking every subsequent GO LIVE with "another screen capture is running or still releasing". After a 12-second grace with no live session, the service now records the fault and restarts its own process so Android reclaims the hung native resources cleanly; a zombie `stopping` latch with no live resources no longer ignores STOP taps.
- Floating STOP button can no longer freeze on "STOPPING…": a 6-second timeout clears the pending state, re-enables the button, and sends an unscoped STOP retry.
- Local static/wiring checks pass (501 Python tests with 0 assertion failures, 9 known JVM-wrapper import errors because no local Kotlin compiler is present, 1018 Kotlin files with 0 duplicate imports). Physical-device proof of STOP recovery and receiver image quality remains PENDING.

## 0.5.89-dev
- Bump versionName from 0.5.88 to 0.5.89 and versionCode from 99 to 100 in lockstep across `app/build.gradle.kts`, `StudioStatus.kt` (`MgsVersionName`), `README.md`, `scripts/verify_play_signing.py` and `scripts/test_ci_toolchain_consistency.py`.
- Single-pass smooth pixel clarity: removed stacked unsharp passes (dual encoder-surface blit and classic SDR grade filter) that doubled halo overshoot on bright high-motion game effects; replaced hard ±0.06 / ±0.08 halo clamps with a smooth saturating limiter shared by the pure kernel and all GLSL shaders; aligned `EnhancedSdrFilterRender` sharpness onto the ungraded sample before the color curve and onto `PixelClarity.texelStep`; re-evaluate the grade on live video-source swaps.
- Broadcast continuity and constant 60 FPS: optional preview yields to a lagging/refusing broadcast, IDRs are never soft-shed during transport backlog, keyframe retries only follow a submitted IDR, heat proxies no longer lower healthy encoded cadence, and `OutputFrameClock` absorbs ~2–3 ms capture wake jitter without skipping ideal deadlines.
- ARCSTREAM-style global UI redesign modeled on the 27 December 2026 reference screenshots: About and Legal bottom sheets, numbered legal accordion cards with animated open/close switches, paged N/10 section reader, shared top-right vertical three-dot ACTIONS list popup, and global motion settings (Animations switch, Calm/Spring/Depth/Slide/Rise/Fade patterns, 0.75x-1.5x speed). Legal copy unchanged.
- Local static/wiring checks pass (496 Python tests with 0 assertion failures, 9 known JVM-wrapper import errors because no local Kotlin compiler is present, 1017 Kotlin files with 0 duplicate imports). Physical-device proof of 60 FPS cadence, absence of macroblock clouds, clarity and dual-output streaming remains PENDING.

## 0.5.88-dev
- ARCSTREAM-style global UI redesign modeled on the 27 December 2026 reference screenshots: About and Legal bottom sheets, numbered legal accordion cards with animated open/close switches, paged N/10 section reader, shared top-right vertical three-dot ACTIONS list popup, and global motion settings (Animations switch, Calm/Spring/Depth/Slide/Rise/Fade patterns, 0.75x-1.5x speed). Legal copy unchanged.
- Bump versionName from 0.5.87 to 0.5.88 and versionCode from 98 to 99 in lockstep.

## 0.5.87-dev
- Bump versionName from 0.5.86 to 0.5.87 and versionCode from 97 to 98 in lockstep across `app/build.gradle.kts`, `StudioStatus.kt` (`MgsVersionName`), `README.md`, `scripts/verify_play_signing.py` and `scripts/test_ci_toolchain_consistency.py`.
- Balanced smoothness and display-refresh enhancement (Phases 0–5 in `docs/SMOOTHNESS_AND_REFRESH_PHASED_PLAN_2026-12-15.md`): display-refresh-aware local monitor ceiling via pure `RefreshRatePolicy` + `DisplayRefreshProvider` (replaces five hardcoded 60 FPS preview caps; thermal/CPU/memory/audio caps and recovery hysteresis still win; encoded broadcast profiles unchanged at qualified 30/60 FPS).
- Phase 0 evidence collectors: `dump("pipeline-probe")` now reports `audioDiagnostics=`, `thermalDiagnostics=` and `continuityDiagnostics=` (real game PCM bytes, playback state and create/start error class, freshness-stamped thermal/battery/CPU/sustained heat, per-output clock/mailbox/backlog/keyframe state); sustained aggregate multi-stream heat advisory wired to both dual and classic encoded caps (24 FPS on sustained heat); actionable game-capture refusal wording and API 37 audio-consent documentation.
- Phase 2 decouples the local monitor from outbound submission (`NativeScenePreview` clock-gated before registry/GL work); Phase 3 derives video PTS from the ideal output-clock deadline instead of wake jitter, passes real capture acquisition age to the handoff mailbox, and restores pending frames on refused submission; Phase 4 adds pure `KeyframeRetryPolicy` bounded sync-frame escalation plus sync-frame failure diagnostics without changing backlog or ABR thresholds.
- Local static/wiring guards pass (8/8 new wiring tests, 488 static tests with 0 assertion failures, 1012 Kotlin files with 0 duplicate imports). Physical-device probe, frame-interval histogram, game audio and multi-stream soak validation remain PENDING; no device performance claim is made.

## 0.5.86-dev
- Bump versionName from 0.5.85 to 0.5.86 and versionCode from 96 to 97 in lockstep across `app/build.gradle.kts`, `StudioStatus.kt` (`MgsVersionName`), `README.md`, `scripts/verify_play_signing.py` and `scripts/test_ci_toolchain_consistency.py`.
- Give every nested card, row, tile, pill and toggle its own distinct pastel/jewel pigment from the six-hue `ClayPigment` system: inner readout rows (`ClayKeyValueRow`), stat tiles (`ClayStat`), instrument bays (`ClayInstrumentBay`), toggle rows (`ClayToggleRow`), menu rows, segmented options, palette swatches, preset chips and Stream routing destination rows now each use a different hue with circular white icon pedestals and WCAG-clamped inks, matching the supplied ARCSTREAM screenshots.
- Verified release APK compilation via CI (`51919082303`); physical-device visual, clarity, thermal and receiver validation remain PENDING.

## 0.5.85-dev
- Bump versionName from 0.5.84 to 0.5.85 and versionCode from 95 to 96 in lockstep across `app/build.gradle.kts`, `StudioStatus.kt` (`MgsVersionName`), `README.md`, `scripts/verify_play_signing.py` and `scripts/test_ci_toolchain_consistency.py` for a version-bumped release APK build. Development signing identity, application ID, production signing config and streaming/capture/encoder/audio/RTMP/chat/overlay behavior are unchanged.
- Upgrade claymorphism to the six-hue per-card `ClayPigment` engine (`Coral`, `Blush`, `Lavender`, `Butter`, `Sky`, `Mint`): distinct pastel/jewel clay gradients, hue-tinted shadows, circular white icon pedestals, and WCAG-safe per-card ink clamping across all 49 `ClaySurface` cards, settings/about rows, destination provider cards and stat tiles.
- Preserve the preceding clarity-first bitrate/1s-GOP, halo-clamped pixel crispness, colourful circular clay design, no generated images and no GitHub links in app UI; full senior analysis in `docs/MULTICOLOUR_CLAY_PIGMENT_ENGINE_ANALYSIS.md`.
- Physical-device visual, clarity, thermal and receiver validation remain PENDING.

## 0.5.84-dev
- Bump versionName from 0.5.83 to 0.5.84 and versionCode from 94 to 95 for a version-bumped APK-only release preparation; development signing identity, application ID, production signing config and streaming/capture/encoder/audio/RTMP/chat/overlay behavior are unchanged.
- Local JVM, Android compilation, emulator instrumentation and release APK build remain BLOCKED / NOT EXECUTED in this sandbox (no JDK/Gradle/Android SDK/emulator and no egress to Gradle/Maven/Google SDK hosts); no hosted CI was dispatched. Physical-device and receiver validation remain PENDING.

## 0.5.83-dev (Phase 03B follow-up)
- Lower dual-path CBR guard to API 21 to match classic rate control when the selected codec advertises CBR (VBR fallback preserved).
- Align local MP4 recording csd-0 BT.709 colour metadata with patched RTMP streaming SPS/PPS on the classic path.
- Align RootEncoder's decrementing retry budget with the bounded socket-only recovery driver's remaining attempts without disturbing sibling destinations.
- Add framing/recovery evidence to PipelineRecording (including ABI and frame-size mismatch) and structured, redacted sections with NOT AVAILABLE handling to DiagnosticsReport/textReport; expose explicit SAVE TEXT REPORT export.
- Add deterministic framing matrix harness and Kotlin boundary/report regressions; Android compile, physical-device and receiver proof remain BLOCKED / DEVICE PENDING.

## 0.5.83-dev (Phase 03B, uncommitted)
- Fix `H264Packet` dropping or mislabelling an IDR access unit when in-band SPS/PPS, AUD or SEI NALs precede the IDR slice; update the pinned RTMP adaptation manifest.
- Use guarded `highp` fragment precision (mediump fallback) in all five active video shaders to avoid FP16 UV quantization at 1080p/1440p.
- Fix asymmetric portrait background blur in `DirectSceneGlRenderer` so horizontal and vertical separable passes use the same output-pixel radius.
- Align BT.709 colourimetry and CBR-capable rate control across the classic RootEncoder and dual `OutputPipeline` paths, including SPS VUI patching.
- Route 20-second silent-socket stalls through the bounded socket-only reconnect driver instead of immediately terminating MediaProjection consent.
- Add deterministic local regressions; Android compile, device screen recording, RTMP receiver capture and YouTube playback proof remain BLOCKED / DEVICE PENDING.

## 0.5.83-dev
- Fix the Phase 09 acceptance-analyzer threshold defect: COMPLETE now requires the measured value to satisfy the configured threshold; violations report FAILED, and missing evidence remains MISSING/PARTIAL with physical-device qualification still DEVICE PENDING.
- Add boundary and negative regression coverage for reconnects, encoded cadence, PSS growth, thermal status, stalled transitions, missing metrics and non-contiguous separate exports; preserve the 3600-second single-export limit.
- Fix Gradle Kotlin DSL compilation errors exposed by the first APK-only build attempt (`import java.io.File` to avoid the `java` extension shadowing the package; untyped `whenReady` lambda to bind the `Action` overload instead of `Closure`); production signing semantics unchanged.
- Bump versionName from 0.5.82 to 0.5.83 and versionCode from 93 to 94 for an APK-only pre-release test build; development signing identity, application ID, production signing config and all streaming/capture/encoder/audio/RTMP/chat/overlay behavior are unchanged.
- Physical-device, receiver, thermal, six-hour and 16 KB runtime validation remain DEVICE PENDING; Phase 06/07/08 qualification gates remain open.

## 0.5.82-dev
- Make Matte Black the fresh-install graphite identity in light and dark modes, with blue-to-indigo actions and restrained contrast-safe cyan information accents.
- Keep all saved palette preferences—including explicit Lavender `DEFAULT`—and retain semantic green live/success, amber warning, and red danger roles.
- Recolor Glass and ambient backdrop fields to electric blue, cyan, and indigo with reduced wash opacity; preserve selectable wallpaper and gradient direction controls.
- Add fresh-install, two-mode contrast, semantic-status, and production host-route screenshot regression coverage.
- Verification uses the pinned JDK 17 / Gradle 8.13 release workflow; the development signing key is not a Google Play production key. Physical-device streaming acceptance remains pending.

## 0.5.81-dev
- Refresh shared Clay, Glass, and Neumorphism theme surfaces with balanced, direction-aware gradients and palette-aware page backdrops.
- Improve selected and disabled control states, preserve semantic action colors, and clamp primary gradient endpoints to maintain readable labels.
- Add regression coverage for gradient direction, primary-label contrast, and dynamic theme surface rendering.
- Fix Kotlin compilation blockers found by CI: explicit gradient-stop expansion, destination-label fallback, and provider-typed screenshot fixtures.
- Refresh source-contract tests for the shared startup resolver, selected output plan, capability evidence, and per-output I-frame handoff.
- Android release APK build and physical-device validation are pending; this entry is for a pre-release test build only.

## 0.5.80-dev
- Candidate version bump from 0.5.79 (versionCode 90) to 0.5.80 (versionCode 91) for Android verification.
- Production Kotlin compiler errors found by Android CI have been corrected in source; a fresh build is required before any Android compilation or APK claim.
- Physical-device, BGMI and receiver validation remain pending; no device or receiver pass is claimed.

## 0.5.79-dev
- Restore Android compilation for startup-profile review and the shared-encoder transaction reporting path.
- Refine Sky Blue Clay tones and honor the selected card gradient direction.
- Reduce dark Clay card extrusion and exterior shadow strength while retaining inner bevels.
- Visual appearance and streaming behaviour require device validation; this is not a production acceptance claim.

## 0.5.78-dev
- Thermal Phase 1: make the encoded governor cap bite 30 FPS streams and use forecast headroom so adaptive FPS reductions are visible and governed by the approved policy.
- Thermal Phase 2: disable per-packet RTMP logs (T14) and split audio from the video encoder grouping (T18) to reduce encode-path overhead.
- Thermal Phase 3: add T06 aggregate workload metrics for the measurement pipeline, and T04 cadence alignment so governor-admitted FPS reductions reach the real render/encoder cadence.
- Thermal Phase 4: T16 skips the voice-chain DSP when the microphone is muted, emitting silence directly instead of processing then discarding; other camera/video/media hot paths audited and confirmed already bounded.
- Thermal Phase 5: physical-device acceptance test plan and profile matrix written; NOT device-verified — heating reduction is unproven until matched S25 Ultra runs pass.
- UI Clay upgrade: true-black (cool near-black `#060608`) dark root with designed dark clay cards, sculpted switch, surfaced menu and richer plates; true-black dark mode is near-black, not pure `#000000`.

## 0.5.77-dev
- Distinguish initial capture timeout from missing fresh buffers after resize; retain the existing deadline and honest failure reporting.
- Add shared capture lifecycle/visibility/surface/resize/first-frame evidence to bounded redacted session diagnostics.
- Reduce YouTube in-progress confirmation observation interval from 15s to 7.5s while removing redundant ingest reads, preserving the steady-state read quota rate, exact broadcast confirmation and bounded transition writes.
- Includes previously preserved public HUD screenshot and image Stretch corrections. No new cosmetic work in this candidate.
- Capture root cause, phone minimize/restore recovery, real YouTube timing and sustained receiver FPS remain NOT VERIFIED. This is an engineering candidate, not final acceptance.

## 0.5.76-dev
- Default new shared screen layers to Stretch in both scene orientations, displaying the entire selected capture without Fill's aspect-ratio edge crop. Preserve portrait band and background geometry.
- Selecting Stretch changes sampling only; do not reshape the landscape source box to the capture aspect first.
- Add Canvas actions → Stretch screen layers in all scenes for existing saved layouts. This explicit action preserves geometry, source crops, other media and locked layers; saved custom fit/crop choices are not silently migrated.
- Physical BGMI edge visibility and S25 receiver performance remain NOT VERIFIED until phone confirmation.

## 0.5.75-dev
- Treat screen sharing as one input shared by all scene SCREEN layers: reuse active/starting local capture instead of requesting consent for each attachment, and borrow native broadcast capture without requesting or stopping another projection.
- Make the screen inspector show/hide only the selected scene layer; explicitly label global stop as stopping the input for all scenes. Keep each layer's crop/size/position independent.
- Bind delayed permission geometry updates to the original scene/layer, not whichever scene is open when permission completes.
- Add native editor draft preview on the existing GL owner's capture, underneath the existing selection/gesture controls; no second projection, CPU broadcast readback or automatic on-air draft replacement.
- Verify capture-reuse UI handle behavior and shared revocation state; extend actual projection coverage to landscape/portrait readers and sibling survival when one layer is hidden. Phone acceptance remains NOT VERIFIED.

## 0.5.74-dev
- Use explicit app-managed YouTube startup for both single and dual output instead of racing automatic start against manual transitions. Reject an explicitly contradictory stored startup mode before starting capture.
- Replace the service's inline transition loop and unused second transition worker with one session-owned, protocol-tested controller: exact-bound ingest read, legal transition, immediate authoritative re-read even after invalidTransition or a lost response, bounded retries, token invalidation and stop ownership checks.
- Gate the overall Direct LIVE status on YouTube confirmation rather than RTMP bitrate. Preserve RTMP counters and independent sibling outputs; keep Stop available on publication failure.
- Remove unsupported advice that invalidTransition means the broadcast already ended or must be recreated. Retain observed lifecycle and transition reason in failure/timeout details.
- Keep existing GPU Scene composition, output quality/FPS, audio, layers and UI themes. This candidate does not establish S25 Ultra startup, receiver health, FPS, audio sync or soak acceptance; these remain NOT VERIFIED.

## 0.5.73-dev
- Require an EGL config supporting both codec windows and a real pbuffer; allocate and validate the capture drawable before native acquisition and reuse it for teardown. Remove unchecked surfaceless/optional-drawable startup.
- Add real MediaProjection startup tests through the independent engine, in both mismatched scene/display orientations and production main-looper ordering. Preserve original failures if teardown also fails and clean up every fixture resource.
- Distinguish first-frame timeout and texture-read failure from actual projection revocation. Keep the existing first-frame deadline and never present generated black startup frames.
- Keep native GPU Scene composition and all requested output profiles. Physical S25 startup/FPS remains NOT VERIFIED pending phone testing.

## 0.5.72-dev
- Replace broadcast screen ImageReader/CPU Bitmap/HWUI composition with direct VirtualDisplay/OES capture and GL Scene-plan composition for independent and shared encoder routes.
- Retain crop, fit, rotation, media/widget layers, GPU scene transitions, blurred capture backgrounds and a native local monitor without screen readback. Media/widget uploads are revision-cached.
- Add native changing-picture/OES dual-output, transition and retirement regression coverage; keep requested resolution/FPS unchanged. Physical S25 Ultra 60 FPS and sustained receiver playback remain NOT VERIFIED.

## 0.5.71-dev
- Fix lost per-output frame notifications when a captured frame arrives just before an encoder deadline; retain freshness until presentation and wake near the deadline instead of quantizing to8ms.
- Replace independent-output full-resolution softwareCanvas bitmaps/GL uploads with hardwareCanvas GPU BufferQueues and OES sampling. Retain Scene render plans, sources, transitions, per-output transforms/caches, exact profiles and one capture owner.
- Bound each output to one pendingScene buffer; no uninitialized presentation, queued accumulation or producer-event wait. Isolate Scene/GPU failures by destination and detect a producer that stops completing buffers.
- Add deterministic jitter/ownership tests and actual multi-orientation HWUI/OES pixel/resize/retirement instrumentation. Physical multistream smoothness is not inferred from compilation.

## 0.5.70-dev
- Use the official TLS/gRPC YouTube streamList connection for continuous incoming chat; resume tokens, bounded inbound flow control and existing quota/auth/backoff ownership retained. No silent polling fallback.
- Reduce combined viewer/view statistics refresh to5minutes (10minutes saver), allowing288normal automatic calls/day for the single existing stats worker. Cached values remain timestamped.
- Voice-focus microphone profile requests platform AEC/NS on supported sessions,120Hz rumble filtering and capped3dB AGC; optional acoustic teammate-preserving mode remains available after restart.
- Eliminate allocation-heavy sorting from repeated RTMP delivery-health rate snapshots; preserve capture-before-copy60fps admission, Scene caching, exact output profiles and bounded queues.
- No claim of guaranteed thermal reduction, constant physical60fps or verified24-hour broadcasting; on-phone validation required.

## 0.5.69-dev

- Report RTMP EOF/read failures and terminal publish/unpublish statuses; preserve per-output retry/isolation truth.
- Separate video starvation from audio/socket progress, expose successful packet writes and 5/30-second stage measurements.
- No claimed physical 60fps guarantee; retain exact configured quality and full Scene sources.

## 0.5.68-dev

- Contain floating-window permission/token failures without stopping broadcast ownership.
- Keep Scene rendering active during capture frame gaps; reject stale capture callbacks across sessions and replaced readers.
- Preserve completion-aware resource cleanup and bounded phone diagnostics; Android/physical acceptance tracked in engineering reports.

## 0.5.67-dev (78)

- Fix scene broadcast CPU-copy overhead with guarded native RGBA copying, per-output compositor/blur caches, reusable textures and static-frame reuse. Preserve colour correctness on incompatible native bitmap layouts.
- Prefer hardware-backed Canvas for shared scene output and independently pace camera/video/animated-image/transition frames rather than waiting for screen updates.
- Honour broadcast capture 30/60fps independently of preview defaults; fix high-refresh pacing aliasing and add elapsed-media-time keyframe requests to shared and independent encoders.
- Make general quality edits reach selected destination profiles in exact-settings mode, preserve saved profiles during upgrade, and refuse unsupported planned outputs instead of silently lowering resolution/FPS.
- Include the reference-structured Scenes home with real editor actions and save state.
- Preserve the pinned signing identity. Automated compilation, colour tests and lint do not certify sustained physical-device FPS, thermal behaviour or receiver delivery.

## 0.5.66-dev (77)

- Rewrite the default Neu surface finish from the supplied pale-blue references: independent page/plate/well pigments, diffuse opposing lighting, white raised selections and blue recessed dock states. Preserve saved alternate palettes, dark mode and material separation.
- Replace inconsistent main/floating palette resolution with one shared resolver; remove the unused former header and obsolete hard-coded Neu swatches instead of layering a second UI over them.
- Refine compact typography, intrinsic telemetry widths, flat divided diagnostic rows, semantic source indicators, raised switch rows, green Neu toggles and long-button wrapping.
- Keep the logo/status header and dock pinned with safe-area-aware scrolling. Move Settings into the header overflow; retain its dock entry and highlight Settings subroutes correctly.
- Add the compact live quality card using all actual streaming modes and existing customization actions. Preserve permissions, saved scenes, capture/audio, authentication, destination routing and real telemetry.
- Replace per-frame video thumbnail seeks and the 12fps cap with sequential per-source decoding and PTS-paced publication up to60fps. Retain frames across EOS loop restart; remove the moving-monitor4fps cap and static-screen video pacing bottleneck. Device/receiver60fps performance remains unverified.
- Expand real native screenshot coverage to14Neu views plus existing Clay/scene renders; add one-line status-layout, palette-role/contrast, playback-clock and YUV colour regressions.
- Release candidate: pinned signing/install lineage retained. CI/emulator results are not physical-device, receiver, thermal, exact whole-screen pixel-identity or gapless-video certification. No unsupported HDR/2K60 guarantees are introduced.

## 0.5.65-dev (76)

- Add per-platform reference-scene assignment to the startup chain after orientation, with matching layout selection, creation and editing before publication.
- Preserve scene assignment through profile storage, consent review, routing and service handoff. Independent outputs compose their own frozen scenes from one shared capture; different scenes cannot share an encoded canvas.
- Rewrite light Clay plate roles and cushion lighting from the supplied lavender references while retaining branding, theme families and real telemetry.
- Extend reference source-lifetime arbitration to all on-air scenes. Runtime/device acceptance is tracked separately from compilation/tests.

## 0.5.63-dev

- Add the first ARCSTREAM-inspired normalized scene geometry contract and a compatibility bridge preserving legacy capture FIT/FILL/CROP placement.
- Add read-only legacy text/image quad conversion and shared NDC conversion; no saved-scene migration or full normalized editor/compositor takeover yet.
- Refresh editor gesture callbacks and cancel stale coordinate/locked/deleted-target gestures; clear snap guides on cancellation.
- Move image/video-poster preview decoding off the main thread and key it by media identity rather than drag geometry.
- Add geometry, capture parity, legacy conversion and live-apply safety regression tests.
- Archive redundant standalone emulator, UI-screenshot and development workflows; retain signed APK build/internal emulator verification and verified-build publishing.
- Scene port remains incomplete. This is a regression-test candidate, not a claim that the reported physical-device scene failure is fixed. Follow docs/SCENE-PORT-APK-TEST-CHECKLIST.md.

## 0.5.64-dev

- Replace the active scene editor/compositor path with the pinned reference scene engine, preserving MGS audio, destinations and publication ownership.
- Replace hard stacked silhouette borders with real diffuse Clay/Neu shadows and restrained inner highlights.
- Restore continuous Neu canvas tone, raised selection controls, compact round slider thumbs and thin tracks.
- Reflow long Appearance selectors, restore unclipped outside shadows and add native production-page render review checks.
- Candidate verification and Android device acceptance remain distinct; no physical-device compatibility or performance claim.

## 0.5.62-dev

- Refresh shared Glass styling with light/dark reference-inspired palettes, translucent plates, purple/blue actions and circular slider thumbs.
- Make Ambient and Aurora wallpaper compositions distinct across materials; improve Audio and diagnostics spacing and key/value readability.
- Add horizontal main-tab navigation while excluding scene editing and child-consumed gestures.
- Add a compact shared Mobile Gaming Streamer header with Back and light/dark controls; refresh launcher and in-app controller/broadcast artwork.
- Split Settings into Routing/Studio/App and Audio into Sources/Voice/Compatibility sections.
- Add shared dialog entrance animation, floating-panel entrance motion, and deliberate long downward swipe dismissal for Compose sheets/dialogs. Floating overlay anywhere-dismiss and popup exit animations are not included.
- Add gesture-policy regression tests and document the ARCSTREAM scene-engine audit and phased port plan. The scene port is NOT implemented; this release does not claim to fix the reported broken scene engine.
- Physical-device visual, gesture, performance and stream-playback acceptance remains pending; generated design illustrations are excluded.

## 0.5.61-dev

- Separate Glass, Neumorphism and Clay into dedicated renderers with reusable platform-independent material recipes; remove stacked mixed-engine skins.
- Glass gains explicit translucent fill, pink/cyan colour transmission, pressure-sensitive sheen, bright rims and an unblurred ambient fallback on older Android.
- Neumorphism uses matching opaque surfaces, paired directional feathered shadows and recessed selected/pressed wells without Clay cushions or Glass reflections.
- Rewrite Clay with opaque pastel cushions, smooth crown highlights, lower bevels, pressure-compressed drop shadows and explicit lilac/periwinkle/blush card subtones.
- Remove Settings' fixed blue wallpaper override, centre its icon wells, and make every colour family respect Light/Dark/System while preserving saved palette identifiers.
- Refresh Appearance palette names, swatches and explanations; distinguish raised Clay and recessed Neu diagnostic rows.
- Add recipe regression tests. Generated design illustrations are not bundled or evidence of pixel-exact reference matching; physical-device visual/performance acceptance remains pending.

## 0.5.60-dev

- Apply dynamic material, palette and light/dark styling to floating controls, guided startup and shared Settings widgets.
- Refresh overlay theme roles without changing mute state or creating additional chat pollers.
- Add native HUD gradient optics and six production Settings screenshot probes.

## 0.5.59-dev

- Extend active material/palette/light-dark styling to guided startup, Settings widgets, floating HUD backgrounds, destination rows, switches and chat refresh hooks.

- Rebuild shared material rendering from the supplied theme-studio specification: Clay arched domes, Glass diagonal reflections, and Neu sculpted contours/wells.
- Add native cached gradient/path skins without per-surface bevel bitmaps; preserve backdrop sampling, focus indicators, saved material selection and real streaming behavior.
- Bundle OFL Inter, Nunito and JetBrains Mono typography, with no runtime font downloads.
- Add a violet/indigo default light finish and corresponding dark finish; retain alternate colour palettes.
- Add six actual production-component native-graphics screenshot probes for three engines in light/dark. Visual/device acceptance pending.

## 0.5.58-dev

- Isolate startup transport failures and retries per output; remove global startup rollback of healthy siblings.
- Bound initial connection attempts and recover live outputs with no socket-byte progress, using the existing recovery scheduler.
- Require socket bytes as well as sent-video counters for initial media proof.
- Scope YouTube stats callbacks and external-completion stops to their worker generation.
- Persist bounded, redacted critical stream reports using existing crash diagnostics; show COPY LOGS in-app and on next launch.
- Add startup recovery, retry exhaustion, long-run progress and redaction regression coverage. Physical-device long-session acceptance remains pending.

## 0.5.57-dev

- Reproduce the bitmap overlay inversion in actual Android compositor output; give Android bitmaps their own upright UV mapping without modifying capture/video/FBO transforms.
- Retain early capture-size callbacks until the VirtualDisplay is attached; initialize capture buffers before the first frame and replay the newest size on the GL owner.
- Add bounded native EGL geometry diagnostics after initialization/resize.
- Extend the existing manual APK build/install job with actual compositor pixel assertions, library-renderer/grade coverage and 2K landscape/portrait synthetic evidence. These are not physical MediaProjection/receiver certification.
- Tiny gameplay incident remains under investigation; no unsupported physical-device or 100-cycle acceptance claim.

## 0.5.56-dev (code 67) — Sample-duration audio mixing

- Replace arrival-paired microphone/game packets with bounded PCM reservoirs and fixed 10ms output blocks; preserve packet tails instead of independently padding every short packet.
- Timestamp mixed AAC input by emitted sample duration, retaining the elapsed-realtime clock domain. Recover from long worker stalls without bursting stale audio.
- Preserve independent microphone mute/gains and accessibility speaker voice-chat compatibility. Acoustic speaker feedback is not claimed resolved.
- Add unequal-packet, missing-leg, stereo overflow/restart and long-run 44.1/48kHz timestamp regressions.

## 0.5.55-dev (code 66) — Preserve orientation during legacy-profile recovery

- Fix a confirmed silent portrait-to-landscape reset: invalid saved profile fields previously replaced the entire profile with landscape/FIT defaults.
- Keep explicit orientation, scaling and bounded crop position when repairing a rejected legacy profile.
- Add both-orientation/all-scaling regression cases for invalid codec, resolution, rate, bitrate and audio fields, plus a second persistence round trip.
- This bounded repair does not establish the sole cause of the reported tiny receiver picture. No further rotation or rendering changes are included.

## 0.5.54-dev (code 65) — Capture scaling repair
- Correct capture/output size separation and follow captured-content resizing on API 34+.
- Render shared screen capture through a center-crop GL path instead of baking Android letterboxing into the output.
- Preserve independent FIT/FILL/CROP and fixed encoder canvases; clear resize/frame state on teardown.
- Add repeated resize/geometry regressions. Physical 100-cycle/MediaMTX acceptance remains pending.

## 0.5.53-dev (code 64) — Per-destination orientation enforcement

- Keep 0.5.52 session clocks, capture transforms, audio and transport behaviour unchanged.
- Reject profile/orientation edits during startup or a live stream rather than save a selection that the running encoder cannot apply. Clear stale selected-profile state and refresh the UI after stopped-profile saves.
- Refuse a mixed-orientation handoff that incorrectly requests a shared encoder.
- Set independent AVC rotation metadata to zero and validate each codec's actual visible width/height (including alignment crop) against its own destination. Never accept swapped pixels plus rotation metadata as a substitute for actual landscape/portrait AVC pixels over RTMP.
- Report per-destination codec-verified canvas dimensions and orientation beside bitrate; remove reliance on the requested-profile label as proof of application.
- Add saved-profile → mode-selection → routing → wire-plan integration checks for both orientation assignments, plus mismatched/rotated encoder rejection checks.
- This is an orientation-enforcement repair candidate. The reported two-portrait receiver result has not been reproduced on a physical phone; this build does not claim to establish its sole cause or certify receiver-side recovery.

## 0.5.52-dev (code 63) — Independent-output audio/video clock repair

- Fix the independent encoder's video timestamps: use session-relative elapsedRealtime timestamps, matching RootEncoder AAC instead of publishing absolute System.nanoTime values alongside session-relative audio.
- Set one epoch before independent outputs start, use it for shared AAC and all video surfaces, and preserve it across output reconnects.
- Add regressions for long device uptime, shared audio/video time, reconnect continuity and monotonic presentation.
- This is a repair candidate for single-output-working / combined-output-stalling reports. Receiver-side phone testing remains required; connection or API LIVE alone is not picture verification.

## 0.5.51-dev (code 62) — Mixed-orientation capture repair candidate

- Compose each independent output crop with the actual SurfaceTexture producer transform; preserve Android's buffer flips, rotation and crop adjustment instead of sampling as an identity texture.
- Do not encode synthetic black canvases before the first captured frame. Fail clearly if no first capture frame arrives within 10 seconds; retain static-screen repeats after a real frame.
- Prevent independent-engine notifications from being overwritten by idle/connecting legacy single-engine state.
- Distinguish encoded-video transport readiness from YouTube receiver verification; include Direct event ID and API phase in expanded notifications.
- Retain the 0.5.50 distinct-key allocator and bounded explicit YouTube recheck action.
- Mixed landscape/portrait is supported through two independent encoder pipelines subject to actual device capabilities. This path currently requires Standard picture processing. Three differently rendered destinations remain unsupported.
- Automated regression and APK install checks do not certify phone-to-YouTube playback. Publish as a repair candidate pending physical receiver acceptance; do not treat a black Studio preview as solved solely by CI.

## 0.5.50-dev (code 61) — YouTube multistream key allocation and bounded verification

- Exclude keys assigned to selected vertical/manual YouTube outputs when Direct reuses an idle stream; retain duplicate-key safety checks.
- Stop viewer-statistics polls from automatically renewing expired LIVE-confirmation windows.
- Add an explicit, bounded RECHECK YOUTUBE LIVE action to the floating multistream controls; preserve dual-feed readiness and stop confirmation.
- Correct the Stream page's configuration-chain text and add regression tests.
- Studio same-event vertical association and physical-device/receiver acceptance remain manual checks, not claims made by this build.

## 0.5.49-dev — ARCSTREAM floating HUD and source-aware Audio Studio

- Replace the floating-only surface/tabs/pill with dark navy gaming HUD tokens, inline metrics, compact encoder/destination layout and blue active controls. Preserve existing overlay lifecycle, chat, independent mutes, bitrate requests, position/clamping and stop confirmation.
- Add real Audio Studio controls and bounded persistence: microphone software bypass, noise blend, speech-qualified AGC, clarity, source gains, independent game tonal/dynamics processing and stream master peak ceiling/meters.
- Reuse the existing split capture and add DSP to RootEncoder's game-only effect hook; avoid double native/software NS. No local monitoring, proprietary Samsung effects or universal speaker-DSP claim.
- Add DSP, persistence/source-state and production View render tests. Physical S25 Ultra, exact screenshot fidelity and full receiver audio acceptance are not yet verified. This is an implementation checkpoint, not an audio-quality certification.

## 0.5.48-dev (code 59) — Identity-based YouTube preflight and embedded setup

- Allow Direct plus manual YouTube RTMP with distinct keys on the same public ingest host; preserve duplicate URL/key rejection across protocols and primary/backup hosts.
- Accept Studio-supplied primary or backup servers for the distinct vertical key instead of forcing backup routing.
- Wait for both selected YouTube feeds to connect before requesting LIVE, clearing readiness on reconnect/failure.
- Embed RTMP add/edit, vertical enable/save, destination quality/FPS/bitrate/orientation and audio selection in the startup guide. Done advances configuration; Skipped/Applied report actual selected/saved state, not receiver success.
- Preserve saved dual-feed quality while enforcing correct feed geometry. Keep consent, encrypted keys, output capacity checks and real startup errors.
- Document the unresolved same-event Studio association limitation: Direct creates a new event; the app does not prove a saved second key belongs to it.

## 0.5.47-dev — Guided startup pipeline and preserved startup errors

### Repairs
- Fixed the false orientation warning: landscape 1280×720 and portrait 720×1280 at the same 720p/30 rung are different outputs and are allowed. Removed the contradictory one-group encoder summary on invalid/empty assignments.
- Orientation controls explicitly say Move to Landscape/Portrait, scroll to expose all platforms, refresh from saved profiles and retain the destination's codec/audio/bitrate settings on orientation changes.
- Service destruction no longer overwrites a specific startup failure with generic "Broadcast service stopped". Unexpected termination reports its last checkpoint.
- Added attempt-scoped command acknowledgement and key-free service checkpoints: command receipt → validation → capture attachment → encoder preparation → connection. Progress can be recovered after missed broadcasts when returning from Android permission UI.
- Added visible in-app guided pipeline cards/popups and recoverable startup errors. Capture-result/preflight exceptions now have a user-visible boundary. Floating-controls restoration cannot misreport an already-dispatched stream as a service-dispatch failure.
- Added bounded startup monitoring and late-cancelled-command fencing. No automatic timeout while the user reviews Android permission dialogs; no saved/reused MediaProjection consent.

### Step-by-step guide
1. Confirm the app header says **0.5.47** after installation. Open **Stream → GO LIVE** or **Open startup guide / progress**.
2. **Step 1: Platforms.** Toggle each intended platform ON in the guide. If configuration is missing, use Add/Edit on Stream. Direct YouTube needs a linked account; RTMP destinations need their own URL and key. Provider-issued URLs remain required where no universal endpoint exists.
3. **Step 2: Output.** Choose Same output for selected platforms to copy the first selected platform's full profile, or open Video Quality to retain individual settings. Same profiles use shared encoding; different profiles are limited to two independent outputs. Both landscape and portrait may use the same quality/FPS rung. To move a platform, use its explicit Move to button. Turn off YouTube Dual vertical before requesting identical output everywhere.
4. **Step 3: Review.** Confirm the existing publication summary, including destinations, privacy and audio. The guide does not automatically approve publication.
5. **Step 4: Android permissions.** Allow audio if requested. In Android's real screen-sharing picker choose One app or Entire screen and confirm sharing. Dismissing that picker cannot start capture. Overlay/Accessibility permission is not a substitute.
6. **Step 5: Automatic progress.** After sharing, the guide advances when the Activity/service actually reaches each checkpoint. Hide/reopen it without cancelling, or use Cancel startup / Stop stream. If a step fails or reaches its bound, read the popup's reason and use Start again for a fresh reviewed attempt.
7. **Check every receiver.** LIVE/PARTIAL is service-reported state, not proof of real viewer-side quality. Verify incoming video AND audio separately on every platform. Manual-key services may require a final dashboard Go Live action depending on their auto-start settings.
8. If it still fails, report the installed build, last checkpoint/detail, whether the foreground capture notification appeared, device/Android version and redacted diagnostics. Never send stream keys or OAuth tokens.

### Limits
- The screenshot that prompted this repair showed build 0.5.45. Install this APK before reproducing the new guide/checkpoints.
- Automated tests, APK packaging and emulator launch do not certify authenticated physical-device streaming, microphone quality, thermal behavior or provider account eligibility.
- Activity-side monitoring cannot recover an unresponsive app looper, vendor codec/native deadlock or OS kill. Such failures still need device/ANR evidence; the guide does not fabricate successful capture or connections.
- Retains the existing pinned development signing identity. No AAB/Play publication is included.

## 0.5.46-dev — Multistream setup and capture-consent startup repairs

### Changes
- Added platform presets to Stream → Add RTMP Destination, a Multistream heading, selected count and a Same output for selected platforms action.
- Successful new destination saves now select that destination for the next GO LIVE. Settings no longer announces success unconditionally.
- Matching copies the first selected platform's full video/audio profile to the other selected platforms and saves Custom mode to retain exact values. Unselected profiles are preserved. YouTube Direct is first when selected.
- Added editable server defaults for Twitch, YouTube manual-key RTMPS and Facebook Live. Kick, TikTok, Instagram and Custom require the server and key issued by the user's account; removed assumed account/region-specific hosts. Existing saved endpoints are not overwritten.
- Revalidated destination readiness after Android capture consent and removed legacy URL substitution for unresolved custom endpoints.
- Fixed stale READY/provisioning state after returning from permission UI, missing capture-denial detail, hidden idle-state errors, foreground permission handoff and late permission results after Cancel.
- Added source-contract and Kotlin regression tests. Retained existing audio cleanup, floating controls, privacy safeguards and independent-output support.

### Step-by-step multistream setup
1. Open **Stream → Add RTMP Destination**. Choose a platform (scroll the choices horizontally). For Twitch, YouTube manual key or Facebook, check the prefilled server and paste your own key. For Kick/TikTok/Instagram/Custom, paste BOTH the server URL and key from that platform's publishing dashboard. Platform RTMP/Live Producer access may be required.
2. Save and repeat for each destination. Successful additions are selected automatically. Confirm every intended destination's toggle is ON and turn unwanted ones OFF.
3. For YouTube Direct, link your account in Accounts and turn the YouTube row ON; Direct obtains its endpoint during provisioning. Manual YouTube key mode is separate. Do not publish Direct and manual-key outputs to the same ingest/key.
4. To send identical output everywhere, select at least two platforms and press **Same output for selected platforms**. Turn off **YouTube Dual vertical** in Video Quality first if enabled; that feature intentionally overrides a separate portrait feed. Matching is a one-time copy, not a permanent link between profiles.
5. Review Video Quality and the output-plan preview. Matching profiles use one shared encoder with separate network connections. Different profiles use independent encoders, currently limited to TWO destinations. Choose resolution/FPS/bitrate accepted by all selected services; for diagnosis, a mutually supported 720p/30 profile is useful. If you edit one profile later, match again when identical output is intended.
6. Review title, privacy and audio. Tap **GO LIVE**, accept the publication summary, keep the app foregrounded through YouTube preparation, grant audio permission if requested, then choose One app or Entire screen and confirm Android screen sharing. Overlay/Accessibility permission never replaces screen-capture consent.
7. Verify incoming video AND audio on EACH receiving platform. Selected, configured or provisioned does not mean LIVE. Manual-key services may require a final Go Live action in their dashboard depending on auto-start settings. If capture is denied or startup fails, read the Stream status, cancel the attempt if needed, and retry after fixing the named problem.
8. Press **STOP** to end the session. A destination added during a running stream is for the next GO LIVE; hot-add is not advertised as verified.

### Verification limits
- Automated source checks cover wiring/contracts; Android workflow results cover compilation/tests/lint/packaging and emulator install/launch, not authenticated end-to-end multistream on a physical phone.
- Real receiver acceptance, device audio/listening, thermal/endurance and 16 KB runtime acceptance remain pending. Upload bandwidth is required per destination even with one encoder. No provider eligibility, Play approval or universal device capability is promised.
- APK retains the existing pinned development signing identity. This release is not a Play-signed AAB.

## 0.5.45-dev — Audio cleanup, multistream reliability and privacy hardening

- Added local microphone-only adaptive steady-noise reduction, rumble/hiss filtering and speech-qualified automatic gain with lower boost limits to avoid amplifying fan noise.
- Preserved the gentler Accessibility/speaker-compatible path for acoustic teammate voices; internal game playback is not voice-filtered.
- Fixed independent/shared microphone-effect parity, verified effect enablement, microphone-stall handling, audio reprepare cleanup and mixer timestamp/worker safety.
- Hardened multistream startup, teardown, keyframe requests, reconnect/media watchdog handling and late shared-output metadata.
- Strengthened internal IPC, TLS identity checks, diagnostic redaction, provider unlink/chat-state cleanup and scene/media privacy boundaries.
- Added regression sources and exact-APK native-page alignment attestations. Retained the restored UI, floating controls, 2K/30 defaults and Public default for new YouTube metadata.
- Physical-device listening, authenticated streaming, thermal/endurance and 16 KB runtime acceptance remain pending. Fan reduction is not measured or guaranteed; frequency overlap can affect quiet speech. This is not a Play approval or production-signing certification.

## 0.5.44-dev — Restore pre-rewrite UI and repair local stream controls

- Restored the complete 8256edf working source baseline (not the ARCSTREAM rewrite).
- YouTube and Custom RTMP output defaults are 1440p (2K) at 30 FPS. One-time upgrade resets existing profiles to this requested setup; subsequent edits persist.
- New YouTube metadata defaults to Public. Explicitly saved privacy is preserved.
- Floating controls are shown before YouTube provisioning, not after API/ingest connection.
- Floating bitrate requests now retune each independent MediaCodec; previously they only reached the single-encoder path.
- Live YouTube/RTMP receiver and physical-device performance acceptance still require a configured device/account.

## 0.5.42-dev — Settings fix round: on-device icon/text rendering, direct Google sign-in, accounts in Settings

**CI-compiled release build; not device verified.**

### Fixes driven by on-device screenshots
- Icons, dock selection tile, selected swatch and sheet text were blank on device: the custom inset/raised shadows relied on BlurMaskFilter, which the hardware canvas skips — leaving near-opaque silhouettes over content. Raised plates now use the render system's real elevation shadow and inset wells use gradient inner strokes (no MaskFilter, no native canvas state).
- YouTube sign-in in Settings now opens the real Google account chooser directly (same flow as the GO LIVE gate) instead of routing through the Accounts page.
- New ACCOUNTS section in Settings: YouTube account state (real link status) and Manage accounts (full hub).

## 0.5.41-dev — AetherCast sky-neumorphic redesign (settings, top panel, dock, launcher icon)

**CI-compiled release build; not device verified.** Physical-device acceptance is pending.

### AetherCast redesign
- Settings rebuilt 1:1 in the AetherCast sky-neumorphic language: broadcast-routing pill cards with iOS-style toggles, per-destination status dots and state labels, N-SELECTED counter pill, Add/Edit RTMP bottom sheets, YouTube sign-in sheet routed to the real Google OAuth accounts hub, toast pills, and the appearance card with the 5 real studio palettes.
- Top panel on Settings: AetherCast brand plate (live-truth status dot + Multi-Relay Deck version line) and quick-action cluster. Bottom dock resculpted neumorphic with the same four tabs.
- New launcher icon: AetherCast emblem (hexagon ring + play + signal dot on the brand gradient).
- Streams keys stay in the Keystore vault; Test Port never fabricates latency; no demo or placeholder platform rows.

### Under the hood
- NeuSky design system (raised/inset duotone sculpting, pill toggles, sheets, toasts, brand emblem, nav dock) + pure NeuSettingsPresenter (JVM-tested).
- Ported the release-0.5.40 state (quota correctness, GO LIVE state machine, dashboard parity) onto this branch as commit 61aa662.

## 0.5.40-dev — Working base: Stream tab, dual-output groundwork, quota and theme follow-ups

**Working base. Not device verified.** Physical-device acceptance, YouTube receiver acceptance, and Custom RTMP end-to-end behaviour are NOT VERIFIED. The CI checks in this build cover compilation, unit tests, and lint only.

### Stream tab and destinations
- One Stream tab with destination toggles. Removed items (Output Layout, Quality, Audio and Transport) are relocated, not deleted. Audio source and the encoder test are back in Advanced.
- Custom RTMP no longer defaults to YouTube's primary ingest. Output Layout lists Custom RTMP and its toggle reads the saved destinations. Source-level fix only.

### Dual output (YouTube horizontal and vertical)
- Horizontal 2560x1440 at 60 fps on the Direct key. Vertical 1080x1920 at 60 fps on a second key the user supplies. Not device verified.
- Dual broadcasts only: autostart on the YouTube LIVE transition. Single outputs are unchanged.

### Reliability
- Each output reconnects on its own endpoint with bounded backoff. A healthy output keeps running.
- PARTIAL shows as "PARTLY LIVE". LIVE only when every configured output is live. Stop stays available during PARTIAL. Source-level behaviour; not device verified.

### YouTube chat
- A 404 that is a gateway error is retried with backoff, and is no longer reported as "chat not found".
- The chat-not-connecting report remains unresolved.

### Quota
- Direct: 1,000-unit daily cap with a 300-unit reserve for LIVE transitions.
- Stats poll stays at 20 s. After a quota error it waits 60 s before the next poll.
- The background lifecycle check spends under the reserve, so it cannot use the units a LIVE transition needs.
- Each Direct session logs its unit count to diagnostics at stop. The overlay does not show it yet.
- Chat cadence (the poll interval YouTube requests) is recorded per page. Pacing is unchanged.

### Appearance
- Surface styles: Clay (default), Glass (fully clear, 0% fill; blur on API 31+ only), Neumorphism, and Hybrid (64% blurred fill). Pinned by contrast tests, not device checked.
- Five colour palettes (ProGlass plus four studio palettes), shown by name. The overlay follows the app's colour and surface. Pill and card layouts are unchanged.
- Appearance inspector: a Wallpaper choice (Ambient, Aurora Mesh, Soft Matte, Tactical Grid), Frost blur (0 to 36 dp, glass and hybrid, API 31+), Neumorphic extrusion (50% to 150%), and a Reset. Defaults match the shipped look. Glass stays fully clear (0% fill); the design's 88 to 100% glass opacity is not applied. Source and unit-tested only, not device verified.

### Known limits
- Not in this build: channel-title cache, overlay unit display, the Settings > Advanced change pending confirmation, orientation model confirmation, and the Gemini OAuth poller (not applied).
- Physical device and receiver acceptance are not claimed for any item above.

## 0.5.27-dev — Claymorphism UI redesign: control centre, Output Layout, Broadcast Manager, themes, diagnostics

### Theme engine: Clay, Glass and Neumorphism (source change, not device-verified)
- **Surface style (Settings → Appearance).** Clay (default, unchanged), Glass or Neumorphism. Saved on device as `theme_material_v1` and applied globally to every card, section, icon tile, button, field, nav item and menu row.
- **Interaction states.** Each surface renders rest, pressed, selected and focused. Neumorphic surfaces cross-fade from raised to pressed and sit in their well when selected. Glass surfaces dim their sheen when pressed and take an accent rim when selected. Every style draws a 2dp keyboard focus ring.
- **Hybrid.** A 64% blurred surface with the glass edge, checked to 4.5:1 for every ink.
- **Glass.** Fully clear surfaces over a soft colour field, in the iOS Liquid Glass style: no fill, frosted by blur on Android 12 (API 31) and newer, with a sheen and a rim. On Android 11 and below there is no blur, and the surface is clear with only the sheen and rim. Non-text inks are nudged for 4.5:1 contrast on the clear backdrop. Light mode adds a sheen and an accent tint for selected items. Dark mode uses the rim only, because a sheen was not re-tested at zero fill.
- **Colour themes (Settings → Appearance).** ProGlass (default, follows Dark or Light), plus five fixed studio palettes: Tactical Slate, Soft Pastel, Neon Emerald, Sunset Coral and iOS Midnight. Saved as `theme_palette_v1`. Every ink reaches 4.5:1 on every backdrop, pinned by `StudioPaletteTest`. Hybrid Clay-Glass (a 64% blurred surface) and the overlay (floating bar, card and chat) follow the same theme. Not included: stage wallpapers, corner-radius presets and spring physics.
- **Neumorphism.** One tone per base, soft light and dark shadows, and a 1dp hybrid border for edge contrast.
- **Contrast.** Glass sheen, tint and ink nudge are pinned by `GlassContrastTest` (WCAG 4.5:1 for body text and status inks, on the GLASS palette). The focus ring is pinned at 3:1 (`MgsStyleEngineTest`).
- Layouts, the overlay pill and floating views are unchanged.
- Verification: Development CI and the emulator smoke run are green on `0ef5da7`. Not verified on a physical device or visually. Details in `docs/THEME_ENGINE.md`.

### Quota review (Part A of the shared spec, applied to the existing code)
- **Stats pace stays at 20 s.** The code already documents 20 s as a deliberate freshness choice (60 s was too stale), and the Direct reserve already protects LIVE transitions.
- **Stats back off to 60 s after a quota error** (`DirectStats.nextPollDelayMs`), instead of retrying at the normal pace. Pinned by `DirectStatsBackoffTest`. Not verified on a live account.
- **Chat `quotaExceeded` stays terminal for the day.** Part A's 60 s retry would only repeat a rejected call.
- **Chat 404s** re-resolve up to three times with capped backoff (existing behaviour, unchanged).
- **Not done:** the channel lookup runs once per chat session (1 unit) and is kept in memory, not persisted. A persisted cache needs clearing on disconnect and on account switch, so it is a separate change. Session units are kept in the quota ledgers, but no screen shows them yet; placement needs a decision.

### Quota and theme follow-ups
- **Background lifecycle check uses the LIVE reserve.** It was spending from the full 1,000-unit Direct cap, so it could take the units a LIVE transition needs. It now spends under the same 700-unit stats cap (`DirectSpendReserveSourceTest`).
- **Session units are counted and reported.** Every successful Direct spend adds to a per-session counter, reset at GO LIVE and written to diagnostics at stop. The overlay does not show it yet (placement needs a decision).
- **Chat cadence is measured, not changed.** Each chat page records the poll interval YouTube asked for (`poll_delay_ms`). Pacing is unchanged.
- **Studio colour picker shows the names** (ProGlass, Tactical Slate, and so on), not enum names. Pinned by `StudioPickerTest`.
- **Icon tints on glass and hybrid surfaces** are pinned at 3:1 on every ambient backdrop (`IconTintContrastTest`). Measured by calculation and by test, not on a device.
- **Not changed:** the channel-title cache. A persisted cache needs an account key that is safe across account switches. Not added.

### Fixed (dual-output startup, pre-release build)
- **LIVE now requires media.** A destination shows LIVE only after its RTMP publish is accepted and video has actually been written to its socket. An accepted connection alone shows "connected, waiting for media".
- **Static screens keep feeding the encoders.** The last frame is re-sent at no less than 10 per second, and presentation times stay monotonic on one clock, so an output no longer stalls when the screen does not change.
- **Microphone access is checked before a dual session starts,** and the message names the step to take.
- **Failure messages name the destination and say what to check** (stream URL and key, network, lower resolution or frame rate, screen capture). Secrets and URLs are never shown.
- **The startup deadline names each destination** as "did not connect" or "connected but sent no video".
- Audio capture start failures in a dual session now name the microphone and the other-app check instead of a generic refusal.

### Reported limitations
- Streaming start remains **NOT VERIFIED** on a physical device (user-reported: combined workflow not starting). The UI shows only genuine service-confirmed states and never fabricates LIVE, FPS, bitrate or viewer counts.
- YouTube tags/category/game/thumbnail cannot be sent via `liveBroadcasts.insert`; they are local presets only.
- Dual-output with different profiles remains refused by the engine (same-profile multi-destination only) — unchanged from 0.5.26.

## 0.5.26-dev — Per-destination output settings + single-row live dashboard

### Added
- **Independent per-destination output profiles.** Each destination now owns
  its own orientation, resolution, frame rate, video bitrate/codec/encoder,
  audio codec/bitrate/sample rate/channels, and scaling/crop, persisted by
  stable destination id (`DestinationProfile`, `DestinationProfileCodec`).
  Changing the portrait RTMP profile no longer touches YouTube, and vice
  versa. An upgrading user's existing global setting is migrated into both
  destinations without overwriting an already-stored profile.
- **A genuine encoder plan.** GO LIVE resolves a `LiveOutputPlan`: a single
  destination's profile really drives the encoder (including a real
  `1080x1920` portrait canvas), and the YouTube CDN declaration is taken from
  the YouTube destination's own profile so the declared and encoded renditions
  cannot disagree.
- **Single-row floating live dashboard.** The overlay's stacked text panel is
  replaced by one horizontal pill — app icon, LIVE, title/channel/started,
  preview, separator, then MSGS / WATCHING / VIEWS / TIME and compact controls
  — with a deliberate compact mode for narrow screens that shrinks the row
  instead of wrapping or dropping a statistic.
- **Genuine message count and duration.** `ChatBus` now counts received
  messages outside the 100-message ring (so the figure keeps climbing instead
  of freezing at the cap), and the dashboard's TIME is measured from YouTube's
  authoritative `actualStartTime`, never from the local encoder start.

### Reported limitations
- **Simultaneous destinations with DIFFERENT output profiles is not possible
  in this engine.** RootEncoder 2.8.1 `StreamBase` owns one `VideoEncoder` and
  one GL interface, and `MultiRtmpStream` forwards one encoded buffer to every
  client. Rather than silently sending, say, landscape 1440p to a portrait
  destination, GO LIVE refuses the combination and names both destinations and
  the differing field. Same-profile multi-destination streaming is unchanged.
  See `docs/INDEPENDENT_DESTINATIONS_PLAN.md` for the phased path.
- **The preview thumbnail is an honest placeholder.** MediaProjection renders
  directly into the encoder's input surface, so no bitmap exists to sample
  without adding a second capture surface.

### Verification boundary
- Development CI green (25/25 steps: unit tests, lint, release+debug APK,
  signing verification, packaging attestation). Emulator smoke green (AVD
  boot, install, launch, instrumentation). Those prove compilation, the suite
  and installability — they do **not** prove real YouTube connectivity, and
  they cannot prove S25 Ultra encoder behaviour at 2K60. The physical-device
  acceptance matrix (YouTube-only 1440p60, RTMP-only portrait 1080p60, both,
  dashboard behaviour, external stop) remains **DEVICE TEST REQUIRED**.

## 0.5.26-dev — YouTube Direct declares the real stream profile

### Fixed
- **The API request declared a deprecated field and no frame rate.** `liveStreams.insert` sent `cdn.format` (e.g. `"1080p"`), which YouTube deprecates, carries no frame rate, and accepts any string — so a 1440p60 session and a 1080p30 session were indistinguishable to the API. The request now carries `cdn.resolution` + `cdn.frameRate` + `cdn.ingestionType`, built from the same quality/fps selection the encoder uses. Every selectable profile is now pinned by test to send exactly its own rendition, and a declaration outside the documented tables is refused before any quota is spent.
- **Provisioning never received the session's real quality.** Every session silently declared the default because the call site passed no profile. `MainActivity` now captures the selected quality/fps *before* the provisioning worker starts (so a mid-provisioning change of the picker cannot desynchronize the request from the encoder) and hands it to `DirectProvisioning`, which records it as `Provisioned.declaredProfile`.
- **Stream reuse could silently contradict the declaration.** A stream minted for 1080p30 could be reused for a 1440p60 session, making the API declaration a lie with no error at insert time. Reuse now compares the stream's stored `cdn.resolution`/`cdn.frameRate` with this session's profile. A stream that states no rendition stays reusable — unknown is not contradictory, and replacing it would cost 50 quota units for nothing.
- **An insert that silently kept the monitor stream looked like success.** The response is now validated: a stored `enableMonitorStream: true` cannot go live on ingest with this app's direct `live` transition (it only ever requests `live`, never `testing`), so it is reported as a retryable `ingestConfigRejected` instead of a healthy session that never appears on YouTube. Only an *explicitly stated* monitor stream counts — an absent field stays unknown rather than being invented into a failure.
- **Duplicate chat workers.** `ensureWorker()` started a new thread on every call while an existing loop was still alive, so `start()` + `beginLink()` + a grant left several loops polling at once (duplicate polls, out-of-order state posts, and the `interrupt()` wake-up landing on the wrong thread while older loops slept out their park). Exactly one worker now runs; a live one is woken, and a stopped-but-unwinding one is joined before its replacement.
- **"Connected but still says link your account".** The authorization path decided "no link in progress" from a snapshot taken *before* the blocking silent-authorize call, so a link armed during that window got a bogus ERROR followed by a long park. The arming flags are re-read after the call, and an armed link gets the short wake-up.

### Verification boundary
- Mocks no longer answer success to everything: the stream endpoint rejects the deprecated `cdn.format` and an incomplete `cdn` block (`400 invalidParameter`) and records the declared rendition, and broadcast transitions follow the real rules (terminal complete/revoked, monitor stream gating `live`, going live activating the ingest stream).
- Development CI: unit tests + lint + release/debug APK + signing verification + packaging attestation all green. Emulator smoke: AVD boot, install, launch and instrumentation green. These prove the code compiles, the suite executes and the APK installs — they do **not** prove real YouTube connectivity, and they cannot prove S25 Ultra hardware encoder capability (that remains a device test).

## 0.5.26-dev — YouTube sign-in now actually connects the account

### Fixed
- **Sign-in never read as connected.** The Accounts card derived `CONNECTED` from *authorization + a LIVE chat feed*. A linked account with no broadcast yet parks at "waiting for your broadcast", so the card sat on CONNECTING/AUTH REQUIRED forever — the exact "logged in but YouTube is not connected" symptom. For YouTube a recorded grant is now the link (chat feed state stays a chat nuance); Twitch keeps its connection-driven mapping.
- **GO LIVE trapped in a re-link loop.** `startProvisioning` asked for a grant while the YouTube provider was disabled: `interactiveGrant()` recorded the token, but `reviveIfEnabled()` skips disabled providers, so nothing ever started a worker. GO LIVE now enables the provider before opening the sign-in UI, and a one-shot resume finishes the GO LIVE it started (20 s bounded wait for the executor-delivered grant, denial/failure surfacing the real reason). Manual GO LIVE clears a stale wait.
- **GO LIVE button stayed disabled after a successful sign-in.** `canGoLive`/`goLiveBlockReason` were computed only when some unrelated state changed. They are now re-derived on a 1.5 s tick while the activity is shown.
- **A valid sign-in still produced no broadcast (auto-start trap).** New broadcasts were inserted without `contentDetails`, so YouTube defaulted `enableMonitorStream=true`/`enableAutoStart=false` and refused to go live on ingest without a manual transition. Insert now sends go-live-now `contentDetails` (`enableAutoStart:true`, `recordFromStart:true`, `monitorStream.enableMonitorStream:false`); auto-stop is left OFF so the app ends the broadcast explicitly. Reuse rejects a broadcast that cannot be started.
- **Boolean fields were decoded as null.** `parseBool` read booleans through a string accessor, but JSON `true`/`false` parse as non-string values, so `autoStart`/`monitorStreamEnabled` always fell back to the defaults and every reusable broadcast looked unstartable. Now decoded through the typed accessor.
- **"No YouTube channel" was reported as a login problem.** Google accounts without a channel answer `youtubeSignupRequired`/`channelNotFound`; the app asked the user to sign in again (which changes nothing) and hot-looped. It now halts with the real reason and surfaces NO CHANNEL with a "create channel" action on Accounts, the Stream destination card, the chat panel, the overlay, and the GO LIVE block reason.
- **Disconnect did not stick.** `unlink()` only dropped the cached token; Play services silently re-minted the same grant on the next start, so the account reconnected itself seconds later. Disconnect now revokes the grant (`oauth2.googleapis.com/revoke`, with the GMS cache-clear fallback), remembers the newest token from every grant path, suppresses silent re-auth until the user links again, and wakes the worker so the disconnect is visible immediately.
- **A permanent API error spun "reconnecting" forever.** Permanent 4xx responses (disabled API, insufficient permissions, invalid request) now halt with the exact reason instead of hot-looping, and a halted worker revives through the normal start path.
- **Failed sign-ins were undiagnosable.** The status line now always carries the machine-readable YouTube reason in brackets; the OAuth registration identity (package + signing SHA-1) is breadcrumbed before every sign-in and named in the "error 10" message, so an unregistered Android OAuth client is fixable from the phone.

### Verification boundary
- JVM harness: 1544/1544 (1543 baseline + new), no existing test weakened. New `YouTubeChannelConnectTest` covers the no-channel mapping, permanent-4xx halt and revive, disconnect-suppress-and-revoke, and reason visibility. Gradle/APK builds still unavailable in this sandbox; device verification on Galaxy S25 Ultra still required.
- Google Cloud Console action still required by the app owner: register the Android OAuth client for package `com.jubersaleem.mobilegamingstreamer` (and `.debug`) with SHA-1 `FB:37:E9:28:27:B4:00:E5:32:40:DE:76:DE:0B:67:78:8B:3E:CD:49`.

## 0.5.26-dev — Multi-destination GO LIVE gate + custom RTMP account management

### Added
- Accounts & Integrations: Custom RTMP destinations section with add/edit/delete, encrypted-on-device stream-key storage (vault slots), ready/needs-setup status, and GO LIVE selection toggles.
- Behavioral JVM regression tests: `SessionLifecycleBehaviorTest` (StartupSessionGate/StopPendingLatch/output isolation) and `QuotaAccountingBehaviorTest` (quota settlement/refund behavior).

### Changed
- GO LIVE gating/handoff now uses persisted `LiveSelection` over YouTube + custom RTMP destinations, with legacy `StreamDestination` fallback/sync for backward compatibility.
- `startBroadcastFlow` validates selected multi-destination set via `LiveSelectionPolicy.blockReason` and keeps legacy default manual server/key flow compatible.

### Verification boundary
- `python3 scripts/check_duplicate_imports.py` and `python3 scripts/verify_release_readiness.py` passed locally in this sandbox.
- JDK/Gradle/Android SDK not available in this sandbox: unit tests, lint, debug/release APK builds, CI, and emulator/device verification were **NOT RUN** here.
- No GitHub release/tag/PR created. Physical-device verification on Galaxy S25 Ultra still required.

## Unreleased — Phase M streaming quality (M2–M8, not device-verified)

### Added
- M2 pre-flight encoder gating: background `MediaCodecList` probe (hardware AVC + surface input + `areSizeAndRateSupported`) dims unsupported resolution/FPS options before streaming; fail-open; 1440p ceiling preserved; prepare-and-fallback ladder unchanged as the mandatory backstop.
- M3 bitrate safety: per-profile min/default/max ranges, prepare-time and on-the-fly clamping (service is the authority; overlay presets unchanged), per-profile guidance, and a manual step-down suggestion under network pressure. No automatic switching, no ABR claim.
- M4 encoder configuration: I-frame interval 1–4s (2s default), verified against RootEncoder 2.8.1 sources; H.264 profile/level deliberately stay at the library default (documented); hardware encoding mandatory; encoder init failure keeps "Try 720p30" guidance; profile fallbacks are now messaged in status and recorded in diagnostics.
- M6 streaming telemetry: measured sender drops (labeled as network backpressure — encoder-side drops don't exist in the library and are never shown), encoder/sender/network progress flags, and a recommendation-only surface-recreation hint in the workspace health card. No automatic recovery trigger; capture reauthorization untouched.
- M7 workspace: extended video-profile card (gated resolution/FPS, manual bitrate selector, I-frame selector, live health card). No redesign; accounts, chat, scenes, overlays, and floating controls untouched.

### Verification boundary
- M5 HDR documented no-go: SDR only, nothing advertised.
- JVM harness: 1239/1239 (1200 baseline + 39 new), no existing test weakened; release-readiness audit and duplicate-import check pass. CI NOT RUN (no authorization — no push yet). Two-hour stream, per-profile matrix, thermal, and A/V sync require USER physical-device testing.

## Unreleased — Accounts & Integrations hub

### Added
- New Settings → Accounts & Integrations page (`ACCOUNTS` route, system-back returns to Settings, restorable across process death): one card per live platform plus a non-functional Coming Soon section.
- YouTube card reuses the existing Play-services `AuthorizationClient` flow (account picker + consent via `YouTubeAuthActivity`, silent renewal, in-memory tokens only): connect, disconnect, reconnect/authorization-required and error/retry states, and the API quota note. No duplicate OAuth flow, token store, or provider instance.
- Twitch card preserves the device-code flow: connection status, Client ID field with dev-console instructions (`dev.twitch.tv/console` → Applications → Register Your Application; no secret needed), verification URL + user code, disconnect/unlink, retry and authorization-required states.
- Coming Soon cards for Kick and Facebook Live, researched against the official docs (`docs/INTEGRATIONS.md`): no buttons, cannot start OAuth. TikTok LIVE and Rumble evaluated and rejected (no public official chat API).
- Pure account-link status/action model (`studio/accounts/AccountLinkState.kt`): Not connected / Connecting / Connected / Reconnecting / Authorization required / Configuration required / Connection error; Connected only after actual provider authorization.
- 24 hub tests (status mapping, connect plans, catalog pins, shared-provider delegation, navigation/secrets/Coming-Soon structure).

### Fixed
- L-H3: rewrote the stale video-ID/WebView chat copy in the in-app Privacy Policy, `docs/privacy-policy.html`, and README to describe the real Google-authorization and Twitch device-code flows.
- L-H4: the overlay's client-ID hint now points at the real destination (Settings → Accounts & Integrations).

### Verification boundary
- JVM harness: 1200/1200 (1176 baseline + 24 new), no existing test weakened. Android compilation, unit tests, lint, APK and emulator install verified via GitHub Actions CI on this branch. Physical-device OAuth and live chat round-trips still USER TEST REQUIRED.

## 0.5.25-dev — Build repair: Studio actions wiring + Play-services token invalidation

### Fixed
- Restore `:app:compileDebugKotlin`: add the missing `onAddViewersLayer`/`onAddStatusLayer` actions to `StudioActions` (with the convention's no-op defaults) and forward them through `SceneEditorScreen` to `LayerManagerSheet`, matching the `MainActivity` call site. Viewers and status scene layers are preserved; no call-site behaviour changes.
- Replace the non-existent `AuthorizationClient.clearToken`/`ClearTokenRequest` API with `GoogleAuthUtil.clearToken` for YouTube token-cache invalidation in `PlayServicesYouTubeTokens.dropCached`. Silent authorization, hourly renewal, unlink and reauthorization flows are unchanged; play-services-auth stays at 20.7.0.
- Fix `VaultChatTokenStore.load` using `return` inside an expression-body function (block body, same semantics).

### Verification boundary
- JVM harness: 1176/1176, no existing test weakened. Android compilation, unit tests, lint, APK packaging/signing and emulator install verified via GitHub Actions CI on this branch. Physical-device testing on the Galaxy S25 Ultra still required.

## 0.5.24-dev — Throwable-total capture reauthorization (RTMP survives restart)

### Fixed
- Harden the capture-reauthorization path so an unexpected throw (even an `Error` from device-specific framework or library behaviour) during capture attach can never crash the process that carries the live RTMP broadcast. The attach sequence is now Throwable-total: tracked just-built resources plus an outer boundary funnel every throw through the just-built-resources cleanup, with a last-resort net around the cleanup itself.
- Isolate both projection-death callbacks (initial start and reauth attach) and the status-notification publish against unexpected throws, so capture interruption, attach, denial, and timeout handling degrade to log lines instead of process death.
- Add 12 reauthorization-isolation regression tests (`StreamReauthIsolationTest`): attach totality, just-built-resource tracking, both crash-isolated `onStop` sites, notification-fault isolation, multi-episode torture walk, shared consent site, and destruction-during-interruption reset.

### Verification boundary
- JVM harness: 989/989 (977 baseline + 12 new), no existing test weakened. Device/CI verification still required: Gradle compile, unit tests, lint, release APK, emulator install/launch/lifecycle, and the on-device RTMP regression matrix on the Galaxy S25 Ultra.

## 0.5.23-dev — Safe speaker mute, tuned voice chain, premium clay system

### Fixed
- Rebuild the floating-panel local speaker mute on an ownership policy: the previous music volume is recorded, restored exactly once on unmute or overlay destroy, hardware-button changes always win, only the music stream is touched, and failures are logged instead of swallowed. The stream mix is never affected.
- Stop a live screen-capture projection defensively when the capture-test service is destroyed.
- Make platform echo-cancellation/noise-suppression attach idempotent, log unavailable or failed effects, and skip them explicitly on the BGMI speaker route so acoustic teammate voice is preserved.
- Correct the Tools page RTMP row to report STREAMING while live instead of a stuck CONNECTING label.
- Centralise broadcast-status interpretation so the app, overlay and Studio page agree on standby/starting/live/error, and give the Studio hero and top bar a truthful error state.

### Added
- Add a capture-diagnostics well on the Audio page reporting the running session's microphone source, external input, stream-audio mute and capture state.
- Add a session footer to the floating panel repeating the stream-audio toggle and microphone route.
- Add a single clay design-token contract (`docs/DESIGN_TOKENS.md`): one palette, explicit semantic colors, depth presets and overlay fills; no screen scatters its own brand colors.
- Add TalkBack support: control roles and labels, page-title headings, one announcement per broadcast transition, and content descriptions on every overlay control.
- Add JVM unit tests for the speaker-mute policy, status classification, announcements and the audio-source fallback matrix.

### Changed
- Retune the studio voice chain conservatively: gentler noise gate that preserves quiet speech, slower asymmetric auto-gain, softer compression and a subtler presence lift.
- Retune status tones: teal live, green healthy, graphite standby, violet information, new amber warnings for degraded-but-working states, red reserved for errors and destructive ends.
- Rebuild the floating panel as dark graphite glass with mono status and IDs, 48dp controls and token-matched action colors.
- Synchronise the in-app version label with the Gradle version through one constant enforced by the release-readiness audit.

### Verification boundary
- CI verifies compilation, unit tests, lint, APK packaging and the pinned signing certificate. Voice-chain tuning, AEC/NS behaviour, BGMI routing, speaker-restore flow and TalkBack announcements still require testing on the Galaxy S25 Ultra.
- Android playback capture remains subject to the game's playback usage and capture policy. Accessibility microphone sharing does not grant unrestricted access to protected playback streams.

## 0.5.22-dev — Glip-style concurrent microphone capture

### Added
- Add an explicit, user-enabled Android Accessibility Service for the concurrent microphone-capture path used by Glip/RootEncoder.
- The service does not retrieve window content, inspect screen text, perform gestures or automate other apps; it listens only for window-state events required by the accessibility-service declaration.
- Route microphone recording through a manager created by the connected accessibility-service path.
- Select Android microphone sources using the observed Glip pattern: DEFAULT with the accessibility bridge and built-in microphone, VOICE_RECOGNITION with an external headset, and MIC as the fallback when the bridge is disabled.
- Keep AEC/NS from suppressing acoustically captured phone-speaker voice on the built-in speaker route; the existing high-pass filter and independent internal-playback mixer remain active.
- Add an in-app setup control that opens Android Accessibility settings and reports whether the bridge is enabled.
- Add unit tests for all three microphone-source selection cases.
- Add an on-device studio voice chain for the microphone path: noise gate with hysteresis, slow automatic gain, soft-knee compressor and presence EQ on top of the existing high-pass filter and platform AEC/NS.
- Report live echo-cancellation, noise-suppression and voice-optimizer state from the broadcast service to a new Voice Optimization card on the Audio page.
- Add JVM unit tests for every voice-chain stage: gate open/close/release, AGC boost/freeze/unity, compressor curve, presence EQ response, full-chain level and stereo handling.

### Changed
- Redesign every page, menu, dialog, card, input, button and navigation surface with the full claymorphism pattern: raised clay cards with soft opposing shadows, recessed wells for fields and selectors, and tactile pressed/selected states.
- Apply one clay-only appearance across Studio, Stream, Audio, Tools, Settings, About, Legal and the floating-control overlay; the legacy Classic skin and theme switcher are removed.
- Separate Compose rendering (`StudioShell`, `StudioUiState`, `StudioActions`) from the activity's streaming, permission, overlay and key-persistence behaviour; no streaming, audio, permission or persistence behaviour changes.

### Verification boundary
- CI verifies compilation, tests, lint and APK packaging. Actual concurrent BGMI voice-chat capture, speaker audio pickup, echo behaviour and YouTube audio output still require testing on the Galaxy S25 Ultra.
- Android playback capture remains subject to the game's playback usage and capture policy. Accessibility microphone sharing does not grant unrestricted access to protected playback streams.

## 0.5.21-dev — APK installation and signing continuity

### Fixed
- Pin one development signing identity in the repository, explicitly configure Android Gradle Plugin to sign debug APKs with it, and use that certificate for every pull-request, branch-push and manually dispatched APK.
- Verify the APK certificate fingerprint against the pinned keystore before packaging or publishing.
- Keep the requested 60 FPS across lower-resolution hardware fallbacks before dropping to 30 FPS, and cover fallback ordering/orientation with unit tests.
- Remove event-scoped Actions cache signing-key drift from the distributable build path.
- Because the historical 0.5.19 and 0.5.20 APKs were already signed with different certificates, users upgrading from either historical build may need one uninstall/reinstall to move onto the pinned identity.

### Verification
- CI checks the APK signature and exact certificate fingerprint. Device installation still needs confirmation on the Galaxy S25 Ultra.

## 0.5.20-dev — Video frame pacing and capture smoothness

### Fixed
- Pace OpenGL screen-capture frames to the selected H.264 encoder FPS instead of allowing the display refresh rate to feed the encoder unchecked.
- Match MediaProjection forced-render fallback cadence to the active 30/60 FPS profile rather than a fixed 15 FPS.
- Preserve the existing hardware H.264 profile fallback, RTMP transport, audio sources and stream lifecycle.

### Verification boundary
- CI verifies compilation, unit tests and lint; sustained 30/60 FPS, frame pacing and thermal performance still require live testing on the Galaxy S25 Ultra.

## 0.5.19-dev — Audio capture lifecycle hardening

### Fixed
- Release both AudioRecord instances safely when stream preparation fails before recorder threads start.
- Attach AEC/NS explicitly to the microphone AudioRecord session and release those effects during stop; playback capture never receives microphone effects.
- Keep the audio-source cleanup path safe for partial startup and repeated stop/release calls.

### Verification
- Re-run JVM DSP/mixer tests, Android lint and APK compilation in CI.
- Device validation of actual BGMI voice routing, echo cancellation, noise suppression, audio route changes and long sessions remains required.

## 0.5.18-dev — Microphone DSP and isolated game-audio mixing

### Added
- Capture microphone and eligible Android playback using independent AudioRecord sessions.
- Attach Android platform Acoustic Echo Cancellation and Noise Suppression to the microphone session only; game playback bypasses voice processing.
- Add an 80 Hz microphone high-pass filter for handling noise, low-frequency rumble and wind/plosive energy.
- Add PCM mixing with peak headroom protection and move stream audio input to 48 kHz.
- Add JVM tests for high-pass response, speech-band preservation, mixer headroom and microphone continuity when playback frames are absent.

### Audio capture limits
- Microphone and captured game playback are processed independently, then combined into one AAC stream track; viewers do not receive separate selectable tracks.
- Teammate voice is included only when the game routes it through Android playback usages allowed by AudioPlaybackCapture. Apps can opt out, and voice-communication usage is not generally capturable.
- Platform AEC/NS effectiveness depends on device, audio route and vendor implementation. The high-pass filter is not adaptive noise cancellation. AGC is not enabled by default because it can raise background noise between speech phrases.

### Verification boundary
- CI covers JVM DSP/mixer tests, Android lint and APK compilation.
- Actual BGMI teammate-voice routing, speaker echo reduction, headset/Bluetooth routing, microphone quality and long-session stability require Galaxy S25 Ultra testing.

## 0.5.17-dev — Phase 3 studio polish and Phase 4 release-readiness checks

### Phase 3 — Studio experience
- Animate broadcast status transitions and the broadcast workspace's content-size changes.
- Apply the selected Claymorphism or Classic theme to the floating control panel surface and state controls.
- Preserve the floating bubble, drag-to-dismiss, bitrate presets, local speaker mute, stream-audio mute, YouTube chat and explicit stop/cancel actions.

### Phase 4 — Release-readiness engineering
- Extract RTMP/RTMPS destination validation into a pure JVM helper and add positive/negative unit tests.
- Run JVM unit tests and Android lint in CI before packaging the debug APK.
- Add a CI source audit for manifest permissions/service declarations, privacy disclosures, and version/changelog consistency.
- Correct the privacy policy: opt-in stream-key persistence is AES-GCM encrypted with an Android Keystore key; no AccessibilityService is declared in this build.
- Add a practical pre-release/closed-beta checklist.

### Verification boundary
- CI can verify compilation, unit tests, lint and source-level declarations.
- Galaxy S25 Ultra tests are still required for Clay/Classic rendering, overlay touch/layout, RTMP delivery, microphone/game audio, echo/noise suppression, rotation, thermal behaviour and long-session stability.
- This is a development APK, not a Play Store release approval or signed production build.

## 0.5.16-dev — Phase 2 live stream health watchdog

### Added
- Monitor outgoing bitrate after the first successful live confirmation.
- Detect a live output stall lasting 20 seconds and stop the stalled session with a clear retry instruction.
- Require a fresh user-approved MediaProjection session for a retry; never silently reuse an Android projection token.
- Guard disconnect callbacks during intentional stop so a late callback cannot overwrite the user's final stop reason.

### Verified in code
- Ordered hardware H.264 preparation fallback across requested and lower supported profiles.
- Outgoing FPS and bitrate telemetry; FPS is not represented as a dropped-frame count.
- Explicit retry guidance for RTMP connection/authentication failures.

### Physical validation still required
- Rotation, selected-app resizing, sustained FPS, thermal behaviour, real network-loss recovery and long-session stability on Galaxy S25 Ultra.
- Android 14+ MediaProjection token restrictions prevent safe automatic recreation of the capture VirtualDisplay from a previously used token.

## 0.5.15-dev — Phase 3 secure RTMP destination and key handling

### Fixed
- Add optional encrypted stream-key persistence using an AES-256-GCM key held by Android Keystore.
- Keep only the encrypted payload in app-private preferences; plaintext is never written to preferences or logs.
- Add a visible opt-in control to remember the key securely on this device, with a clear opt-out that deletes the stored ciphertext.
- Restore a remembered key after app relaunch when enabled.

### Preserved
- RTMP/RTMPS URL and non-empty key validation before capture permission and service startup.
- Masked stream-key entry, YouTube RTMP destination default, H.264 profile fallback and connection/authentication status.
- Failed RTMP connections end the current capture session with a clear message; retry requires the user to start GO LIVE again and grant a fresh Android capture session.

### Security and validation
- Stream keys are sent only to the RTMP/RTMPS destination configured by the user.
- Prefer RTMPS where the provider supports it; plain RTMP does not encrypt transport traffic.
- CI build and encryption/decryption code-path tests required; device validation remains pending.

## 0.5.14-dev — Phase 2 encoder fallback and stream health

### Added
- Ordered hardware H.264 profile fallback when the requested resolution/FPS cannot be prepared.
- Fallback ladder preserves the requested profile first, then tries lower FPS and/or lower resolution.
- Live output FPS telemetry alongside the selected encoder profile and outgoing bitrate.
- Clear retry guidance after RTMP connection failure or disconnection.

### Important platform constraint
- Automatic reconnection is not attempted with a previously used MediaProjection token. Android 14+ limits a projection session to one VirtualDisplay creation; a fresh user-approved capture session is required for a safe new attempt.

### Still requires physical-device validation
- 720p/1080p/1440p at 30/60 FPS on the Galaxy S25 Ultra.
- Selected-app capture resizing, rotation, sustained FPS, thermal behaviour and actual network recovery.
- The FPS counter measures outgoing frames; it is not a dropped-frame counter.

## 0.5.13-dev — Phase 1 reliability and audio correctness

### Fixed
- Removed the mandatory Accessibility-service gate because the existing service did not perform microphone or compatibility work.
- GAME-only playback capture no longer starts the microphone foreground-service type; Android still requires RECORD_AUDIO permission for AudioPlaybackCapture.
- Stream-audio mute now covers InternalAudioSource as well as microphone and mixed audio sources.
- Restored broadcast state is validated against a live service heartbeat to avoid showing stale LIVE status after unexpected process termination.
- Floating controls use the same heartbeat validation when restoring broadcast state.

### Preserved
- MIC, GAME, NORMAL and BALANCED audio modes.
- Stream-key validation and per-session MediaProjection consent.
- Floating bubble, bitrate controls, local speaker control and explicit Stop Broadcast action.
- Existing Classic and Claymorphism themes.

### Verification
- CI debug build required before installation.
- Physical-device checks still required for microphone echo, AEC/NS effectiveness, game audio capture and long-session stability.

## 0.5.12-dev — Claymorphism studio redesign

### Added
- Reworked the Claymorphism palette into a warm lavender, cream, coral and mint visual system.
- Added a richer streaming-studio hero with clear on-air, connecting, capture and standby states.
- Added sculpted destination fields and segmented video/audio profile controls.
- Refined header hierarchy, spacing, card depth and tactile selection states.

### Preserved
- Classic theme remains available.
- Existing RTMP validation, stream-key prompt, screen-capture consent and audio-mode choices remain in place.
- Floating controls, notification controls and explicit End Broadcast behaviour are unchanged.

### Validation
- Android CI build is required before this development APK is considered installable.
- Clay rendering and touch interaction still require testing on the Galaxy S25 Ultra.
- Visual changes do not imply that audio echo cancellation or game-audio capture has been device-verified.

## 0.5.11-dev — Microphone input routing and stream audio controls

### Fixed
- Use Android's DEFAULT microphone source so the platform echo-cancellation and noise-suppression effects can attach where supported, instead of switching to VOICE_RECOGNITION when a headset is connected.
- Select a connected wired, USB or Bluetooth headset microphone as the preferred input device when Android exposes one.
- Keep microphone processing separate from input-device selection; headset detection no longer changes the Android audio source mode.

### Added
- Add a dedicated floating control to mute/unmute the stream's microphone-containing audio source.
- Keep the existing local speaker-volume control separate from the new stream-audio mute control.
- Preserve the floating bubble, stream lifecycle and explicit End Stream controls.

### Important behaviour
- The stream-audio mute control applies to microphone-only and mixed microphone/game audio sources. It is not a master mute for internal-game-audio-only mode.
- Echo cancellation and noise suppression are requests to Android's audio effects; actual effectiveness depends on the device, route and microphone/speaker acoustics.

### Validation
- CI compilation is required for this version.
- Galaxy S25 Ultra tests are still required for speaker echo, microphone quality, BGMI game audio, teammate voice chat and long-session stability.

## 0.5.10-dev — Required stream-key prompt and complete Claymorphism surface system

### Fixed
- GO LIVE validates the RTMP server URL and stream key before requesting microphone/screen-capture permissions or starting any foreground service.
- An empty stream key opens a blocking dialog with a masked key field. Saving a non-empty key continues the normal GO LIVE flow.
- Whitespace-only keys are rejected; the URL is trimmed and must contain a valid RTMP/RTMPS scheme and host.
- The stream key is not included in validation/status messages.

### UI
- Replaced flat Material cards across the main, settings and about screens with a shared raised-surface component.
- Clay mode uses opposing soft drop shadows, layered gradients, sculpted rims, recessed input fields and raised buttons with pressed-state elevation.
- Kept Classic dark mode styling separate from Clay mode.
- Centralised Clay surfaces and shadows in the shared theme instead of repeating unrelated gradients on individual screens.

### Validation
- CI compilation and Galaxy S25 Ultra device testing are required before treating the UI or validation flow as verified.

## 0.5.9-dev — Keep broadcast running when app task is dismissed

### Fixed
- Removed the RTMP service behaviour that stopped a live broadcast when the app Activity task was swiped from Recents.
- Removed the floating-controls service behaviour that sent a stop request when the app task was removed.
- Closing/minimizing the app or switching away from a selected app is no longer treated as an End Stream command. The foreground RTMP service remains responsible for the active broadcast.
- Explicit Stop actions in the app, floating panel and persistent broadcast notification continue to end the stream.

### Platform limits
- Android can still terminate MediaProjection if the user stops screen sharing from system controls, revokes capture permission, force-stops the package in Android Settings, or the OS kills the app process. No app can guarantee a projection survives an actual force-stop or system revocation.
- If only one app is being captured and it is temporarily not foregrounded, the broadcast service does not intentionally stop; Android may show a blank/paused capture surface depending on the OS and target app state.

### Device validation required
- Verify that swiping Mobile Gaming Streamer from Recents does not stop RTMP, reopening the app restores the current stream state, and only explicit Stop actions end the stream.
- Verify single-app capture behaviour on the Galaxy S25 Ultra.

## 0.5.8-dev — Floating controls restoration hotfix

### Fixed
- Restore the floating bubble immediately after the user approves screen/app capture and GO LIVE starts, rather than waiting for the first outgoing bitrate.
- Explicit GO LIVE and the manual SHOW FLOATING CONTROLS action clear the previous drag-to-dismiss preference, so a previously hidden bubble cannot silently prevent testing or monitoring a new stream.
- Preserve drag-to-close, panel minimize and the existing overlay service implementation.

### Device validation still required
- Verify the bubble appears immediately after screen-capture approval, remains available during Preparing/Connecting/Error, and can be dragged to the close target.
- Verify stream state, RTMP connection and all audio sources on the Galaxy S25 Ultra; CI compilation alone cannot validate device behaviour.

# MobileGamingStreamer — Changelog

Development prerelease builds for device testing.

## 0.5.7-dev — RTMP startup lifecycle and original claymorphism

### Fixed
- Split the RTMP broadcast engine into a dedicated foreground service and the separate user-enabled microphone compatibility AccessibilityService.
- Start the RTMP foreground service directly from the successful Android screen/app capture consent result instead of relying on a broadcast receiver hosted by an AccessibilityService.
- Removed the stop-time call that disabled the AccessibilityService, preventing the next stream start from targeting an unavailable receiver.
- Keep the accessibility service free of active event subscriptions and without window-content retrieval.

### Updated
- Restored a more pronounced claymorphism visual language: warm layered surface gradients, deeper soft shadows, larger sculpted corners and rounded control geometry.
- Updated in-app and HTML privacy wording to describe the no-event-subscription accessibility implementation.
- Bumped development build to 0.5.7 (versionCode 14).

### Device validation still required
- GitHub Actions compilation does not prove RTMP connection, capture of a selected app window, or BGMI microphone/game/teammate audio on the Galaxy S25 Ultra.
- The AccessibilityService declaration remains in the APK. Play Protect's sideload block cannot be bypassed by changing the install UI; Google review/appeal or compliant Play distribution is required.

## 0.5.6-dev — About, settings, Claymorphism theme and Play readiness

### Added
- Added About page crediting Juber Saleem as developer and BGMI / PUBG Mobile streamer.
- Added Settings navigation with persistent Classic and Claymorphism theme choices.
- Added a shared theme palette and original claymorphism surfaces with pronounced rounded forms, raised highlights and deeper 3D shadows and a warm light palette.
- Added in-app Privacy Policy and Terms & Conditions pages.
- Added standalone HTML legal pages under docs/ for future GitHub Pages hosting.
- Added explicit affirmative Accessibility disclosure before launching Android Accessibility settings.
- Added a Play Store readiness audit covering AccessibilityService, foreground-service declarations, privacy hosting, Data safety, store listing, signing and test requirements.
- Updated version to 0.5.6 (versionCode 13) and corrected APK artifact/release filename mismatches.

### Review notes
- targetSdk and compileSdk are API 36.
- The AccessibilityService is not declared as an accessibility tool. It has no active event subscriptions and has canRetrieveWindowContent=false; its Play Console declaration and review video are still required.
- The debug APK is for device testing only. A signed release Android App Bundle and protected upload key are still required for Google Play.
- The legal HTML files are not publicly hosted until GitHub Pages is enabled and verified.
- Google Play approval, BGMI audio capture, teammate voice capture, and long-session stability are not certified by this source update.

## 0.5.4-dev

- Replaced the microphone-only RtmpDisplay audio setup with RootEncoder GenericStream + ScreenSource.
- Added selectable microphone-only, internal game/device playback-only, and microphone + game audio modes.
- Default audio mode is BALANCED. Mixed mode uses MediaProjection AudioPlaybackCapture and separate microphone/internal volume levels.
- Enabled platform echo cancellation and noise suppression for microphone and mixed capture paths; game-only mode avoids applying voice processing to game playback.
- Fixed portrait output dimensions to standard 9:16 canvases at 720x1280, 1080x1920 and 1440x2560. Landscape output uses standard 16:9.
- Portrait mode now uses a centered 16:9 gameplay viewport, leaving black upper/lower bands reserved for custom graphics and templates.
- Added stream resource release on stop/disconnect to avoid stale projection/audio capture sessions.
- Android playback capture is subject to the target game's capture policy; some games may prohibit it. Device testing is required to confirm BGMI audio.

## 0.5.3-dev

- Unified the app and floating-control stop actions through the RTMP service stop entry point.
- Floating controls now listen for RTMP state changes and close when the broadcast stops or fails.
- Added resolution/frame-rate-aware starting bitrate profiles: 720p (4/6 Mbps), 1080p (8/12 Mbps), and 1440p (14/18 Mbps).
- Expanded live bitrate adjustment up to 18 Mbps.
- These changes require physical-device testing; they do not yet prove microphone or internal game-audio capture.

# MobileGamingStreamer — Changelog

Development prerelease builds for device testing.

## 0.5.1-dev — Stream startup and floating bubble fixes

### Fixed
- Initialize the microphone/AAC audio encoder before starting RTMP. RootEncoder has a documented screen-only capture issue where video frames can stall when no audio source is initialized.
- Request microphone permission before starting a live session and declare the microphone foreground-service type.
- Request Android Display over other apps permission before live capture so the recorder-style floating bubble can appear automatically after the user approves screen capture.
- Use a compatible AAC encoder selection rather than forcing the audio encoder to hardware-only.

### Added
- Compact draggable app-icon bubble appears after the user approves screen capture.
- Bubble dims after 3.5 seconds and expands to controls only when tapped.
- Floating overlay windows use Android FLAG_SECURE so their contents are excluded from normal screenshots and screen capture.
- Expanded controls retain stop-stream and live bitrate presets.
- Main status now identifies screen video plus microphone audio.

### Platform notes
- Android still requires explicit screen-capture consent for every new MediaProjection session. The app cannot silently start capturing Chrome or BGMI without the system confirmation.
- The YouTube video ID is not transmitted in RTMP server URLs or stream keys. Automatic chat discovery requires YouTube account OAuth and the YouTube Live Streaming API; a manual ID is retained until that integration is configured.
- Microphone capture is implemented. Internal game playback audio and mixing with microphone are still a separate milestone; Android may restrict capture for some apps.
- The overlay is marked secure to keep its UI out of captured video. Verify this on the target Samsung device, as OEM capture behaviour can vary.

## 0.5.2-dev — RTMP pipeline and GO LIVE flow corrections

### Fixed
- Correct the audio codec policy: keep hardware H.264 for screen video but select the first compatible AAC encoder instead of forcing hardware audio encoding. The earlier 0.5.1 changelog described this intended policy, but the service implementation had not actually applied it.
- Keep the session in a connecting state until RootEncoder reports a positive outgoing bitrate. Connecting or encoder-ready callbacks no longer mark the broadcast LIVE.
- Add a 25-second startup watchdog. If no outgoing bitrate is detected, stop the failed session and publish a visible failure reason instead of leaving a false live state.
- Use a steady 15 FPS force-render setting for MediaProjection so static screens continue producing video frames.
- Calculate the requested output from physical display metrics rather than the launcher activity's window bounds. This avoids choosing portrait dimensions merely because the user launched GO LIVE from the portrait dashboard before selecting a landscape game.

### Changed
- Make **GO LIVE • SELECT APP** the first screen and the single broadcast entry point. After the user taps it, the app requests Android screen-sharing consent; the user selects BGMI or another app in the system picker.
- Make overlay permission optional for streaming. The floating bubble is started only after outgoing video bitrate is confirmed, and only if overlay permission is granted.
- Fix the return-from-Settings flow for enabling floating controls so it no longer accidentally launches a new screen-capture session.
- Update README to describe implemented functionality and remaining device-validation work accurately.

### Validation status
- GitHub Actions compilation is required for this commit.
- Actual RTMP delivery, Samsung MediaProjection app-window capture, overlay exclusion, and microphone capture still require physical-device testing. A successful APK build is not a streaming certification.

Orientation UI correction: orientation lanes now derive solely from saved destination profiles. Removed the separate optimistic lane state, which could display a move even when persistence rejected it (for example an active stream or locked YouTube dual-feed geometry). Failed saves no longer leave a false orientation selection on screen.
