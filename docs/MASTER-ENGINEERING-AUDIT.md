# MobileGamingStreamer — engineering audit

## Verdict: NOT READY

The requested complete architecture, Smart Auto, verified streaming actuation and visual acceptance are **not complete**. The migration in this assignment consolidates ownership of several existing runtime policies; it does not establish sustainable capability, verified changes to receiver output, or a single authority for every streaming decision. Required projection instrumentation fails. No S25 Ultra, BGMI, live receiver, endurance or in-stream UI-performance test was available. A signed APK is not a production-readiness verdict.

## 1. Provenance and governance

- Repository: `JUBERSALEEM/MobileGamingStreamer`; branch: `arena/f7ea7429-mobilegamingstreamer`.
- At discovery: local and remote `4a80cbe1e89f114884d88b50f74d9182cf6c8f73`; clean tree, divergence 0/0. This was a metadata-only successor to implementation `976f5a21156afc538562b99f4342544750d4a346`.
- Production implementation: `a6fde2b13e17ba70e5ce1c7023e20ae5b55db522` centralizes preview, encoded-workload, mailbox and shared-encoder ABR policy instances in `AsiCoordinator`.
- Test/evidence implementation: `7583fd47acf949642fec91f773c3c3fe5857069b` records bounded synthetic projection lifecycle events; no assertions were removed. `61c7926786f2c0107f23e8cc9345ce1ace021558` updates a stale ABR wiring assertion to assert the new full call chain, absence of a service-owned second governor, and successful-submission acknowledgement.
- CI-created metadata only: `e3075a651409c37a7727e3fcf29971da3a855b17` and `2afc48d2312c5c32fb6dc759d92b14ab9eb92855` update `audit/ui-render-review/SOURCE.txt`; they are not implementation changes. This audit is a documentation-only successor. The final response reports its actual commit and remote HEAD; a document cannot include its own commit hash without changing that hash.
- Latest APK: `MobileGamingStreamer-0.5.78-release.apk`, package `com.jubersaleem.mobilegamingstreamer`, version `0.5.78`, code `89`, source `61c7926786f2c0107f23e8cc9345ce1ace021558`, SHA-256 `507ec56ea831c22c076c09af202257eb09461c317999c378f446e742c9149280`, signed and installed on the emulator. Direct artifact `MobileGamingStreamer-Arena-release.apk` in [run 47538185441](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47538185441); the run failed instrumentation. The sandbox could not retrieve the artifact-storage URL; the CI annotation provides the digest. No newer APK is represented by the metadata or audit commits.
- Working tree was clean after integration of CI metadata and before writing this audit. No unrelated work was overwritten and no PNG, APK or diagnostic capture was committed.

## 2. Architecture audit

File paths below are relative to `app/src/main/java/com/jubersaleem/mobilegamingstreamer/` unless otherwise stated. Previous means the discovery revision; final means the tested implementation above. Unchanged subsystems were inspected, not rewritten or newly validated on a phone.

