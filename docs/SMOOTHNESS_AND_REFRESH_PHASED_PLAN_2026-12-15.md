# Smoothness, visual-continuity and display-refresh ceiling — senior deep analysis & phased plan

Date: 2026-12-15 · Branch: `arena/5d8f3871-mobilegamingstreamer` · Base: `e12596f` (`v0.5.86`, `versionCode 97`)

Status: **Phases 0–5 implemented (source + static/wiring guards only); Phase 6 remains evidence-gated
and Phase 7 remains pending release/device verification.** Every finding below is a source-level
fact with a file anchor, separated from what still requires device evidence. No CI run, no release,
no blind profile/tuning changes.

Scope decision confirmed by the user: refresh ceiling applies to **the local preview / monitor
only**; encoded broadcast profiles stay on their qualified 30/60 FPS rungs.

---

## 0. Workspace state correction (important before any phase starts)

At the start of this pass the working tree is **clean at `e12596f`**. The uncommitted diagnostic
instrumentation prepared in the previous session (`audioDiagnostics=`/`thermalDiagnostics=` in
`RtmpBroadcastService.dump("pipeline-probe")`, `ProcessedMixAudioSource` playback state/PCM bytes,
`AsiCoordinator.sustainedMultiStreamHeat`, `ThermalAdaptivePolicy` sustained-heat advisory,
actionable game-audio refusal wording, wiring tests and the deep-debug doc) is **not present**.
The older suspected duplicate `val warningEvidence` in `ThermalAdaptivePolicy.kt` is **not present**
at `e12596f` (single declaration at line 81; lines 102–103 are redundant but legal).

Therefore **Phase 0 re-establishes the evidence collectors first**; no smoothness fix is tuned
before a device probe exists.

---

## 1. What "garbage pixels / pause then clear" can be in this architecture

The stream path is: `MediaProjection VirtualDisplay → SurfaceTexture (OES) → render owner
(DualOutputEngine / ReferenceSceneSource) → PixelClarity shader → IsolatedEncoderSurface FBO →
EGL fence → isolated consumer EGL worker → MediaCodec input surface → encoded NALUs →
VideoBacklogPolicy + RTMP sender queue → socket`. Each stage has an explicit admission gate;
a gate that withholds frames manifests on the receiver as **frozen picture while audio continues,
then a clear IDR pop**.

Confirmed source-level mechanisms that can produce exactly that symptom:

