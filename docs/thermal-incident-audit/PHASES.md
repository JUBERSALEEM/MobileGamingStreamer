# Thermal remediation phases

Six phases, numbered 0–5. Thermal corrections are kept in separate candidates from cosmetic
UI work so performance changes can be attributed.

## Phase 0 — Incident identity, evidence, safe baseline, attribution
- Establish exact installed APK/build/hash and per-output settings.
- Collect any existing diagnostic export.
- Define a safe baseline that does not require the user to deliberately overheat the phone.
- Separate confirmed code defects from suspected hotspots requiring device measurement.
- **Status**: source audit complete; per-output settings and diagnostic export still requested
  from the user (does not block source analysis).

## Phase 1 — Coordinate protective controls and actual downstream cadence
- Close the 30-FPS severe-cap gap (T02): a flat-30 cap is a no-op for 30 FPS streams.
- Feed forecast headroom into the encoded governor (T03), matching the preview policy threshold.
- Preserve clear requested / admitted / presented / encoded / sent / received metrics.
- **Status**: T02 and T03 implemented and contract-tested in
  `capture/EncodedWorkloadGovernor.kt` with call-site updates in `DualOutputEngine.kt` and
  `ReferenceSceneSource.kt`. Verified by the local JVM harness (see `POLICY-RESULTS.txt`).
  This is a contract-level correction, **not** a device-thermal measurement.

## Phase 2 — Small verified waste corrections
- **T14 packet logging — DONE.** RootEncoder BaseSender logs every video/audio packet by
  default (`isEnableLogs = true`); the app never disabled it. All RTMP client creation sites
  in `MultiRtmpStream` (primary, secondary, extra outputs) now call `setLogs(false)`.
  Genuine send failures still log via BaseSender's error path. Contract suites unaffected.
- **T18 encoder grouping — DONE.** `EncoderGroupPlan` key now includes only video
  picture/bitstream-compatibility fields (scene, orientation, quality, snapped fps,
  effective video bitrate, codec, encoder name, scaling, crop, iframe). Audio-only fields
  are excluded because audio is a single shared session-level AAC encoder — an audio-only
  difference no longer forces an unnecessary second video encoder group. User-facing
  compatibility messages still report the full profile. Verified: 111 thermal/performance
  + 246 pipeline contracts pass (new audio-grouping test).
- **T10 still-image scheduling — DEFERRED (documented).** `ReferenceSceneSource` forces
  `continuous=true` for any visible IMAGE source. The audit warns IMAGE stays conservative
  until animated-image decodes have a generation notification; no animation/widget feature
  is disabled. Removing it needs source-revision/generation tracking that does not exist,
  and risks freshness of still images that do update. Impact is also small while the game
  changes every frame. Not changed without device measurement.
- **T17 secondary overhead — DEFERRED (measure-first).** The session heartbeat already uses
  async `SharedPreferences.apply()` (non-blocking in-memory + scheduled disk write), so it
  is not a blocking I/O cost. The audit prescribes measure before optimizing; the heartbeat
  freshness signal is read elsewhere. Not changed blindly.
- T15 backlog asymmetry, T16 audio — deferred to Phase 3/5 where measurements justify them.

## Phase 3 — Targeted capture/GPU/effect optimization
- **Measurement instrumentation — DONE (diagnostics-only, no behaviour change).** Added the
  T06 aggregate workload view the Phase 3/5 pipeline needs. `WorkloadAggregate` (pure Kotlin,
  harness-tested) computes encoder group count, aggregate encoded pixels/s (per ENCODER GROUP
  — a shared encoder produces one picture, paid once) and total uplink (per DESTINATION —
  each RTMP client uploads independently). Wired into `PipelineRecording`, so the diagnostic
  JSON export carries a `workload` block. Observational only: reports configured cost, never
  changes any streaming behaviour. Verified: 118 thermal/perf (7 new tests) + 246 pipeline.
