# ASI execution update

## Verdict: NOT READY — SPECIFIC SOFTWARE DEFECTS REMAIN

This is a partial implementation, not completion of the master directive. In particular, four projection instrumentation failures from the preceding candidate remain unexplained and unfixed, and Smart Auto, output verification, and visual acceptance are incomplete. This update supersedes the relevant command-lifecycle and CPU-clock statements in `MASTER-ENGINEERING-AUDIT.md`; the rest of that audit remains useful historical detail, not evidence of new acceptance.

## Provenance and preservation

The restored checkout's base was `5bdd717` while its remote branch had advanced to `ce5bf61`. A temporary independent Git index was populated from the entire restored working tree, including untracked files and tracked deletions. Its tree hash exactly matched the remote tree (`ee491fd37ffc85d73af50e4c174f8d78335901e7`). HEAD/index were advanced to that matching ancestor without overwriting work. Implementation candidate: `c066402b9b383bec03e46239a0150a34a2e63fb0` on `arena/f7ea7429-mobilegamingstreamer`. No PNGs, APKs, secrets, or private captures were committed.

## Architecture and implementation

The existing session's `AsiCoordinator` still owns thermal preview, encoded pacing, mailbox and shared ABR policy histories; projection, encoder, audio and transport resources remain with the existing service/engines. No second engine was added. The target is one session authority with explicit observation provenance and freshness, workload-specific qualification, prioritized plans, owner-thread resource validation and auditable command/result/observation stages. That target is not yet complete.

`AsiCoordinator.executeBitrate` now uses unique process-local session and command IDs. A newer decision supersedes a pending command for the same encoder, including between shared manual and automatic decisions. Before a setter executes it rechecks the command identity, session retirement, 15-second deadline and, for increases, fresh thermal, capture, group and applicable shared network evidence. The shared service and grouped independent path call it in the existing control path, retaining one command per encoder group; teardown/session replacement retires pending commands. Diagnostics export session and command IDs. `DeviceVitals.cpuPercentSince` returns unavailable rather than assuming a 100-Hz clock when `sysconf` fails or returns invalid data.

These are targeted improvements, not a universal transaction protocol. The guarded setter is synchronous under the coordinator lock; its Android threading and latency have not been measured. There is no codec output-setting readback or causal verification of a bitrate command, nor is there an atomic owner-thread generation check for every FPS, preview, capture, audio, resolution and recovery action. A successful setter continues to mean `SETTER_RETURNED_UNVERIFIED`, not verified encoding or playback. IDs are process-local and do not survive app process restart. A caller must still invoke the command on its existing resource/control path; no new actuator thread is introduced.

## Requirement status

Each row has one status. Verification is limited to the evidence named, not physical acceptance.