| Subsystem | Previous architecture | Final architecture / changes | Remaining issues |
|---|---|---|---|
| Capture | `capture/CaptureOwnership.kt` gate; service-owned projection; `DualOutputEngine` or `scene/ReferenceSceneSource` selected for route; one VirtualDisplay per projection | Same production owners; debug fixture and tests add bounded lifecycle trace | Consent cancellation and zero-frame failures unresolved; projection revocation, background and repeated cycles need device evidence |
| Rendering/EGL | `DualOutputEngine` OES producer, shared context and bounded `OutputFrameMailbox`; `ReferenceSceneSource` production shared route | Same engines and actuator threads; each now submits raw workload to coordinator | Real GPU contention, context loss, full orientation and UI streaming cost not established |
| Encoder | `EncoderEvidenceReader` advertises hardware surface AVC and instance hints; `OutputPipeline` codec; separate `EncodedWorkloadGovernor` at each route | One coordinator-owned encoded policy; `OutputFrameClock.setFps` and mailbox limits consume plans; codec output counter observed on independent route | Advertised is not initialized/sustained; no codec bitrate readback, controlled live-resolution transition, or verified output change |
| Audio/A/V | `ProcessedMixAudioSource`, AAC shared per session, `PcmSampleClock`/`SessionMediaClock` | No replacement; audio ownership preserved | Real receiver sync, interruption and restart continuity unverified |
| Transport | RTMP transport with bounded queues, health and retry; `SustainableAbrPolicy` previously service-owned | Coordinator now owns shared ABR history/evaluation; actual setter remains on service owner | Socket bytes are not spare bandwidth or receiver delivery; no RTT/loss evidence in ASI |
| Multi-destination | `EncoderGroupPlan` shares compatible codecs; `MultiRtmpStream` and `ExtraOutputSlot` isolate delivery/retry | Same topology; shared health gates common-encoder upward change | Independent route lacks full ASI network arbitration; slow secondary does not command an independent shared down-step; needs real congestion tests |
| Thermal | `ThermalWorkloadMonitor` samples OS and had separate preview policy | `evaluateThermal` owns policy and as-of arbitration; copies preview history on new session | Not CPU/GPU Celsius; unavailable/stale remains unknown; no full-device thermal qualification |
| Performance | Pacing, bounded mailboxes and vitals existed | Existing controls retained; `evaluateWorkload` moves policy ownership, not a benchmark optimization | Gameplay frame times, GPU contention, energy, allocations and sustained streaming not measured |
| ASI | `AsiCoordinator` arbitrated proposals made by independently owned policies | Owns four policy instances, evaluates samples under lock; old session has distinct coordinator, preview history copied | Not all policies/actuators are under it; observations are as-of, not simultaneous; no owner-thread command epoch validation or output verification |
| Smart Auto | `StreamingProfileSelector.selectAll` uses mode and advertised codec evidence; persisted in `MainActivity` | Same preflight and mode behavior | Not the requested full ASI-powered sustainable preflight/runtime mode or clear end-to-end manual ownership |
| UI/material | `ClayStudioMaterial` centralized outline shadows and smooth cached face; prior `ada2bef` removed rib/dot texture | Unchanged this assignment; Clay, Glass, Neu, Hybrid still dispatched in `ClayMaterial` | Actual candidate screenshots could not be inspected; reference match, sculpted geometry and streaming performance are unproven |
| Recovery | `StreamRecoveryDriver`, `PipelineLifecycle`, owner gates and bounded retries | Existing independent destination and capture lifecycles retained | Failures and recovery do not have universal ASI arbitration or proven A/V continuity |

## 3. Requirement completion matrix

Statuses below use only the requested terms. “Verified” is limited to the stated tests, not device certification. Source/test abbreviations: **AC** = `capture/AsiCoordinator.kt` (`evaluateThermal`, `evaluateWorkload`, `evaluateNetwork`, `updateGroups`, `recordBitrateResult`, `nextSession`); **AW** = `app/src/test/java/.../capture/AsiWorkloadIntegrationTest.kt`; **AT** = `AsiCoordinatorTest.kt`; **PW** = `scripts/test_asi_safety_wiring.py` and `scripts/test_consolidated_streaming_wiring.py`; **CI** = run 47538185441. Other paths are explicit enough to locate uniquely under the repository.