| # | Mechanism | Source anchor | Failure signature |
|---|---|---|---|
| A | **Single keyframe request, then unbounded withhold.** `VideoBacklogPolicy.DROP_AND_REQUEST_KEYFRAME` and every new transport generation set `awaitingKeyframe = true`; `requestKeyframe()` is called **once** and `setParameters(REQUEST_SYNC_FRAME)` exceptions are swallowed. If the codec ignores/delays the request, all delta frames are withheld until the next natural IDR (configured `KEY_I_FRAME_INTERVAL = 1 s`, but `KeyframeCadence` documents codecs treating it as a frame count → multi-second GOP at low FPS). | `OutputPipeline.kt:941-949`, `:1185-1201`, `:1254-1258`; `KeyframeCadence.kt`; `EncoderConfig.kt:24`; `VideoBacklogPolicy.kt:47-85` | Picture stops for 1–6+ s, then a clean IDR appears; audio stays continuous. |
| B | **ABR relief is slower than backlog buildup.** `StreamHealthMonitor.queuePressure` fires on congestion/drops/queue >= pressure threshold; `SustainableAbrPolicy` needs `downTicks = 3` samples at the 5 s watchdog (~15 s) plus `downCooldownMs = 20 s` before the first down-step. `VideoBacklogPolicy.highWater = fps + 47` (~1 s of media) sheds 1 in 4 above `softWater = 3/4 highWater`, then hard-withholds. | `StreamHealthMonitor.kt:238-244`; `SustainableAbrPolicy.kt`; `VideoBacklogPolicy.kt:47-85`; `DualOutputEngine.kt:2287-2315` | Repeated congestion → drop → freeze → clear cycles under sustained multi-stream uplink pressure. |
| C | **Presentation submitted with wake-time PTS jitter.** `SessionMediaClock.videoPresentationNs(nowNs, ...)` feeds actual `System.nanoTime` wake time (with `Object.wait` 1 ms quantization and scheduler jitter) into `FramePacing.nextPresentationNs`, rather than the ideal output-clock deadline. | `DualOutputEngine.kt:2781`; `SessionMediaClock.kt:6`; `OutputFrameClock.kt:38-55` | Uneven inter-frame intervals / receiver judder even at nominal 30/60 FPS; no frame loss required. |
| D | **Failed handoff loses the pending frame.** `outputClocks[id].take(nowNs, ...)` clears `pendingFrame` *before* `pipeline.presentation.submit(ptsNs)` can refuse a lease (`OutputFrameMailbox` capacity 2, `ENCODER_BACKPRESSURED`, stale PTS, GPU wait timeout). With no new capture notification the next presentation waits up to the 100 ms static repeat floor (`FramePacing.REPEAT_INTERVAL_NS`). | `DualOutputEngine.kt:2776-2807`; `OutputFrameMailbox.kt:33-99`; `IsolatedEncoderSurface.kt:59-105` | Short stalls / frame skips correlated with `ENCODER_BACKPRESSURED` or `ENCODER_STALE`. |
| E | **Capture age is not passed to the mailbox.** `IsolatedEncoderSurface.submit(ptsNs, capturedAtNs = null, draw)` defaults `capturedAtNs = submittedNs`, so `OutputFrameMailbox.presentable()` measures time since *submission*, not since actual capture acquisition (`MAX_AGE_NS = 250 ms`). | `IsolatedEncoderSurface.kt:59-75`; `OutputFrameMailbox.kt:69-99`; `DualOutputEngine.kt:2800` | A capture frame already old at submission can still be presented; stale visuals during load. |
| F | **Preview is coupled to outbound submission.** `nativePreview.draw(...)` runs only `if (drewAny)` — i.e. only when at least one broadcast output submitted. With a 30 FPS destination, the on-screen monitor cannot advance faster than 30 FPS even on a 90/120/144 Hz panel. | `DualOutputEngine.kt:2817-2821`; `NativeScenePreview.kt:140` | Local monitor looks choppy regardless of display refresh. |
| G | **Hardcoded 60 FPS preview ceiling at five layers.** `ThermalWorkloadPolicy.Budget.previewFps = 60`, `PreviewFrameClock.take` `coerceIn(1, 60)`, `AsiCoordinator.updateThermal` `coerceIn(1, 60)` and `else 60`, `ThermalWorkloadMonitor.previewFps = 60`, `ThermalAdaptivePolicy.defaultPreviewCap = 60`. `SmartAutoAdvisory` already permits up to 120, so it is not the binding limit. | `ThermalWorkloadPolicy.kt:6,88`; `AsiCoordinator.kt:1272-1273`; `ThermalWorkloadMonitor.kt:16`; `ThermalAdaptivePolicy.kt:27`; `SmartAutoAdvisory.kt:16` | App never uses a 90/120/144 Hz display's full refresh for its own monitor. |
| H | **Unverified "garbage pixel" cause: GL/fence handoff.** `IsolatedEncoderSurface` uses EGL fences + a 1–2 slot mailbox and quarantines unproven completion; `GpuCompletionWait` has a 2 s budget; resize invalidates epochs. Correctness is source-fenced, but actual pixel corruption on a specific GPU can only be established with a correlated `Probe` trace (CAPTURE_ACQUIRE, SCENE_DRAW, EGL_PRESENT, GPU_PRODUCER_WAIT, ENCODER_INPUT, ENCODED_VIDEO, TRANSPORT_ENQUEUE) plus a receiver capture. | `IsolatedEncoderSurface.kt:165-225`; `OutputFrameMailbox.kt`; `Probe` | Blocky/partial frames only on one device or during resize/reconnect; **unproven, do not fix blindly**. |

Verified **not** a current defect (do not "fix" speculatively): codec SPS/PPS generation fencing
on encoder replacement (`OutputPipeline.kt:1107-1125`), audio never dropped by
`VideoBacklogPolicy`, monotonic PTS enforcement (`FramePacing.MIN_STEP_NS`), phase-preserving
`OutputFrameClock` / `PreviewFrameClock` (already fixed the 60→45 FPS quantization on 90 Hz),
no catch-up burst after missed deadlines.

---

## 2. Interpretation of "cap the app to max available FPS refresh rate"

Two different clocks exist; they are intentionally decoupled:

1. **Local monitor / preview** — belongs to the phone's display. Today it is capped at a hardcoded
   **60 FPS** (finding G). Proposed cap: **`min(maxDisplayRefreshHz, thermal/CPU/audio/session cap)`**,
   so it uses the display's maximum available refresh rate (e.g. 90/120/144) when cool, never
   renders faster than the panel, and steps down safely under heat or CPU pressure. This is what
   the phrase is applied to.
2. **Encoded broadcast outputs** — 30/60 FPS profiles constrained by MediaCodec capability,
   platform ingestion (YouTube/RTMP), uplink and thermal budget. **Not raised to 120/144 FPS**:
   doing so would multiply GPU/codec heat, directly contradicting the multi-stream heating
   requirement, and exceed declared CDN profiles. If you actually want an encoded >60 FPS
   profile, that is a separate capability/qualification phase, not part of this one.

Scope decision to confirm: apply the refresh ceiling to **preview only** (recommended), or also
qualify a high-FPS encoded profile on capable devices?

---

## 3. Phased plan

Each phase has an explicit gate. Do not merge a later phase before the earlier gate passes on
source/JVM tests and, where marked, on-device evidence.

### Phase 0 — Restore evidence baseline (no behavior change)
**Goal:** make "no game sound", "heating" and "garbage pixels / pause" measurable instead of guessed.
- Re-apply the lost `dump("pipeline-probe")` instrumentation: `audioDiagnostics=` (game capture
  state, real game PCM bytes, playback state `NOT_PREPARED/PREPARED/RUNNING/CREATE_FAILED/
  START_FAILED/STOPPED`, create exception class, audio mode), `thermalDiagnostics=` (freshness-
  stamped OS thermal status/headroom, battery temp, CPU, sustained aggregate multi-stream heat,
  advisory, encoded caps, applied preview cap), and actionable game-audio refusal text.
- Add **continuity counters** to `pipeline-probe`: active/max display refresh + supported modes,
  configured/effective `previewFps`, per-output `OutputFrameClock` snapshot, `onRenderFps`,
  `ENCODER_BACKPRESSURED`, `ENCODER_STALE`, `TRANSPORT_WITHHELD`, `TRANSPORT_DROP`,
  `KeyframeCadence.lastGapUs`, `VideoBacklogPolicy.droppedFrames`, `awaitingKeyframe` duration,
  `VideoStallDetector` verdict. Keep it explicit ADB-dumps-only; no remote command, no per-frame log.
- Device collection protocol: `adb shell dumpsys activity service
  com.jubersaleem.mobilegamingstreamer/.capture.RtmpBroadcastService pipeline-probe` during a
  failing stream with moving gameplay and two outputs, plus bounded phone-only diagnostic report.
- **Gate:** probe prints real values on device; audio bytes and thermal freshness are proven before
  any tuning. No CI, no release.
- **Implemented (source only):** `ProcessedMixAudioSource` / `ObservedGameAudioSource` expose
  `PlaybackCaptureState`, real `gamePcmBytes`, `createErrorClass`, `startErrorClass`, and audio mode;
  `RtmpBroadcastService.dump("pipeline-probe")` prints `audioDiagnostics=`, `thermalDiagnostics=`
  and `continuityDiagnostics=`; `DualOutputEngine.continuityDiagnostics()` reports per-output clock,
  mailbox, backlog, keyframe gap and withheld-keyframe state; `AsiCoordinator.sustainedMultiStreamHeat`
  → `RuntimePerformanceEvidence`/`RuntimeAdaptationBridge` → `ThermalAdaptivePolicy`
  (`sustainedHeatEncodedCap=24`); actionable `AudioStartFailure` wording and API37 audio-consent doc.

### Phase 1 — Display-refresh-aware ceiling (explicit user ask)
**Goal:** replace the hardcoded 60 FPS preview ceiling with the display's max available refresh,
bounded by all existing safety caps.
- New pure `RefreshRatePolicy` (JVM-testable): `displayMaxFps` (from `Display.getRefreshRate()` and
  `DisplayManager.getDisplayModes()`, clamped to a sane 30..144 window, active vs supported modes
  distinguished honestly), `effectivePreviewCap(displayMax, thermalCap, cpuCap, audioCap,
  memoryCap)` = `min(...)`. Never raises a safety cap, never changes encoded output FPS.