- **Optimization changes — T04 APPLIED.** The shared path had two cadence owners:
  `RtmpBroadcastService` set `setForceRender(true, activeProfile.fps)` once at start to the
  **requested** FPS, while `ReferenceSceneSource` constrained its own source clock to the
  governor-**admitted** FPS (T02/T03). So a governor-reduced encoded target left the
  forced-render path running at the requested rate — source-side FPS reduction did **not**
  reduce actual downstream GL/encoder work. **Fix:** the 2-second heartbeat now realigns
  `setForceRender` to the governor-admitted encoded cap whenever it differs from the
  currently-applied value. The reduction now bites the real render/encoder cadence, not just
  the source clock. No new policy or thread; the governor's own floors govern the value;
  isolated slow consumers, OS emergency stop, static-frame delivery, keyframes and A/V clocks
  are unchanged. Realignment is best-effort. **T09 and T10 remain deferred** — T09 needs
  knowing whether blur/transition effects were active (none reported); T10 needs
  source-generation notification infrastructure that does not exist and risks still-image
  freshness. Both changed only with device measurement, never blindly.
- **Status**: T04 applied and contract-verified (governor inputs unchanged: 118 thermal/perf
  + 246 pipeline pass). Source-level correction, **not** a device-thermal measurement.
- T09 (blur/transition cost) and T08 (independent-path GPU handoff) remain unchanged: T09 is
  evaluated only if effects were active in the case (none reported), and T08's synchronization
  protects healthy outputs from blocked siblings — do not remove it prematurely.

## Phase 4 — Camera/video/media optimization
- **Investigation complete.** The camera/video/media hot paths were audited; most were already
  bounded or optimized and are documented here as already-safe rather than changed:
  - **Camera capture bounded** (`scene-engine/.../CameraCaptureProvider.kt`): `MAX_EDGE = 1280`,
    `MAX_PIXELS = 640 * 480`; `chooseSize` selects the largest in-bounds capture size. Not an
    uncapped 60-FPS full-resolution path.
  - **Static image textures** (`scene/SceneCompositorGL.kt`): uploaded once at slot build then the
    CPU bitmap is recycled; `refreshTextSlotLocked` skips unchanged text content. No per-frame
    re-upload of static imagery.
  - **Video playback** (`scene/SceneVideoPlayer.kt`): MediaPlayer shell on a dedicated player thread;
    no GIF/decode allocation on the render hot path.
  - **RTMP fan-out** (`capture/MultiRtmpStream.kt`): per-client bounded queues with drop counters —
    the T15 backlog asymmetry is already handled.
- **T16 — applied (`capture/ProcessedMixAudioSource.kt`):** the mic callback ran the full voice-chain
  DSP (`processor.process`: noise gate, AGC, compressor, presence EQ) and a peak scan, then discarded
  the result and emitted silence when the mic was muted. T16 skips the DSP and peak scan when muted
  and not mixed with game playback, emitting zeros directly. **Behavior preserved** (muted = silence,
  unmute latency unchanged, sample clocks/timestamps unchanged, `includeGamePlayback` path unchanged).
  Source-level efficiency only — not device-thermal evidence.
- **T11/T13 deferred** (T11: off-air media lifetime management needs a scene-lifecycle model first;
  T13: local monitor path is not exercised by this incident's primary RTMP route).

## Phase 5 — Physical-device acceptance
- **Test plan written — NOT EXECUTED.** See `PHASE5-THERMAL-ACCEPTANCE.md`. It defines the
  matched-comparison protocol (baseline vs candidate, identical workload/duration/conditions,
  never deliberately overheating), the test matrix (T5-1…T5-7, with T5-3/T5-4 as the headline
  incident-shape comparison), the per-run records required, and the recommended / unverified /
  unsupported profile matrix across device classes (T06).
- **Status**: plan complete, no physical-device evidence collected. This is the prerequisite
  for any claim that heating is actually reduced. The Phase 1–3 corrections remain
  source-verified and contract-verified only until Phase 5 passes.

## Likely incident sequence
**0 → 1 → 2 → targeted 3 → 5**

Physical acceptance must never disable Android thermal protection, raise thermal limits, or
conceal quality reductions. Any adaptive FPS reduction must be visible and governed by an
approved user-facing policy.
