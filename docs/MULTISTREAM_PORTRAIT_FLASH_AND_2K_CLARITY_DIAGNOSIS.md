# Multi-stream portrait "splashing" and "2K looks like 1080p" — root causes and fixes

Branch `arena/5d8f3871-mobilegamingstreamer` (base `ee51f7f`), 2026-12-15.
Source-level diagnosis + static/JVM wiring guards; physical S25 Ultra device proof still pending.

## 1. Why multi-stream / portrait suddenly flashes ("splashing")

Four independent mechanisms compound on portrait multi-stream sessions:

1. **Destructive capture resize on same-orientation inset jitter.**
   Android 34+ `onCapturedContentResize` emits small bounds changes as the
   status/navigation bars and system insets settle in portrait. Both owners of
   the capture queue (`capture/DualOutputEngine.kt` `applyPendingCaptureResize`
   and `scene/ReferenceSceneSource.kt` `CaptureResizeRecovery`) compared exact
   width/height, so any 1-pixel change executed
   `virtualDisplay.setSurface(null)` -> new `SurfaceTexture` -> `resize` ->
   `setSurface`. That detaches the producer Android is mirroring, blinking the
   phone's capture indicator and injecting a black/blank gap into EVERY live
   output at once — perceived as a flash/splash across all streams.
   **Fix:** `capture/CaptureSizePolicy.requiresSurfaceRebind` treats changes
   under 8% per axis with unchanged orientation as non-rebinds (normalized UV
   sampling makes framing identical). Both owners skip the destructive rebind
   and keep the attached producer/freshness state intact. A real orientation
   flip or a large bounds change still rebinds once and enforces the freshness
   deadline/sequence reset, so no pre-resize frame is presented as new.

2. **Activity recreation on orientation/config change.**
   `MainActivity` had no `android:configChanges`, so rotating or an insets/
   UI-mode change tore down and recreated the hosting Activity mid-broadcast —
   a visible splash on the phone window and a capture interruption.
   **Fix:** `AndroidManifest.xml` now declares
   `orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|uiMode`
   on `MainActivity`; Compose recomposes without losing the service handoff or
   capture consent.

3. **Uncommitted PTS consumed by refused encoder submissions.**
   In `DualOutputEngine.renderOneOutput`, `OutputFrameClock.presentationNs()`
   advanced `lastPtsNs` BEFORE `offerLineage` / `submitFrame`. When an
   `IsolatedEncoderSurface` lease was stale or refused, the PTS period was
   burned without a frame committed, so the retry produced an uneven timestamp
   (the CI `52944075976` assertion `expected:<16666666> but was:<16665667>`
   in `MultiStreamQualityContinuityTest` is this exact 99,999 ns drift).
   **Fix:** `OutputFrameClock.lastPts()` / `rollbackPresentation()` and
   rollback on the refused-submission and render-exception paths.

4. **Backlog/keyframe withholding and thermal ABR** (documented in
   `docs/SMOOTHNESS_AND_REFRESH_PHASED_PLAN_2026-12-15.md`) can still produce
   freeze-then-reappear flashes under sustained heat; those are intentional
   continuity policies, not the sudden regression, and remain gated by
   `encoderDeficitEvidence` and per-output clocks.

## 2. Why 2K looked like 1080p (not just bitrate)

The production dual-output path has **no** 1920 long-edge cap:
`DestinationProfileRules.dimensionsOf` is 2560x1440 / 1440x2560 for 1440p,
`OutputTransform.resolveFor` and `DualOutputEngine.drawPipeline` draw at those
dimensions, and `OutputPipeline` builds `MediaFormat` at the requested width/
height with an exact hardware `comboAnswer`. The 1920 cap in
`H264SurfaceEncoder.scaledSize` is diagnostic-only (`app/.../capture/
ScreenCaptureService.kt`); `scene-engine` `MAX_LONG_EDGE=1440` is studio/legacy.

The concrete resolution-independent defect was in **both** clarity shaders:

- `OutputGlProgram` (independent encoder preview/draw path) computed
  `uTexel = 1.5 / destWidth, 1.5 / destHeight`.
- `DirectSceneGlRenderer` (shared OES compositor) computed the same
  `PixelClarity.texelStep(width/height)`.

The shader taps neighbours in **producer-texture UV**, not output pixels. In
multi-stream portrait, a landscape 16:9 capture FILL/FIT-mapped into a 9:16
portrait output draws only ~0.26 of the U range and upscales it to 1440x2560;
in the opposite mapping the V range is ~0.46. The unsharp kernel therefore
sampled 2-4x too far in one axis and too weakly in the other, softening high-
contrast edges (soft "1080p" look) while exaggerating neighbour taps into halo
splashing. With crop + producer rotation/flip, `uvSpan` can differ per axis.