| Directive requirement | Status | Evidence: source / tests / limitation |
|---|---|---|
| 1.1 initial and remote reconciliation, preservation | IMPLEMENTED AND VERIFIED | `git fetch`, status/divergence/log above; no unrelated changes |
| 1.2 discovery and target architecture before changes | PARTIALLY IMPLEMENTED | Production paths and ownership traced and design stated before edits; not a complete proof of every runtime interaction |
| 1.3 anti-patch/production claims | PARTIALLY IMPLEMENTED | One policy ownership migration plus lifecycle instrumentation; target architecture still incomplete, so this report does not claim product completion |
| 2.1 capture/permission/VD/orientation/teardown | PARTIALLY IMPLEMENTED | `CaptureConsent`, `CaptureOwnership`, `RtmpBroadcastService`, `DualOutputEngine`, `ReferenceSceneSource`; `IndependentProjectionStartupTest`, `ProjectionCapturePixelTest`; CI fails as detailed below |
| 2.2 EGL, synchronization, producer and frame pacing | PARTIALLY IMPLEMENTED | `DualOutputEngine`, `OutputFrameMailbox`, `OutputFrameClock`, `ReferenceSceneSource`; CI GPU/resize tests pass; context loss and sustained GPU/contention not verified |
| 2.3 codec capability, lifecycle and cadence | PARTIALLY IMPLEMENTED | `EncoderEvidenceReader`, `StreamingProfileSelector`, `OutputPipeline`, `EncoderCadenceTracker`; `EncoderCadenceTrackerTest`; advertised support and event counts are not sustained qualification or confirmed settings |
| 2.4 audio capture, timing, drift and interruption | PARTIALLY IMPLEMENTED | `ProcessedMixAudioSource`, `Pcm16FrameReservoir`, `SessionMediaClock`, `AudioSequencingTest`, `StreamContinuityTest`; real receiver drift and interruptions unmeasured |
| 2.5 RTMP, groups, queues, retries and recovery | PARTIALLY IMPLEMENTED | `MultiRtmpStream`, `OutputPipeline`, `EncoderGroupPlan`, `ExtraOutputSlot`, `VideoBacklogPolicy`, `StreamRecoveryDriver`; routing/queue unit tests; real multi-destination validation absent |
| 2.6 inventory competing control systems | PARTIALLY IMPLEMENTED | AC now owns four policies; `StreamingProfileSelector`, safety stop, startup, capture and retry state still have separate authority |
| 3.1 central observe→decide→apply→verify authority | PARTIALLY IMPLEMENTED | AC, AW, PW, `RtmpBroadcastService.tickGovernor`, both render routes; setter outcome is unverified, other authorities remain |
| 3.2 device capability and confidence | PARTIALLY IMPLEMENTED | `EncoderEvidenceReader`, `DeviceVitals`, `StreamingProfileSelector`; codec advertisement and memory/battery/OS status exist; complete SoC/CPU/GPU model and evidence taxonomy do not |
| 3.3 sustainable combined workload qualification | NOT IMPLEMENTED | No durable representative qualification of BGMI/capture/EGL/codec/audio/network/preview; codec/rate tests and cadence observation are insufficient |
| 3.4 discriminate CPU, GPU, thermal, encoder, capture, render, memory, network, audio and projection bottlenecks | PARTIALLY IMPLEMENTED | Thermal, capture freshness, backpressure and socket health tracked in AC and existing monitors; no comprehensive reliable multi-signal diagnosis or CPU/GPU attribution |
| 3.5 thermal freshness, trend, pressure, control and recovery | PARTIALLY IMPLEMENTED | AC `thermalRisk`/`trend`/`evaluateThermal`, `ThermalWorkloadMonitor`, `ThermalWorkloadPolicy`, `EncodedWorkloadGovernor`; AT, AW, thermal harness; needs real sustained device evidence and bottleneck-specific control |
| 3.6 topology-aware network, throughput, RTT/loss, destination recovery | PARTIALLY IMPLEMENTED | `SharedNetworkHealth.assess`, `SustainableAbrPolicy`, AC `evaluateNetwork`, `ExtraOutputSlot`; test coverage for freshness/independence; no reliable capacity, RTT/loss or complete independent-group adaptation |
| 3.7 unified priority/cooldown/application/verification plan for capture, encoder, FPS, resolution, bitrate, rendering, preview, destination and audio | PARTIALLY IMPLEMENTED | AC plans preview/FPS/slots/shared bitrate, AT/AW; capture/resolution/audio/retry outside plan, application not epoch-validated, output not verified |
| 4.1 Smart Auto device/network/thermal/memory preflight and sustainable starting profile | PARTIALLY IMPLEMENTED | `MainActivity`, `StreamingProfileSelector`, `EncoderEvidenceReader`, `StartupPipelineDialog`; advertisement-based selection and critical thermal refusal, not measured sustainability or network qualification |
| 4.2 runtime Smart Auto and explanation | PARTIALLY IMPLEMENTED | AC runtime safety and shared ABR, `ThermalWorkloadMonitor`, service status; not a unified mode-dependent end-to-end optimizer |
| 4.3 manual priority, unsupported choices and return to automatic | PARTIALLY IMPLEMENTED | `StreamingModeCodec`, `MainActivity.saveStreamingMode`, `AsiManualBitrateActuation`, AC manual requests, `AsiManualBitrateActuationTest`; not all controls have a unified visible precedence contract |
| 4.4 transparent operating profile, bottleneck, confidence, health and recovery | PARTIALLY IMPLEMENTED | `PipelineDiagnosticsCard`, `PipelineRecording`, `AsiDecisionJournal`, startup selections; no complete verified Smart Auto explanation |
| 5 bitrate and FPS decisions reach production actuators | IMPLEMENTED BUT NOT VERIFIED | `RtmpBroadcastService.tickGovernor`/`applyEncoderBitrate`, `OutputPipeline.setVideoBitrate`, `DualOutputEngine` and `ReferenceSceneSource` pacing; AW/PW cover policy and wiring; setter/clock target not receiver output |
| 5 resolution/capture reconfiguration with A/V-safe verification | NOT IMPLEMENTED | Existing resize handles capture bounds, not proven live encoder-resolution switching; no receiver/keyframe/A-V verification |
| 5 preview, render workload and destination recovery | PARTIALLY IMPLEMENTED | AC and existing `PreviewFrameClock`/mailbox, independent recovery drivers; no universal per-actuator verification |
| 6 sustained performance and reliability | BLOCKED | Local pure/structural tests and CI emulator do not measure game frame times, real encoder/GPU contention, energy, GC or hour-long reliability |
| 7.1 true convex reference material and ≥11-unit depth | PARTIALLY IMPLEMENTED | `ClayStudioMaterial.darkClayConvexFace`, `ClayEngineSpec.darkExtrusionDp` (11 **dp** for cards), shape shadows; actual geometry/lighting match and density behavior not visually accepted |
| 7.2 reusable live-state controls | PARTIALLY IMPLEMENTED | `ClayComponents`, `ClayMaterial`, `StudioSurface`, scene host skin; `ClayEngineStructureTest`, `MaterialReferenceScreenshotTest`; dialogs/sheets and all real interactions not comprehensively validated |
| 7.3 distinct styles and removal of unwanted card texture | IMPLEMENTED BUT NOT VERIFIED | `ClayMaterial` routes distinct styles; `ClayStudioMaterial` no rib/dot texture, `scripts/test_reference_ui_redesign.py`; wallpaper choices remain explicit; actual screen-wide visual inspection unavailable |
| 7.4 actual-screen comparison | BLOCKED | Run artifacts exist but storage download failed; synthetic Robolectric captures are not real app acceptance; no visual match claimed |
| 7.5 UI rendering while live | BLOCKED | Cache/outline used in source, but no device GPU/frame-time measurement with streaming |
| 8 migrate policies without a second capture engine | PARTIALLY IMPLEMENTED | AC ownership migration; production capture engines unchanged and gated; lifecycle/actuator ownership not fully centralized |
| 9.1 focused local unit/structural/integration checks | IMPLEMENTED AND VERIFIED | 46 pure ASI tests, 120 pure thermal/capture tests, 14 `PhaseNStructureTest` methods, all 27 Python scripts passed; Android-specific execution requires CI/device |
| 9.2 controlled CI; report failures | PARTIALLY IMPLEMENTED | One candidate run, then one after a verified stale-test correction; both failures reported, no jobs/tests disabled. Final CI fails instrumentation |
| 9.3 separate test categories | IMPLEMENTED AND VERIFIED | Matrix below separates source, JVM, Android, emulator and physical evidence |
| 10 S25 Ultra/BGMI acceptance | BLOCKED | No physical device or receiver. Procedure in `docs/ASI-implementation-status.md`; no invented measurements |
| 11 audit/provenance, architecture, matrix, ASI, UI, tests, metrics, security, priorities, verdict | IMPLEMENTED AND VERIFIED | This report, CI links, explicit gaps; no claim that the requested product is complete |
| 12 preserve, no fabrication, full implementation, final audit | PARTIALLY IMPLEMENTED | Work and audit delivered honestly; complete architecture and all requested behavior remain outstanding |