- Thread one `maxPreviewFps` value through the five hardcoded sites listed in finding G, plus
  `ThermalWorkloadMonitor.previewFps` and `SmartAutoAdvisory`, without duplicating policy logic.
- Optional, evidence-gated: `Surface.setFrameRate` (API 30+) on the preview surface to match the
  chosen cap so the compositor cadence matches the presentation cadence.
- **Gate:** pure JVM tests for 60/90/120/144 Hz panels, non-divisible refresh, thermal/CPU/audio
  override, recovery cooldown preserved; wiring guards for all five call sites; device probe shows
  `previewFps` tracking display max when cool and stepping down under heat.
- **Implemented (source only):** `RefreshRatePolicy.kt` (pure) + `DisplayRefreshProvider.kt`
  (`DisplayManager` max supported / active mode read once at service start), threaded through
  `ThermalWorkloadMonitor`, `ThermalWorkloadPolicy`, `PreviewFrameClock`, `PreviewCpuPressure`,
  `AsiCoordinator`, `ThermalAdaptivePolicy` and `SmartAutoAdvisory`. Thermal/CPU/memory/audio caps
  and the 120 s cool-recovery hysteresis still win: on a 120 Hz panel a thermal 30/15 cap remains
  30/15 and recovery steps up conservatively; encoded profiles are untouched.
- **Local verification (no JVM compiler/device here):** `python3 -m unittest
  scripts.test_refresh_and_continuity_wiring -q` → 8 tests OK; `python3 scripts/check_duplicate_imports.py`
  → 1012 Kotlin files, 0 duplicate imports; `discover -s scripts -p 'test_*.py'` → 488 tests,
  0 assertion failures, 9 pre-existing JVM-wrapper import errors; delimiter balance on all changed
  Kotlin files OK. New JVM tests (`RefreshRatePolicyTest`, `MultiStreamHeatAdvisoryTest`,
  `OutputFrameClockAndKeyframeRetryTest`) are written but **not executed locally**. Android build,
  device probe, display-refresh behaviour, frame-interval histogram and receiver artifact checks
  remain **DEVICE PENDING**.

### Phase 2 — Decouple preview cadence from broadcast cadence
**Goal:** eliminate finding F (monitor stuck at slowest destination FPS).
- Call `nativePreview.draw(...)` on every latched capture frame (or its own due tick), gated by
  `NativeScenePreview.frameClock.take(..., ThermalWorkloadMonitor.previewFps)`, instead of only
  when `drewAny` is true. Preserve hidden-preview fast path and `retireDetached()` cleanup.
- **Gate:** wiring test; device compares preview presented FPS against output FPS on a 120 Hz
  phone with a 30 FPS destination, and confirms no extra GPU work when monitor is detached.
- **Implemented (source only):** `DualOutputEngine.renderLoop` calls `nativePreview.draw` on every
  latched frame instead of only `if (drewAny)`; `NativeScenePreview.draw` now gates on
  `PreviewFrameClock(ThermalWorkloadMonitor.previewFps)` **before** registry/GL work, so declined
  ticks stay cheap and detached cleanup still runs at loop top.

### Phase 3 — Constant-rate presentation clock & handoff freshness
**Goal:** eliminate findings C, D, E (PTS jitter, lost pending frames, stale capture age).
- Expose the ideal presentation deadline from `OutputFrameClock` and derive `SessionMediaClock`
  PTS from that deadline (strictly monotonic via `FramePacing.nextPresentationNs`), not from wake
  `nowNs`. Keep `pendingFrame` on a refused/aborted submission so the next tick retries promptly
  instead of falling to the 100 ms repeat floor.
- Pass the real capture acquisition timestamp into `IsolatedEncoderSurface.submit(..., capturedAtNs, ...)`.
- **Gate:** JVM tests for 60/90/120/144 Hz producer rates with injected wake jitter and backpressure;
  device frame-interval histogram (p50/p95/p99) before/after, no increase in `ENCODER_STALE` or
  quarantine events.
- **Implemented (source only):** `OutputFrameClock` exposes the ideal `lastPresentedDueNs()` and
  `restorePending()`; `DualOutputEngine` and `ReferenceSceneSource` derive `SessionMediaClock` PTS
  from the ideal deadline (strictly monotonic, no wake jitter), pass real
  `acceptedCaptureAtSocketNs` to `IsolatedEncoderSurface.submit`, and restore `pendingFrame` on a
  refused handoff so the next due tick retries instead of waiting for the 100 ms repeat floor.

