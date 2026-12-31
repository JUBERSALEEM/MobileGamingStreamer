# ASI engineering map and acceptance gaps

This document describes the current implementation, not certification. Recheck the actual source and CI results for the build being evaluated.

## Ownership and evidence flow

- `ThermalWorkloadMonitor` reads Android thermal status on the existing service heartbeat and samples headroom on its existing cadence. A failed status read becomes unknown. Headroom has its own sample time; battery temperature is not CPU, GPU or skin temperature.
- `AsiCoordinator` owns the existing `ThermalWorkloadPolicy`, `EncodedWorkloadGovernor`, `PerOutputThermalPolicy` and `SustainableAbrPolicy` instances for each session. Monitor and rendering routes submit observations, rather than independently instantiating governors; workload recommendation and arbitration run under the same lock using the coordinator's as-of thermal evidence. Preview safety history is copied into a fresh policy instance across sessions, while encoded and network histories reset. This is still **not** one atomic sensor collection cycle, and other lifecycle, admission and destination recovery policies retain their own owners.
- For the shared RootEncoder route, `StreamHealthMonitor` samples each eligible destination on the existing watchdog. `SharedNetworkHealth` blocks common-encoder bitrate recovery if any eligible output is unknown, stale, reconnecting or pressured. Failed/removed outputs are excluded. The primary's socket-byte estimator still supplies the automatic bitrate proposal; this does not estimate spare uplink capacity and does not provide independent per-output bitrate adaptation. A slow secondary is identified as a limiting slot, but does not independently command an automatic down-step.
- For independent output groups, `DualOutputEngine` owns one MediaProjection/GL capture path and uses `EncoderGroupPlan` to share video only when profiles are compatible. It applies coordinator FPS and bounded-mailbox commands. Independent RTMP transports keep separate queue/reconnect lifecycles. The independent route does not have complete per-destination ASI network arbitration. A bounded two-sample window now records codec output-event cadence per group in the periodic diagnostics; a missing, reset or stale counter produces no rate. It is not a measure of captured unique frames, intended frame pacing, successful retune, or receiver playback. The shared RootEncoder route has no equivalent observation here.
- `AsiManualBitrateActuation` groups manual bitrate requests before one call per encoder group. The service shared route and independent route report a successful setter as unverified, not measured codec bitrate or receiver delivery. Auto bitrate cooldown is armed only after a setter returns successfully, not on a rejected proposal.
- Capture health, encoder recommendations, network input, and status snapshots are updated at different times. Freshness gates prevent some unsafe recoveries but do not produce the required all-subsystem atomic authority. Capture cadence, force rendering, start/stop, reconnect, some manual controls and resolution lifecycle still have owners outside ASI. Do not describe this as a complete coordinated control plan.
- `PipelineRecording` collects periodic bounded samples plus a bounded 128-entry ASI change journal while recording. It exports a dropped-event count; it contains no stream URL/key, destination labels or group IDs. Commands and setter returns are not output verification. Neither socket writes nor LIVE imply receiver playback.

## Remaining engineering work

- Complete a coherent collection cycle across independently timestamped sources, typed actuator outcomes and precedence; protect owner-thread application against a session or higher-priority change after a plan is returned. The current lock gives consistent as-of evaluation but cannot atomically sample Android and socket/GL sources or prove a submitted command remained current when applied.
- Add local device capability vs sustained-qualification evidence, gameplay impact and honest confidence labels. Existing codec advertisement and init checks do not establish sustained performance.
- Complete per-destination adaptation and safe group trade-offs, including network metrics beyond accepted socket bytes, encoder cost, independent routes and recovery.
- Implement meaningful Smart Auto preflight, user-facing active reasons and explicit manual conflicts, rather than advertising capability selection as sustainability.
- Design codec-specific safe live resolution transitions, keyframes, receiver validity and A/V continuity. Current code does not demonstrate seamless reconfiguration.
- Instrument actual output and A/V timing, make additional short-duration events observable, and run performance and endurance tests. There are no claims of measured performance gains in this document.
- The debug projection fixture now requests consent from a focused live activity rather than a delayed callback tied to a potentially destroyed activity. This fixes a lifecycle hazard, but the original missing-consent and zero-frame failures have not been proven to share a root cause. Compare CI instrumented outcomes before deciding whether the change corrected either symptom. An attached VirtualDisplay is not frame-arrival proof.

## Matte Clay changes and evidence gap

The repeated curved diagonal ribs and dots were drawn in the central Clay renderer on dark raised cards. That texture has been removed at its source. The default neutral dark raised face now uses cached, outline-clipped vertical, broad radial and edge illumination layered with the existing shape-masked extrusion and inner shoulders. Clay controls and Scene Studio host skins reuse the renderer; light, coloured actions, recessed wells, selectable gradient variants, Glass, Neu and Hybrid retain their separate behavior. User-selected wallpaper patterns and functional scene composition guides are not the removed card texture.

This is an implementation change, not visual approval. The attached matte-black reference shows a particular whole-page layout and rounded volume; neither screenshot fixtures with synthetic configuration nor source checks establish a match. Capture the exact candidate running on Android in dark Clay with Soft Matte, including the Appearance, Studio, Encoder, Settings and navigation routes in portrait and landscape; compare silhouettes, full-face curvature, wells, focus and contrast against the reference. Exercise persistent settings and real actions, and measure rendering responsiveness during a real broadcast. These checks remain outstanding unless separately documented with results. No real phone was available for this assessment.

## Physical reference acceptance procedure (not yet executed)