| Requirement | Status | Evidence and remaining limitations |
|---|---|---|
| Preserve existing branch and work | IMPLEMENTED AND VERIFIED | Complete tree-hash comparison and matching-tree fast-forward; implementation pushed to active branch. |
| Investigate actual projection failures and establish causes | PARTIALLY IMPLEMENTED | Previous CI annotations and current production/fixture paths inspected; four failures described below. Root causes remain unknown. |
| Resolve projection failures without weakening tests | NOT IMPLEMENTED | Required assertions and workflow remain intact; no evidence-based fix yet. |
| Coherent complete single-authority architecture | PARTIALLY IMPLEMENTED | Coordinator owns several policies and now guards bitrate commands; capture, audio, retry, resolution and other authorities remain separate. |
| Freshness and truthful sensor evidence | PARTIALLY IMPLEMENTED | `AsiCoordinator` timestamp/freshness states, `ThermalWorkloadMonitor`, corrected `DeviceVitals`; no comprehensive simultaneous observation model or GPU evidence. |
| Sustainable representative combined-workload qualification and invalidation | NOT IMPLEMENTED | Advertised encoder capabilities and cadence are not sustained BGMI/capture/audio/network qualification. |
| Full bottleneck diagnosis | PARTIALLY IMPLEMENTED | Thermal, capture freshness, output backpressure and socket health exist; no reliable complete CPU/GPU/memory/audio/network attribution. |
| Session/unique bitrate command, stale guard, timeout, supersession and acknowledgement | IMPLEMENTED BUT NOT VERIFIED | `AsiCoordinator.executeBitrate`, `RtmpBroadcastService`, `AsiManualBitrateActuation`, `DualOutputEngine`; synthetic tests pass, Android concurrency and real codec execution unverified. |
| Observed output and verification for bitrate and all other actuators | NOT IMPLEMENTED | Setter result and codec-output cadence do not prove codec configuration, delivered bitrate or receiver playback. |
| Complete priority, manual override and return-to-auto arbitration | PARTIALLY IMPLEMENTED | Manual and shared auto bitrate share a command guard; other settings and independent automatic network adaptation lack complete authority/precedence. |
| Smart Auto device/network/thermal/memory/audio/destination preflight | PARTIALLY IMPLEMENTED | `StreamingProfileSelector` uses advertised encoder evidence and existing thermal refusal; no sustained qualification, network capacity, full memory/audio/destination-aware optimization. |
| Smart Auto runtime hysteresis, cooldown, recovery and explanations | PARTIALLY IMPLEMENTED | Existing thermal and shared ABR histories, status and diagnostic explanations exist; not a unified complete optimizer. |
| Single capture and EGL engine with independent transport recovery | PARTIALLY IMPLEMENTED | Existing mutually exclusive routes and independent transport lifecycles preserved; projection tests fail and actual congestion/recovery unverified. |
| Shared AAC and A/V continuity | PARTIALLY IMPLEMENTED | Existing `ProcessedMixAudioSource`, `SessionMediaClock` and shared encoder preserved; no real receiver drift/restart proof. |
| Topology-aware network adaptation | PARTIALLY IMPLEMENTED | `SharedNetworkHealth`, independent groups, shared ABR gate; socket bytes are not capacity or receiver proof, independent automatic arbitration is incomplete. |
| Safe live resolution change and A/V verification | NOT IMPLEMENTED | Capture resize is not verified encoder resolution switching; no claim of seamless transition. |
| Thermal/performance control and measurements | PARTIALLY IMPLEMENTED | Existing preview/encoded workload policies and local tests; sustained device thermal, gameplay frame times, GPU, battery and energy are unmeasured. |
| Shared physically convex matte-black clay geometry, ≥11dp depth | PARTIALLY IMPLEMENTED | Existing `ClayStudioMaterial` and `ClayEngineSpec` include 11dp dark card extrusion and shape-clipped lighting; actual appearance and full coverage not established. No new UI implementation was made in this update. |
| Distinct Clay/Glass/Neu/Hybrid and functional states | PARTIALLY IMPLEMENTED | Existing material dispatch and source checks; full live-screen interaction and appearance unverified. |
| Actual app screenshots compared with supplied second reference | BLOCKED | Reference `Screenshot_20261205_154954_Google.jpg` inspected: dark raised panels, recessed wells, rounded active pills and navigation. CI artifact storage is unreachable from sandbox, so exact-candidate running-app pixels could not be inspected or compared. No visual match claimed. |
| Focused local tests | IMPLEMENTED AND VERIFIED | 49/49 ASI/cadence/PhaseN JVM tests, 120/120 thermal/performance policy JVM tests, all 27 Python scripts passed. These use synthetic data and structural checks, not device results. |
| Consolidated Android CI and exact-candidate APK | PARTIALLY IMPLEMENTED | Run 47544085941 on `c066402` built and signed, but failed the required emulator instrumentation gate, 24/27 passed. |
| S25 Ultra/BGMI physical acceptance | BLOCKED | No physical device or receiver available. Detailed checklist in `ASI-implementation-status.md`. |
| Complete master directive | PARTIALLY IMPLEMENTED | The above unresolved software and evidence gaps preclude software-complete or ready verdicts. |

## Fixture decision-to-result examples

