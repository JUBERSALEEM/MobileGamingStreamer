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
- **Optimization changes — NOT YET MADE.** Only where measurements justify them. Trace actual
  codec consumption/PTS before claiming a specific rate (T04). Do not blindly disable
  fallback rendering; preserve static-frame
  delivery, keyframes, freshness and A/V clocks.
- Evaluate full-output blur/transition cost (T09) only if the effects were active in the case.
- Respect independent-path GPU handoff cost (T08): do not remove synchronization prematurely.

## Phase 4 — Camera/video/media optimization
- Likely deferred for this screen-and-still-images incident (T12). Camera conversion is already
  bounded; do not treat it as uncapped 60-FPS full-resolution capture.

## Phase 5 — Physical-device acceptance
- Safe repeated matched comparisons, game frame times, receiver output, thermal trajectory and
  energy/power proxies with limitations.
- Produce a recommended / unverified / unsupported profile matrix across device classes.
- **Status**: not started. No physical-device evidence has been collected. This is the
  prerequisite for any claim that heating is actually reduced.

## Likely incident sequence
**0 → 1 → 2 → targeted 3 → 5**

Physical acceptance must never disable Android thermal protection, raise thermal limits, or
conceal quality reductions. Any adaptive FPS reduction must be visible and governed by an
approved user-facing policy.