## 4. ASI functional analysis

**Authority:** one `AsiCoordinator` owns the four migrated policy objects for a session and synchronizes the evaluation of the relevant inputs and policy histories. It does not own `StreamingProfileSelector`, capture lifecycle, Android emergency stop, independent-destination retry, audio, or live resolution configuration. Thus this is not yet the directive's sole authority. Multiple timestamped sources are gathered at different times; the lock gives an as-of view, not simultaneous sensor sampling. Old render owners retain old coordinator instances. A returned plan still lacks an owner-thread generation/priority revalidation immediately before actuation.

**Observation versus inference:** OS status and fresh Android thermal headroom are inputs; battery temperature is battery temperature. Headroom trend needs distinct samples, and missing/stale evidence stays unknown. Local mailbox backpressure and socket-accepted bytes are narrower evidence, not CPU/GPU load, uplink headroom or viewer playback. `DeviceVitals.cpuPercentSince` estimates app CPU time and falls back to a 100-Hz clock assumption if `sysconf` fails; that estimate requires correction or explicit unavailable handling before treating it as robust telemetry. No sustainable workload qualification exists.

**Decision and actuation:** existing thermal hysteresis and gradual recovery supply preview/FPS/slot commands. Shared ABR runs from primary accepted bytes with shared destination recovery gating; the service performs the bitrate setter. A successful setter is `SETTER_RETURNED_UNVERIFIED`. Render clocks and mailbox limits change local admission; they are not observed delivered FPS. Manual grouped bitrate requests go once per codec and are subject to safety gates; the full precedence of every manual setting is not yet modeled.