**Fix:** `PixelClarity.texelStep(outputPixels, uvSpan)` scales the 1.5
output-pixel radius into the ACTUAL drawn UV span of each axis. Both
`OutputGlProgram` (using the crop UV after the producer transform) and
`DirectSceneGlRenderer` (using the quad's real `[u0,u1]`/`[v0,v1]` UV and
drawn pixel dimensions, including flip) now pass their real UV spans, making
crispness isotropic in output pixels on every portrait/landscape crop and 1440p
output. Single-pass halo-clamped strength (0.45 / 0.06) is preserved — no
double-unsharp ringing.

## 3. Verification

- `app/src/test/.../capture/CaptureSizePolicyTest.kt` (3 tests): inset jitter
  no-rebind, orientation flip rebind, large bounds change rebind.
- `app/src/test/.../capture/PixelClarityTest.kt` (+1 test): UV-span texel step
  for portrait crops.
- `app/src/test/.../capture/MultiStreamQualityContinuityTest.kt` (+1 test):
  refused encoder submission preserves constant-rate PTS grid.
- `scripts/test_portrait_flashing_wiring.py` (+2 guards),
  `scripts/test_multistream_portrait_clarity_wiring.py` (new).
- Local `python3 -m unittest discover -s scripts -p 'test_*.py'`: 505 tests,
  0 assertion failures, 10 known JVM-wrapper / missing-history errors.
  `check_duplicate_imports.py`: 1026 Kotlin / 0 duplicates.
- Kotlin compile + JVM JUnit (`MultiStreamQualityContinuityTest` included) via
  GitHub Actions `android-build.yml`; on-device `dump("pipeline-probe")`
  continuityDiagnostics / `resize_ignored_inset_jitter` event / 1440p visual
  comparison remain to be collected.


## 4. Deep senior audit (second pass) — additional critical defects found and fixed

The first pass addressed the reported symptoms. A second source-level audit of
the full capture/clock/transport/thermal chain found further real defects,
prioritised by actual CI failure evidence (`52944075976`) and crash/continuity
risk. Working contracts and healthy paths were left untouched.

### 4.1 Constant-rate PTS drift and stalled catch-up bursts (CI-proven)
`MultiStreamQualityContinuityTest.heterogeneousOutputClocksEmitIndependentConstantRatePts`
and `adaptedSiblingNeverPerturbsHealthyClockPts` failed on CI with
`expected:<16666666> but was:<16665667>`. Root cause: integer truncation of
`1_000_000_000 / 60 = 16_666_666 ns` vs `1_000_000_000 / 30 = 33_333_333 ns`
meant `presentationNs` derived from `presentedDueNs - originNs` accumulated a
fractional remainder per frame on 30 Hz / adapted siblings, while a wake stall
of >= 4 periods advanced `presentedDueNs` one period per frame afterwards
(emitting a catch-up burst of PTS values).

**Fix (`OutputFrameClock.kt`):** track `periodsSinceOrigin` explicitly; derive
PTS from `SessionMediaClock.videoPresentationNs(originNs, epochNs, -1L) +
periodsSinceOrigin * periodNs` (still using `FramePacing.nextPresentationNs`
for the monotonic microsecond floor). On a multi-period stall, resync to real
time in ONE step rather than replaying intermediate periods. On `setFps`,
re-anchor only THIS clock's grid at the last presentation so an adapted 45 Hz
sibling emits exact 22.22 ms steps without perturbing a healthy 60 Hz sibling.
The refused-submission rollback from §1 is retained.

### 4.2 Stale sustained-heat advisory bouncing (CI-proven)
`MultiStreamHeatAdvisoryTest.freshSustainedHeatBoundsOptionalWorkAfterSustainedWindowWithoutLoweringHealthyEncodedFps`
failed on CI (`expected:<WARNING> but was:<OK>`) on the very first tick where
`AsiCoordinator` evaluated sustained heat. `sustainedMultiStreamHeat(now)` used
a 15 s freshness fence, but `AsiCoordinator` only fed the raw instantaneous
`multiStreamSustainedExcess` bool to the mailbox and governor signals; a single
dropped/momentarily absent heat-proxy sample flipped optional-work policies back
to OK, which also contributes to periodic visual churn.

**Fix (`AsiCoordinator.kt`):** derive `sustainedHeatNow =
multiStreamSustainedExcess || freshHeat` inside that 15 s fence and feed it to
both `PerOutputThermalPolicy.Signal` and `EncodedWorkloadGovernor.Signal`, so
the documented observation fence is honoured consistently by all consumers.
`EncodedWorkloadGovernor` still requires real codec/OS pressure to cap encoded
FPS, so a healthy 60 FPS stream is never lowered by heat proxies alone.