`AsiCommandExecutionTest.sameValueCommandsHaveUniqueIdsAndOldCannotExecute`: synthetic 2 Mbps manual decisions receive distinct IDs; the older decision cannot invoke its fake setter, the newer invokes once, and its result is `SETTER_RETURNED_UNVERIFIED`. `increasedWorkIsRevalidatedAgainstNewThermalPressure` rejects a synthetic 6 Mbps increase when thermal status changes to critical before execution. `manualDecisionSupersedesPendingAutomaticCommand` exercises a shared encoder with a synthetic automatic reduction replaced by a manual decision. These are JVM fixtures, not device, network or receiver observations.

## Projection findings

The last completed CI candidate before this update, [run 47538185441](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47538185441), passed 23/27 instrumentation tests. `repeatedPortraitAndLandscapeConsentStartupAndTeardown` obtained a valid grant and attached surface/VirtualDisplay but observed zero producer arrivals/acquisitions. `portraitCaptureStartsWhenInitialSceneSizeIsLandscape` and `realPortraitProjectionCoversOutput` saw `RESULT_CANCELED` with no data before the consent button was located. `realLandscapeProjectionCoversOutput` reported no native frames. The available trace establishes at least two symptom classes, not their causes or a common cause. The current code was inspected but no speculative production or fixture modification was claimed as a fix. CI log and prior screenshot artifact downloads failed at the external Actions storage endpoint; local Android SDK, adb and emulator are not available. Required test assertions remain unchanged.

## Consolidated verification

The single consolidated [run 47544085941](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47544085941) for `c066402` **FAILED** overall. Release unit tests and lint passed; signed release packaging succeeded; emulator install, launch and 10-second process check passed. Required instrumentation ran 27 tests, 24 passed and three failed: `repeatedPortraitAndLandscapeConsentStartupAndTeardown`, `portraitCaptureStartsWhenInitialSceneSizeIsLandscape`, and `ProjectionCapturePixelTest.realPortraitProjectionCoversOutput`. All three saw portrait consent return `RESULT_CANCELED` before a system affirmative button was found; why remains unknown. `realLandscapeProjectionCoversOutput` and both repeated native resize tests passed in this run. That does not establish a fix for previously observed zero producer arrivals. `scene-verification` was skipped by the existing release-dispatch condition. The exact unit-test count is not available from accessible annotations; no total is invented.

The release-build attestation reports `MobileGamingStreamer-0.5.78-release.apk`, package `com.jubersaleem.mobilegamingstreamer`, version 0.5.78 (code 89), source `c066402b9b383bec03e46239a0150a34a2e63fb0`, SHA-256 `fc37947e4baa3c9064e5d44fb4e8e90d9a24628be86cdc94129bd7255ce30868`. The artifact is in the run, but the sandbox could not download the screenshot artifact because the storage endpoint returned EOF. CI's `f29bf16` successor changes only `audit/ui-render-review/SOURCE.txt`. Neither a signed APK nor install/launch changes the NOT READY verdict. The older APK in `MASTER-ENGINEERING-AUDIT.md` is historical, not this candidate.

## Remaining priorities and physical checklist

1. Reproduce and independently root-cause consent cancellation and zero-producer-frame failures; fix and rerun the unchanged instrumentation tests.
2. Complete owner-thread epoch validation, asynchronous/timeout lifecycle, output observations and result verification across all controls, with bounded actuator latency and teardown races tested.
3. Implement representative, invalidatable workload qualification, device/network/memory/audio-aware preflight, bottleneck classification, integrated mode/manual authority and independent-group adaptation; keep absent evidence unknown.
4. Prove capture/codec/audio transition behavior, transport isolation, retries and receiver A/V continuity before offering any seamless resolution change.
5. Obtain exact-candidate real app screenshots and compare all required Clay controls, wells, nav, spacing and light across screens with the supplied reference; measure UI frame time while streaming.
6. On S25 Ultra with BGMI and controlled receiver(s), record candidate APK SHA and settings; measure baseline and in-stream gameplay frame times, capture and encoded cadence, receiver bitrate/FPS and A/V drift, thermal/energy/memory, one-hour endurance, orientation, consent/revocation/background, repeated start/stop and independent destination congestion/recovery. Preserve raw evidence with privacy controls. None has been performed here.