**Verification:** independent codec-output events can be counted over bounded windows but may include repeated content, are not a receiver measurement and do not prove a particular bitrate command worked. The shared route lacks the equivalent cadence observation. No reliable post-command bitrate readback, receiver FPS/playback, live-resolution reconfiguration or A/V continuity verification is implemented. Smart Auto's existing profile selection uses codec advertisement, not demonstrated sustained operation.

## 5. Projection investigation

Latest [CI 47538185441](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47538185441) shows four failures out of 27:

1. `repeatedPortraitAndLandscapeConsentStartupAndTeardown`: fixture requested portrait, drew, obtained a successful result (`RESULT_OK`), resumed/focused; engine then reported valid OES surface and attached VirtualDisplay, but **zero producer arrivals and acquisitions**. This is not explained by missing consent in that attempt.
2. `portraitCaptureStartsWhenInitialSceneSizeIsLandscape`: fixture requested consent from a focused portrait activity, paused, and got `RESULT_CANCELED` with no data before the test found a consent control. It later resumed; no cancellation cause is established.
3. `ProjectionCapturePixelTest.realPortraitProjectionCoversOutput`: same observed cancellation pattern; cause unknown.
4. `ProjectionCapturePixelTest.realLandscapeProjectionCoversOutput`: consent got far enough to attempt pixels, but reported no native frames. The excerpt alone does not identify the failing producer stage.