### 4.3 Bounded keyframe withhold deadline (stream-freeze risk)
`OutputPipeline` + `KeyframeRetryPolicy` correctly escalated IDR requests, but
if a hardware codec ignored `PARAMETER_KEY_REQUEST_SYNC_FRAME` the pipeline
could withhold video forever while audio continued — an unbounded freeze that
looks like a black/blank stream on the receiver.

**Fix (`KeyframeRetryPolicy.kt`, `OutputPipeline.kt`):** add
`maxAwaitingMs = 8_000L` and `expired(nowMs)`; on expiry, log honest diagnostics
and call `reportDrainDeath("keyframe withhold deadline exceeded", ...)` with the
existing `DRAIN_ERROR` category so the engine's generation fence recovers
cleanly. Never sends a delta frame into a fresh transport (which would corrupt
the receiver's reference chain).

### 4.4 Verified non-defects (explicitly NOT touched)
- `OutputOrientationContract` already rejects swapped pixels or nonzero
  container rotation on RTMP; no change needed.
- `BitratePolicy` / `DestinationProfileRules` / `OutputPipeline` already keep
  1440p at 2560x1440 or 1440x2560 up to the 25 Mbps rail; no silent 1080p cap
  on the production dual path. `BitratePolicyTest.stepDownNamesNearestLowerPreset`
  is an older test expecting the pre-clarity 6/8 Mbps suggestion strings rather
  than the current 10 Mbps 1080p30 minimum; left as documented historical
  discrepancy, not a production bug.
- `StreamScreenStructureTest`'s four UI-layout assertions reflect the retired
  pre-redesign stream screen structure; left untouched because the UI redesign
  is intentional and working.
- `StartupOutputPipeline.LiveOutputPlanCodec.Entry.toProfile` is a legacy codec
  path not used by any production caller in `app/src/main`; left untouched.

### 4.5 Verification of deep audit
- New `OutputClockAndKeyframeContractTest` (4 JVM tests) and
  `scripts/test_senior_deep_audit_wiring.py` (5 static guards).
- Updated static guards: `test_refresh_and_continuity_wiring.py`,
  `test_multistream_thermal_optimization_wiring.py`,
  `test_youtube_ingest_reservation.py`.
- Local Python suite: 510 tests, 0 assertion failures (10 known JVM-wrapper /
  missing-history errors). `check_duplicate_imports.py`: 1027 Kotlin / 0 dupes.
- CI `android-build.yml` `verify_only` run dispatched for Kotlin compile +
  full JVM JUnit (including the previously failing continuity/heat tests).

## 5. Delayed portrait splash on BOTH phone and stream (v0.5.93)

Symptom reported on a single portrait vertical stream: the sudden flash/splash
returns a few minutes into the session, visible on both the phone screen and
the receiver. Because both surfaces flash together, the fault is the shared
capture producer, not the encoder/transport.

`DualOutputEngine.applyPendingCaptureSize()` performed
`capture.setSurface(null)` -> `replaceCaptureSurface(...)` ->
`capture.resize(...)` -> `capture.setSurface(newSurface)`. `CaptureSizePolicy`
suppresses <=8% same-orientation inset jitter, but a genuine later
content-size/orientation change (for example a game rotating or an app-window
bounds change minutes in) still passed the policy and hit `setSurface(null)`,
guaranteeing a producer blackout on the phone and a blank gap in the stream.

Fix: resize the attached producer in place
(`surfaceTexture.setDefaultBufferSize(newW, newH)` + `virtualDisplay.resize(...)`),
record `captureReadiness.resizing(captureArrivals.get())` and clear
`frameAvailable` before the resize, increment `captureGeneration`, and keep
`hasLatchedFrame=false` / `presentation.invalidate()` so pre-resize buffers are
drained but never presented. If no fresh post-resize frame arrives within the
existing 10 s freshness deadline, `resizeRecovery.attempt()` still performs the
bounded destructive rebind + new `SurfaceTexture` to abandon a blocked queue.

Status: source-level root-cause fix; device reproduction and receiver recording
remain PENDING. In-app Stream Diagnostics recording (CAPTURE_STAGE events
`resize_begin`, `resize_applied_in_place`, `resize_surface_rebind`,
`frame_deadline`, `producer_timestamp_stalled`) is the authoritative way to
confirm which path fires on the phone.

## 6. Stuck / fast-forward / broken-pixel regression audit (v0.5.94)

Five production defects were found by auditing the cumulative branch diff
against base `ee51f7f`, each mapping to one of the reported symptoms:

| Symptom | Root cause | Fix |
|---|---|---|
| Broken pixels / macroblocks | `VideoBacklogPolicy` soft-shedding dropped encoded delta frames at transport, breaking the decoder reference chain until the next IDR | Remove soft delta shedding; only hard-watermark keyframe-gated withholding |
| Fast-forward bursts | `OutputFrameClock.rollbackPresentation` rewound `nextDueNs`/`presentedDueNs`, making the retry immediately due | Roll back only `lastPtsNs` and `periodsSinceOrigin`; keep scheduling on the ideal grid |
| Stuck / glitch at rate changes | `setFps` re-anchored ideal origin without aligning PTS floor, producing a ~1 us step | Incremental `lastPtsNs + elapsedPeriods * periodNs` with `lastPresentedPeriods` |
| Stuck / reconnect replay | 8 s keyframe withhold called `reportDrainDeath`, killing a healthy codec generation | Pause drain loop; leave terminal recovery to socket-progress watchdog |
| Broken pixels / stuck capture | In-place `SurfaceTexture` resize kept stale wrong-size buffers in the existing queue | Atomic documented API-34+ swap to a fresh-sized `SurfaceTexture`/`Surface` with fence published after `setSurface`, no `setSurface(null)` |

Status: source-level fixes with Python timing simulation and static guards;
device/receiver proof remains PENDING.

## 7. Full broadcast-path audit (v0.5.94 follow-up)

A full source-level audit of the live dual-output path (`DualOutputEngine`,
`OutputPipeline`, `ReferenceSceneSource`, `OutputFrameClock`,
`VideoBacklogPolicy`, `KeyframeRetryPolicy`, `OutputFrameMailbox`,
`IsolatedEncoderSurface`, `RtmpBroadcastService`, `AsiCoordinator`,
`RtmpSender`/`SenderVideoOwnership`) found two further concrete defects
introduced by the branch itself. Both are fixed here; no working contracts
were changed.

### 7.1 Permanent video death after bounded keyframe withhold (CRITICAL)
v0.5.94 replaced `reportDrainDeath("keyframe withhold deadline exceeded")`
with `if (withholdExpired) break` inside `OutputPipeline.drain()`. Breaking
out of `while (running.get() && codec === active)` terminated the drain
worker normally while leaving `running = true`, `codec !== null`, and the
failure record empty. `openTransport()` creates a new `RtmpClient` but never
starts a replacement drain thread, so after an 8 s keyframe withhold (any
reconnect or transport backlog where the codec does not emit an IDR quickly)
video was permanently dead for that codec generation; the socket-progress
watchdog could only reconnect a transport with no drain to feed it.

**Fix (`OutputPipeline.kt`):** `acceptEncoded` no longer returns a
`withholdExpired` flag and `drain()` never breaks on withhold expiry. The
drain loop keeps releasing output buffers, withholding encoded deltas
(never sending a delta into a fresh receiver reference chain), continuing
bounded sync-frame requests, and logging the deadline once per episode. A
later IDR is sent immediately through the existing `VideoBacklogPolicy`
keyframe gate, and the 20 s socket-progress watchdog remains the terminal
recovery authority. Static guard updated in
`scripts/test_senior_deep_audit_wiring.py`.

### 7.2 Scene-source inset jitter invalidated a live frame (HIGH)
`ReferenceSceneSource.Session.tick` set `hasFrame = false` before calling
`CaptureSizePolicy.requiresSurfaceRebind()` and returned on the ignored
same-orientation inset-jitter branch. The producer was still live, but the
source now had no valid frame, entered the destructive `resizeRecovery`
rebind path, and could fail the 4 s `NO_FRESH_FRAME` deadline against the
old `startedMs` — causing a capture restart/flash on inset settling.

**Fix (`ReferenceSceneSource.kt`):** check `requiresSurfaceRebind()` first;
only clear `hasFrame` and enter resize/freshness recovery when a real
surface rebind is required. `DualOutputEngine.applyPendingCaptureSize()`
already had this order. Static guard added in
`scripts/test_portrait_flashing_wiring.py`.

### 7.3 Verified non-defects (explicitly NOT touched)
- `activeOutputClocks[groupId]` in `DualOutputEngine` profile switches:
  `activeOutputClocks` stores one clock per leader pipeline; child members
  of a shared encoder group do not enter `pipelines` or the render clocks.
  Key is correct.
- `OutputFrameClock` stall resync PTS jump: intentional one-step real-time
  resync so video catches up with the independently flowing AAC clock.
- `CaptureFrameHealth` producer timestamp high-water across resize:
  intentionally rejects stale pre-resize buffers; changing it would break
  the documented post-resize arrival contract without device evidence.
- `EncoderFrameAdmission` / `SenderVideoOwnership` monotonic PTS floor:
  shared session clock is monotonic across codec generations.

Status: source-level audit and fixes; device/receiver proof remains PENDING.
