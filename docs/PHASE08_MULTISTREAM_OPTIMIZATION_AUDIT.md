# Phase 08 — Multistream Workload Optimization: source audit (C1)

**Status:** two passes at this branch. Pass 1 (earlier commit) added the pure
components (`ActiveWorkloadSummary`, `AdmissionDecision`) as JVM-verified pure
components. Pass 2 (this mission) fixes admission defects, adds the
pre-start admission path, the workload publication path, ASI's explanation
against the aggregate, and the concurrency reservation — all pure/JVM
verified; no device, no capture session, no APK build. Every line below was
read in this checkout; no performance claim is made for real hardware. Claims
labelled "existing" are verified in source; claims labelled "new" are source
-new and JVM-verified; anything not labelled is **NOT VERIFIED**.

> **Current wiring state (this commit):** the three startup-admission call
> sites in `RtmpBroadcastService` (classic) and `DualOutputEngine` now pass
> an honest `SessionAdmission.CapacityContext(maxDestinations = 8)` (the only
> bound the caller actually knows); every other axis stays null/UNKNOWN
> rather than fabricated. The live-join paths (`startSecondaryIfConfigured`,
> `startExtrasIfConfigured`) now take an identity-fenced in-flight reservation
> from `JoinReservationRegistry` (held across the join, revalidated before the
> commit, released on success/failure/cancel/rollback/removal/shutdown). The
> harness compiles and passes **769 tests, 0 failures**; Android is **NOT
> compiled** here — every service-path claim below that is NOT explicitly
> marked JVM-verified remains **NOT VERIFIED**.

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
| Tests/benchmarks | JVM harness (769 tests) + production-path benchmark (tools/phase08-benchmark, 15 scenarios) | new |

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

## 3. Implementation approach (two passes)

**Pass 1 — pure components (JVM-verified):**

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

**Pass 3 — production-integration wiring, duplicate-id refusal, live-join gates,
integration tests, benchmark extension (JVM-verified; Android still NOT compiled):**

- **Duplicate destination ids refuse admission** before any validation/accounting:
  `SessionAdmission.evaluate` groups by id and refuses any duplicated id with
  `UNSUPPORTED`, naming the duplicated ids and emitting no aggregate projection
  (no encoder is ever allocated for a session that starts twice with the same id).
- **Pre-start admission runs in both production start paths** before any allocation:
  - Dual path (`startDualIfPlanned`): before `ReferenceScenes.beginProgrammes` /
    `composition` / engine / EGL / codec / transport construction — refused sessions
    never allocate anything. The engine's own admission remains the authoritative
    fence; this is the visible, user-facing gate.
  - Classic shared-encoder path (`startBroadcast`): before `MultiRtmpStream(`
    construction — the session is refused (`stopBroadcast(UNABLE_TO_START_PREFIX,
    armStopLatch = false)`) before any encoder/EGL/transport allocation is built.
- **Live-join admission** before every output commits to the running encoder:
  - Secondary output (`startSecondaryIfConfigured`): re-derives the batch
    (primary + secondary) and re-evaluates admission; a refused secondary fails
    loudly without touching the healthy primary.
  - Extra outputs (`startExtrasIfConfigured`): the batch is rebuilt from the live
    `extraSlots` + the candidate extra (primary + secondary + live extras + candidate)
    on every join; a refused extra fails loudly without touching the healthy
    siblings. Refused extra slots never register a slot/socket.
- **Reservation semantics wired** through two identity-fenced components:
  - `DualOutputEngine.start()` holds the existing `SessionStartGate` reservation
    across `startLocked` and releases it in a `finally` — success, refusal,
    abort, or exception all release exactly once; a double-release is rejected
    by identity fence.
  - The live-join paths hold an in-flight reservation in `JoinReservationRegistry`
    (identity-fenced by sessionId + configGeneration; duplicate-id refusal;
    bounded by maxDestinations; revalidated before the commit; released on
    success/failure/cancel/rollback/removal/shutdown; foreign or double release
    is refused). Teardown releases all reservations.
- **`ActiveWorkloadSummary` churn-proofing**: `summarize()` keeps one
  `activeById` map and one measured filter pass — O(destinations), no repeated
  `firstOrNull` scans, no nested searches in the join/leave/recalc paths.
- **`WorkloadAggregate.fromLive` uplink honesty**: `aggregateUplinkKbps` now
  reports the same per-destination video-bitrate semantics the configured path
  uses (Σ members × representative video bitrate). The FULL per-destination demand
  (video + audio + overhead + margin) is still reported in
  `Summary.upload` (`ActiveWorkloadSummary.UploadDemand`), so callers see the
  whole network requirement without the aggregate conflating the two.
- **Internal visibility fix**: `WorkloadAggregate` is now `internal`
  (like `ActiveWorkloadSummary`) — a public object exposing the internal
  `ActiveWorkloadSummary.Summary`/`UploadDemand` types is a compile error, not
  a styling concern. `PipelineRecording` (diagnostics) is now `internal` too,
  for the same reason. No behavior change; no API surface is re-published.
- **20-scenario integration suite** (`ProductionIntegrationTest`) drives the REAL
  integration boundary: `SessionAdmission.evaluate` (pre-start), `SessionStartGate`
  (concurrency/release), `ActiveWorkloadSummary.summarize` +
  `WorkloadSummaryBuilder.entries` (live aggregate, fenced), `AdmissionDecision.evaluate`
  (live join) — first start, second compatible start, incompatible start, concurrent
  starts, slow-vs-healthy, startup failure, live join, live removal, failed-join
  rollback, stale generation/measurement rejection, thermal/memory admission,
  unknown-capacity refusal, reservation release after every failure path, shutdown
  with outstanding reservation — plus a duplicate-id refusal test.