Previously [run 47533878545](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47533878545) had 24/27 pass, with all three portrait-related tests failing before consent; [47530002483](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47530002483) had 26/27 pass, repeated startup failing after valid surface/VD with zero arrivals. The new bounded trace shows at least two symptom classes; it does **not** prove whether they share a root cause. Test assertions, orientation coverage and required workflow gating remain intact. No arbitrary delay, permission bypass, token reuse, or speculative claim was added.

## 6. Visual audit

The reference is `/tmp/arena-coding-uploads/Screenshot_20261205_121219_Google.jpg`: dark charcoal raised rounded panels, recessed black option wells, rounded active pills and navigation, and restrained top lighting. Existing source uses 11dp dark card extrusion, broad shape-masked inner shoulders, clipped vertical/radial/edge face lighting, and distinct recessed shadows. Those are implementation facts—not proof of a convex 3D match or physically correct surface geometry. The present Appearance page also has inspector controls and page structure that cannot be assumed to match the reference layout.

CI produced `scene-studio-screenshots` (Robolectric production composables with fixtures) and `emulator-screenshots-release` (running app launch) in run 47538185441. An authenticated `gh run download` attempt for the latter failed at artifact storage; earlier screenshot-artifact download also failed. GitHub API artifact metadata and CI annotations were accessible but do not contain inspectable pixels. No image was fabricated, committed or substituted. **Actual visual acceptance is BLOCKED**, including comparisons of curvature, full-face inflation, perimeter, highlights, finish, spacing, typography, navigation and screen consistency. Running-app portrait/landscape captures in dark Clay + Soft Matte and in-stream frame-time measurement are still necessary.

## 7. Test and CI matrix

| Test/job | Purpose | Result / evidence | Outstanding |
|---|---|---|---|
| `git diff --check` | patch whitespace | PASS locally | Not Android compilation |
| Focused pure JVM ASI suite | coordinator, raw samples, sibling isolation, session copy, stale evidence, bitrate acknowledgement | 46/46 passed, `AsiCoordinatorTest`, AW, `SustainableAbrPolicyTest`, journal and related tests | No Android resources or receiver |
| `scripts/test_performance_thermal.py` | capture/workload/pacing and thermal policy rules | 120/120 passed | No real performance measurement |
| `PhaseNStructureTest` JVM harness | full service watchdog and other structural contracts | 14/14 passed after migration-aware assertions | Source contracts are not runtime integration |
| All 27 `scripts/test_*.py` | relevant source, security, UX and verification contracts | All passed locally before final structural-test-only edit; two wiring scripts repeated and passed after it | Some are structural checks, not device behavior |
| CI [47537647939](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47537647939), `7583fd4` | first consolidated migration candidate | **FAILED**, 5m04s: 2,913 Android unit tests, one stale `PhaseNStructureTest` call-site assertion. Lint, APK and emulator skipped | Underlying test contract migrated and strengthened; targeted 14/14 passed before next run |
| CI [47538185441](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47538185441), `61c7926` | consolidated follow-up after above correction | **FAILED**, 20m40s. Release unit tests, lint, debug probe compilation, signing, packaging passed. Required emulator job failed | 23/27 instrumentation tests passed; four failures described above. `scene-verification` intentionally skipped because this was a release dispatch, not verify-only. No nonblocking failure disguised as green |
| Emulator install/launch, same run | signed release candidate install and launch | PASS, process alive after 10 seconds | Not real stream or device acceptance |
| Emulator GPU/compositor tests, same run | synthetic pixels, scene and resize | Several passed, including resize and compositor tests; aggregate instrumentation failed | Projection tests fail; no end-to-end receiver |
| Physical device / BGMI / live endpoint | sustainability, thermal, frame times, A/V, multi-output | NOT RUN | Device and controlled receiver required |

Two CI executions were triggered for this directive: the original consolidated candidate and one following a locally verified test-contract correction. No unchanged-revision retry. Previous runs are historical, not evidence that this revision passed. Older run 47527946709's green aggregate masked three emulator failures because that job was then nonblocking; current workflow gates it.