### Phase 4 — Keyframe recovery and backlog/ABR responsiveness
**Goal:** eliminate finding A/B ("stop play a little time between clear visible quality") **only if
Phase 0 confirms withheld-video gaps**.
- Bounded, media-time retry of `requestKeyframe()` while `awaitingKeyframe` is true; log sync-frame
  request failures (currently swallowed); bounded deadline after which the codec is regenerated or
  an explicit recovery action is taken — never emit delta frames into a fresh transport, never
  flush a stale backlog burst.
- Re-evaluate `SustainableAbrPolicy` down-step latency and `VideoBacklogPolicy` soft/hard water
  **from measured queue/drop traces**, preserving hysteresis and no blind quality cuts.
- **Gate:** pure `KeyframeCadence` / `VideoBacklogPolicy` / `SustainableAbrPolicy` tests bounding
  maximum withheld duration and preventing bursts; device receiver shows no multi-second freeze
  followed by a pop under two-output congestion.
- **Implemented (balanced, source only):** pure `KeyframeRetryPolicy` added to `OutputPipeline`
  (500 ms initial / 1 s escalated sync-frame requests after 2 s of withholding; resets on IDR or
  resume), every `awaitingKeyframe` entry point uses `beginKeyframeWait`, and `requestKeyframe()`
  failures are logged (bounded to 1/s) and exposed as `keyframeRequestError` +
  `keyframeWithheldMs` in `continuityDiagnostics`. **No backlog/ABR threshold changes** — the
  20 s socket watchdog remains the terminal recovery, and congestion tuning stays evidence-gated.

### Phase 5 — Multi-stream heat governance & game audio stability
**Goal:** restore game audio and reduce sustained multi-stream heat without blind profile lowering.
- Wire sustained aggregate heat into Smart Auto advisory consistently across dual-output
  (`DualOutputEngine` budgets) and classic (`ThermalWorkloadMonitor.effectiveEncodedCap` +
  `ReferenceSceneSource`) paths, with freshness/session fencing and cool-recovery hysteresis.
- Ensure Phase 1/2 refresh gains are thermally capped and reversed under constrained/critical heat
  (never increase preview work while hot).
- Use `audioDiagnostics` to verify game PCM bytes across `GAME` / `BALANCED` / `MIC` modes and
  destinations before any audio routing change.
- **Gate:** 30 min / 1 h / 2 h two-output soak with `pipeline-probe` snapshots: sustained heat
  trend down, audio bytes non-zero, no new `CaptureFrameHealth.STALLED` or transport-loss events.
- **Implemented (source only, from Phase 0):** sustained aggregate heat advisory is wired into
  both dual (`effectiveEncodedCap` → `24` on sustained heat) and classic
  (`ThermalWorkloadMonitor.effectiveEncodedCap`) paths; Phase 1/2 preview gains are thermally
  bounded and step down under constrained/critical heat.

### Phase 6 — Evidence-gated per-frame budget cleanup
**Goal:** only if Phases 0–3 still show p95 frame interval > display period.
- Targeted audit of `glFinish`/`eglWaitSync` waits, `GpuCompletionWait` timeouts,
  `OutputFrameMailbox` backpressure, allocator churn and scene-layer draw counts on the render
  owner. No blanket disabling of effects/overlays or resolution/bitrate cuts.
- **Gate:** measured p95/p99 frame-interval reduction and stable `BACKPRESSURED`/`STALE` counters.

### Phase 7 — Verification & release hygiene
- Local static/wiring checks and JVM unit tests; CI **only on explicit request**; version lockstep
  (`app/build.gradle.kts`, `StudioStatus.kt`, `verify_play_signing.py`, `test_ci_toolchain_consistency.py`,
  `README.md`, `CHANGELOG.md`); no release until the on-device gates above are satisfied.

---

## 4. Honest boundaries

- Source analysis proves the mechanisms above *exist*; it does **not** prove which one caused a
  particular user-observed artifact on a particular phone. Phase 0 exists to close that gap.
- No physical CPU/GPU/temperature, receiver decoded FPS, or audio-capture measurement has been
  taken in this environment (no JDK/Gradle/Android SDK/device/log). All device gates are **PENDING**.
- Raising preview to the panel's max refresh can increase GPU work when cool; thermal caps in
  Phase 1/5 are what keep that safe under multi-stream load.
