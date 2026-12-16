# Phase 08 — Multistream Workload Optimization: source audit (C1)

**Status:** audit/implementation pass at commit. No device, no capture session,
no APK build was executed. Every line below was read in this checkout; no
performance claim is made for real hardware. Claims labelled "existing" are
verified in source; claims labelled "gap" were checked and found missing.

## 1. Decision map (where the workload actually lives)

| Dimension | Component | State |
|---|---|---|
| Single capture | `DualOutputEngine` (one `MediaProjection`/`VirtualDisplay`, one `SurfaceTexture`, one OES texture) | existing, shared-capture |
| Per-pipeline codec | `OutputPipeline` — one `MediaCodec`, one drain thread, one transport generation chain per member pipeline | existing |
| Encoder-group ownership | `EncoderGroupPlan.groups()` → `DualOutputEngine` (`encodeGroups`, `groupFor`, `groupAlive`) | existing |
| Shared codec (group) vs independent | `OutputPipeline.encoderParent` (shared-encoder mode; `currentWidth/Fps/Generation` delegate to parent) | existing, group-sharing only for exact-compatible profiles |
| Shared GPU frame production | one `texture.updateTexImage()` per captured frame → per-pipeline `drawPipeline()` → one `submit()` each; `outputClocks` per pipeline; `continuousSceneIds` cached on `programmeRevision`/topology | existing, one latch per frame |
| GL texture handoff | `oesTextureId = sharedTextureId`, `producerTransform` shared, never re-captured per output | existing |
| Codec init/replacement | startup admission (`EncoderWorkloadReader.evaluate` over `encodeGroups`) + `MediaGraphTransaction` (video profile/bitrate/pacing/audio) + `EncoderRecoveryController` (pending plan, attempt budget) | existing |
| Timestamps | one session epoch (`sessionEpochNs`), monotonic presentation (`SessionMediaClock.videoPresentationNs`), per-frame pts shared across outputs | existing |
| Audio fanout/sync | one shared AAC encoder, `AudioDestinationFanout.deliver` per access unit, `SharedCodecSocketLineage`, `SharedAudioEvidence` | existing |
| Per-destination transport | independent `RtmpClient` generations per pipeline, `TransportListener` per generation, `onMediaSent` LIVE proof, `OutputAggregate` per-output state | existing |
| Media-graph transactions | `MediaGraphTransaction` (session + group + capture + member-generation fences; `SWITCHED_AWAITING_DOWNSTREAM` → `COMMITTED_DOWNSTREAM_VERIFIED` only after post-switch codec output + every non-terminal destination's current-generation media lineage observed within bounded window; ROLLBACK_UNVERIFIED on failure; retire() rolls back pending group) | existing |
| Recovery | `AsiCoordinator` (grouped workload decisions, recovery hysteresis, FPS recovery trials, capture/audio/network evidence) + `EncoderRecoveryController` (bounded attempts) + `CaptureResizeRecovery` | existing |
| ASI / thermal | `ThermalWorkloadPolicy` (thermal refusal), `ThermalWorkloadMonitor` (published caps), `EncodedWorkloadGovernor`, `PerOutputThermalPolicy` | existing |
| Capture lifecycle | `CaptureConsumerFence`, `CaptureFreshnessDeadline`, `CaptureFrameHealth`, `CaptureResizeRecovery`, `CaptureSizeMailbox`, `CaptureOwnership` | existing |
| Preview scheduling | `NativeScenePreviewRegistry` + shared texture, preview cap from `PreviewCpuPressure` (60 → 30 fps under sustained CPU pressure), `PreviewPublicationPolicy` | existing |
| Tests/benchmarks | JVM harness (659 tests) + structural wiring scripts; **no benchmark suite for production paths** | gap |

## 2. What change the Phase 08 correction actually improves

The architecture already implements the Phase 02 quarantine/EGL teardown,
generation-fenced retirement, shared capture, exact-compatibility grouping,
fenced membership, isolated transports, and real-evidence transactions.
The genuinely missing pieces are **measurement-aware accounting**, an
**explainable admission decision**, and a **deterministic benchmark**:

1. **Aggregate workload accounting is configured-only.**
   `WorkloadAggregate` computes pixel rates/uplink from the saved profiles —
   it never sees the actual active workload (what is really encoding right
   now), never distinguishes measured from unmeasured, and never recalculates
   on join/leave/profile-change/recovery. A degraded or unmeasured destination
   is currently indistinguishable from a healthy one.
2. **No session-level admission decision.**
   `EncoderWorkloadAdmission` answers one startup question ("can this batch of
   encoders be assigned?"). There is no pure component that, given the
   *existing* workload and a *proposed* destination, returns an honest
   verdict (`ADMITTED_VERIFIED` / `ADMITTED_UNVERIFIED` /
   `CONSERVATIVE_ALTERNATIVE` / `UNSUPPORTED` / `TEMPORARILY_REFUSED`) with a
   reason that never promises quality from an advertisement.
3. **No benchmark suite over the production paths.**
   Tests cover pure semantics, not throughput/allocation/isolation behavior
   on the realistic 1/2/incompatible/multiple-group/resolution+FPS/slow-dest/
   reconnect/replacement scenarios.

## 3. Implementation approach (this mission)

- New pure JVM component **`ActiveWorkloadSummary`** (`capture/ActiveWorkloadSummary.kt`):
  configured cost + actual per-destination activity (measured FPS, local state),
  recalculates on topology/profile/recovery change via `Session`, degrades to a
  null measured total (honest UNKNOWN) when any group is unmeasured, bounded to
  a single pass over the destination list — never on the render owner, never
  probing hardware.
- New pure JVM component **`AdmissionDecision`** (`capture/AdmissionDecision.kt`):
  given existing workload + a proposed destination profile, returns a reasoned
  verdict (`ADMITTED_VERIFIED` / `ADMITTED_UNVERIFIED` / `CONSERVATIVE_ALTERNATIVE`
  / `TEMPORARILY_REFUSED` / `UNSUPPORTED`); never silently lowers saved profiles;
  never promises quality from advertisement; the conservative alternative is a
  suggestion the caller adopts explicitly.
- Deterministic **behavioral tests** for both (9 ActiveWorkloadSummary,
  10/11 AdmissionDecision tests) plus Phase 08 isolation tests through the pure
  mailbox/fan-out primitives, and the pre-existing group-isolation/transaction
  tests now registered in the JVM harness (690 tests, 0 failures).
- Deterministic **benchmark harness** (`tools/phase08-benchmark/`) measuring the
  production-path scenarios through real pure components; results written to
  `docs/PHASE08_MULTISTREAM_BENCHMARK.md` with source and limitations labelled.
- All device-side checks stay **NOT VERIFIED** (`docs/PHASE08_DEVICE_TEST_PLAN.md`).

## 4. Honesty limits of this pass (what is NOT done)

- **Service wiring is NOT done**: `ActiveWorkloadSummary` and `AdmissionDecision`
  are tested pure components in the JVM harness. The Android glue
  (`RtmpBroadcastService` diagnostics, live-destination join) that would call
  them is NOT modified or compiled here — the Android toolchain is unavailable,
  and wiring uncompilable glue would be unverifiable. The two objects are ready
  to be called from service code; that call site is a documented follow-up.
- AsiCoordinator/Smart Auto integration is covered by the pre-existing pure
  ASI arbitration tests, now registered in the JVM harness (`AsiWorkloadIntegrationTest`) — including
  the "healthy sibling is not step-down when the other group is degraded" contract.
- No APK, no device, no emulator: every device-side pass condition is NOT VERIFIED.