1. Record candidate commit, APK SHA-256, build/version, Android version, device configuration, power source, battery level, ambient conditions and starting battery temperature. Note unavailable sensor fields as unavailable. Install the exact signed candidate; use a real, user-authorized projection grant.
2. Start BGMI in a repeatable scene; record gameplay frame-time/input responsiveness baseline without streaming. Keep game settings, orientation, brightness and network conditions consistent across comparisons.
3. Start explicit diagnostics and record selected profile, advertised versus runtime evidence and preflight result. Broadcast one destination with capture, scene, hardware video and AAC. Verify actual receiver video and audio, initial keyframe, orientation, capture freshness and timestamp continuity; do not equate socket connection or accepted bytes with playback.
4. Run for at least one hour; export local bounded diagnostics. Record gameplay frame-time distribution, video output cadence, drops, queue growth, memory, thermal status/headroom age, battery temperature, energy, decisions and actuator outcomes when observable. Compare comparable output quality, not just device temperature.
5. Repeat with compatible multi-destination outputs, then incompatible output profiles if supported. Record encoder-group count, workload and receiver behavior. Induce one destination's congestion or disconnect using a controlled test network; verify healthy siblings, bounded queues, independent retries, truthful statuses, recovery, and common encoder trade-offs.
6. Introduce a controlled network degradation and restoration; record each destination's evidence, adaptation, cooldown and actual receiver output. Do not treat a short speed test or accepted bytes as sustained capacity.
7. Observe thermal worsening safely under normal gameplay; do not override Android protection. Record sensor availability, observation timestamps, changes and recovery. If an unsafe condition occurs, stop and cool the device; never manufacture a thermal state to claim acceptance.
8. Exercise manual overrides, both orientations and repeated start/stop, and any implemented reconfiguration. Verify no duplicated/lost audio, PTS regression, sustained drift, leaks, stale video, false LIVE or unexplained interruption. Compare receiver recordings and timestamps; unit tests alone are not proof of A/V continuity.
9. Document pass/fail, raw evidence, unavailable measurements, interruptions and repeatability. Store private recordings locally or explicitly user-exported; do not commit capture files, device identifiers, URLs or keys.

## Phase 09 — unified runtime evidence and adaptation (not device-verified)

Added as additive, session-fenced components that do NOT replace the existing `AsiCoordinator`,
`ThermalWorkloadPolicy`, `PreviewCpuPressure` or `EncodedWorkloadGovernor`:

- `RuntimePerformanceEvidence` — one bounded as-of snapshot the arbitration and runtime managers read:
  device (thermal/CPU/memory/battery + severity), streaming (measured/target FPS + backpressure),
  network (kbps + pressure + staleness), audio, preview, multistream (fresh/unmeasured/reservation),
  transaction. UNKNOWN and stale evidence are never published as healthy; session fence demotes the
  whole snapshot.
- `ThermalAdaptivePolicy` — sustained-trend four-level ladder (NORMAL/WARNING/CONSTRAINED/CRITICAL),
  10 s sustained-pressure detection, 30 s change cooldown, 120 s recovery, immediate emergency action
  for critical thermal status. Adaptation order: background → preview → effects/scene → CPU/GPU →
  FPS → bitrate only when the stream itself cannot hold pressure.
- `MemoryPressurePolicy` — sustained/emergency memory management with optional-work-first reduction;
  never releases live resources, never tears down codecs/EGL.
- `CpuGpuPressurePolicy` — sustained CPU ladder; GPU is honestly STRUCTURALLY UNKNOWN (no direct GPU
  telemetry exists on the supported Android surface).
- `RuntimeAdaptationCoordinator` — one coherent Smart Auto decision layer composed over the evidence
  stack (EMERGENCY / FPS_STEP_DOWN / OPTIONAL_WORK_OFF / PREVIEW_LIMIT / HOLD / RECOVER), carrying a
  structured reason and the exact evidence it was built from; last-known-good preservation; hysteresis
  and cooldown; stale-fenced sessions hold safe.
- `RuntimeAdaptationBridge` + `AsiCoordinator.runtimeAdaptation(now, inputs)` — advisory-only
  session-scoped integration point (fresh per `nextSession()`); never an actuator and never writes
  live config directly.
- `SmartAutoLoop` (`AsiCoordinator.smartAuto(nowMs, inputs)`) — THE ONE owned Smart Auto evaluation
  loop per session: bounded cadence (≥3 s between full evaluations), depth-aware (a full
  streaming/multistream/transaction request never reuses a shallow cached decision), session-fenced
  (retires on `nextSession()`/`retire()`); the heartbeat in `RtmpBroadcastService` calls it for BOTH
  paths every tick (cadence-bounded inside). `SmartAutoAdvisory` applies the decision strictly as a
  clamp — preview FPS, published encoded caps, optional-work (scene effects, overlay refresh), and a
  step-down gate that refuses stale advisory evidence. Entry producers:
  `DualOutputEngine.smartAutoInputs` (dual path: multistream counts/measured px/s, transaction
  in-flight, retained audio state, reserved slots) and the service classic-path builder (vitals +
  preview + the last real watchdog window; never fabricated). Decision observability: changed
  actions emit a bounded capped capped diagnostic (`component=smart_auto ...`).
  **Source-level wiring is implemented; no Android build is available in this sandbox, so the tick
  sites and actuators are NOT compiled or device-verified.**
- `TransactionalQualityRecovery` — bounded state machine for one quality step per transaction
  (prepare → apply → verify downstream → commit / rollback). Rollback is never a commit.

All nine components are JVM-tested; 861 green total (86 new tests). NOT device-verified: nothing above
claims battery, GPU, thermal-trip or codec/receiver evidence on a physical device. The production
tick sites actuate through the existing `AsiCoordinator.Plan` → actuator path; the Smart Auto advisory
clamps optional work (preview FPS, scene effects, overlay refresh, published encoded caps) and is
session-gated, but no Android build is available in this sandbox to validate the live tick sites.
