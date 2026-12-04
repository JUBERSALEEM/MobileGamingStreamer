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
- Packet logging (T14): measure volume; disable normal per-packet logs with bounded diagnostics
  only if confirmed.
- Backlog/keyframe asymmetry (T15): align shared-path app policy with native path.
- Static invalidation and lifecycle coupling (T10/T11): use source revisions/deadlines plus a
  valid repeat/keyframe floor; narrow global invalidation without merging unrelated outputs.
- Encoder grouping (T18): split audio policy from true video picture/bitstream compatibility
  without merging different scenes/crops/orientations.
- Measured audio/persistence work (T16/T17): measure before optimizing; preserve quality and
  clocks.

## Phase 3 — Targeted capture/GPU/effect optimization
- Only where measurements justify it. Trace actual codec consumption/PTS before claiming a
  specific rate (T04). Do not blindly disable fallback rendering; preserve static-frame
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