- **Benchmark** extended to 15 scenarios: adds live-join-revalidation (fresh-measured
  aggregate + incremental projection + new-encoder requirement), duplicate-id-admission,
  and concurrent-reservation (the `JoinReservationRegistry` bound holds under 8 racers;
  identity-fence; double-release rejected; release-all clears; retry after release).

**Pass 2 — defect fixes, production wiring and publication (JVM-verified):**

- **Group-join-aware workload.** `ActiveWorkloadSummary.incrementalEncoderPixelsPerSecond`
  resolves against the exact `EncoderGroupPlan.Key` the engine uses: a proposed
  profile joining an existing compatible group adds **0** encoder pixels, not a
  second copy of the group cost. A null measurement never costs 0: unmeasured
  groups project their configured pixel rate conservatively, and are flagged.
- **Evidence identity and invalidation.** Every measurement carries the exact
  destination id + config key + encoder generation + timestamp + evidence window;
  entries from retired generations, stale timestamps, mismatched config keys,
  or old profiles are rejected and never reported as fresh. `Session` keeps one
  entry per destination (bounded storage, never per-event).
- **Safety states and honest defaults.** `Capacity.safety` is `SAFE / CONSTRAINED /
  UNSAFE / UNKNOWN`; UNKNOWN and CONSTRAINED never produce `ADMITTED_VERIFIED`;
  UNSAFE refuses before any encoder accounting. Thermal/memory safety is a
  separate axis from encoder capability, never inferred from it.
- **Resource-aware alternatives.** `AdmissionDecision` identifies the limiting
  resource (encoder pixels / group count / upload / thermal-memory / unknown)
  and re-evaluates each suggested alternative through the same full admission
  path. An alternative is only offered when it actually fits the constraint it
  claims to solve. Suggestions are bounded (≤2 candidates, first fit wins) and
  deterministic.
- **Full upload demand everywhere.** `WorkloadAggregate`/`ActiveWorkloadSummary`
  count video + audio bitrate + 10% protocol overhead + 25% policy margin per
  destination; each destination charges its own network even in a shared-encoder
  session; benchmark scenario 9 verifies this.
- **Pre-start admission** (`SessionAdmission`) runs at the destination-start path
  before EGL/codec/transport allocation: profile validation (UNSUPPORTED),
  thermal/memory UNSAFE refusal, and a group-join-aware conservative batch
  projection that can never claim verified (no runtime evidence exists pre-start).
  Session-level `SessionStartGate` reservation prevents two concurrent session
  starts from over-allocating (identity-fenced token; released exactly once per
  attempt on every exit path).
- **Live aggregate publication.** `DualOutputEngine.workloadSummary()` builds
  `ActiveWorkloadSummary.Summary` from runtime objects only (pipeline lifecycle,
  encoder generations, measured FPS, exact measured window timestamps from the
  ASI sweep) — never saved profiles alone — and the status/publish path prefers
  it over the configured-only fallback. Entries without real evidence stay
  UNKNOWN, never fabricated healthy. ASI explanations cite the aggregate.
- **Churn-proofing.** Publication is bounded (one summary per status publish,
  O(destinations)) and off the GL thread; the render owner only appends one
  entry per sweep (O(1), 2 s interval).
- Deterministic **behavioral tests** for the new components (SessionAdmission,
  WorkloadSummaryBuilder, SessionStartGate, ProductionStartupConcurrencyTest —
  769 tests, 0 failures) plus the existing group/isolation/transaction tests.
- Deterministic **benchmark harness** (`tools/phase08-benchmark/`) measuring the
  pre-start admission scenario; results written to
  `docs/PHASE08_MULTISTREAM_BENCHMARK.md` with source and limitations labelled.
- All device-side checks stay **NOT VERIFIED** (`docs/PHASE08_DEVICE_TEST_PLAN.md`).

## 4. Honesty limits of this pass (what is NOT done)

- **Android compilation is still NOT done**: the Android toolchain (Gradle, SDK,
  AGP) is unavailable. The service-side wiring (`SessionAdmission` gates in
  `startBroadcast`/`startDualIfPlanned`, live-join gates in `startSecondaryIfConfigured`/
  `startExtrasIfConfigured`, `classicPlannedProfile` lifecycle) uses the same pure
  components and signatures the harness verifies, and its syntax is parser-checked,
  but it has **not** been compiled against Android or run on a device. Service
  behavioral evidence (join admission verdict on a live session, refused-extra
  behavior, pre-start refusal in a real engine session) remains NOT VERIFIED.
- **Live measurement paths are not proven on device**: `DualOutputEngine.workloadSummary()`
  builds the aggregate from whatever runtime state it can see; where a joined-group
  measured window or the joined-encoder identity is not yet observed on device,
  entries degrade to configured-only / UNKNOWN by design — they are never
  fabricated as healthy. The publication path consumes the Summary as-is and does
  not claim anything the engine has not measured.
- AsiCoordinator/Smart Auto integration is covered by the pre-existing pure
  ASI arbitration tests, now registered in the JVM harness (`AsiWorkloadIntegrationTest`) — including
  the "healthy sibling is not step-down when the other group is degraded" contract.
- No APK, no device, no emulator: every device-side pass condition is NOT VERIFIED.