## 8. Performance and reliability measurements

For the final candidate: real gameplay FPS/frame-time distribution, encoded bitrate/FPS during live streaming, dropped frames, memory, CPU/GPU utilization, actual thermal/headroom, battery energy, per-destination network/queue behavior, receiver A/V drift, recovery timing and sustained-operation duration are **unavailable**. The emulator install proves only installation/launch; the synthetic pixel tests do not measure BGMI or broadcast performance. Tests use synthetic inputs, not actual performance measurements. There is no basis for a claim of a performance improvement, lag-free streaming, sustained 1440p60 or a verified receiver.

## 9. Security, concurrency and lifecycle review

- Projection consent remains system-owned, with a fresh grant; cancellation and zero-frame scenarios remain a critical unresolved startup risk. A valid surface or VirtualDisplay does not prove frames arrive.
- `CaptureOwnerGate` tickets and session coordinator replacement reduce stale ownership; asynchronous commands can still become stale between decision and actuator. A definitive solution needs generation/sequence checks on the owner thread, particularly during teardown/recovery.
- Codec/surface/EGL resource cleanup and independent transport generation gates are present, but repeated failures and physical-device context loss require investigation. No leak-free claim can be made.
- Foreground service and permission restrictions are Android-version-sensitive; test authorization, revocation and background transitions on supported devices. Do not bypass user consent.
- Shared AAC and common time base help avoid divergent clocks; no receiver verification proves sync or restart safety. Recreating codecs or resolutions without a transition protocol risks discontinuity.
- Diagnostics journal is bounded and excludes endpoints/group labels; screenshots and recordings can contain sensitive content and must stay in controlled artifacts/user exports. No private diagnostic captures were committed.
- `DeviceVitals` CPU tick fallback noted above can yield a misleading estimate on sysconf failure. The complete device model also lacks robust memory/GPU availability classification.

## 10. Prioritized remaining work and closure evidence

1. **Critical lifecycle:** reproduce cancellation and no-arrival independently with emulator logs, platform lifecycle and producer callbacks; establish actual causes before changes. Repeat unchanged strong portrait/landscape, resize and stop/start tests; validate projection revocation/background on devices.
2. **Critical ASI architecture:** finish a coherent timestamped observation cycle, explicit priority and session/command epochs at the actuator, result lifecycle, capture/audio/recovery ownership and regression tests. Demonstrate no competing automatic control and no stale actuator execution.
3. **Functional Smart Auto:** implement device/network/thermal preflight, explicit advertised/measured/unknown confidence, runtime bottleneck diagnosis, mode/manual precedence and visible explanations. Prove choices via production integration tests, not a recommendation-only model.
4. **Streaming actuation:** define safe codec-specific configuration changes, acknowledgements/readback and observed-output verification. For live resolution, prove codec recreation, keyframes, timestamps, shared AAC and receivers, or clearly refuse live changes.
5. **Multi-destination/performance:** collect real per-output pressure and meaningful evidence without treating bytes as spare capacity; test compatible/incompatible encoder groups, throttled secondary isolation, bounded queues, recovery and quality trade-offs.
6. **UI:** obtain actual exact-candidate portrait/landscape app captures; compare with reference and correct geometry, wells, typography, spacing and all component states. Verify style persistence, accessibility and live-stream GPU/frame-time impact.
7. **Automated verification:** restore 27/27 required instrumentation, run Android integration and accessibility tests, obtain artifacts via an authorized reachable channel; do not bypass gating. Investigate CPU sysconf fallback and unknown sensor cases.
8. **Physical-only acceptance:** execute the full S25 Ultra/BGMI programme in `docs/ASI-implementation-status.md`: baseline/gameplay frame times; preflight; one-hour or longer broadcast; thermal, energy and memory; receiver A/V and keyframes; congestion/recovery and multiple destinations; orientation/revocation and repeated start/stop. Record exact APK hash, environment, raw measurements and failures.
