# Thermal Control Integration & Performance Architecture (Classic + Dual)

**Status:** `SOURCE VERIFIED` for decision-to-actuator wiring; **actual encoded-FPS and temperature reduction `DEVICE PENDING`** (no physical device, receiver, or thermal-chamber measurement).

Preserved commits: `cb80945` (consent review expiry + thermal admission) and `43e0551` (coherent `StreamBase.setRuntimeEncodedFpsCap` encoder actuator).

## 1. Single policy ownership (no competing thermal controllers)

| Component | Responsibility | Owns threads/resources? |
| --- | --- | --- |
| `ThermalWorkloadMonitor` | Session-scoped singleton observer: `PowerManager.currentThermalStatus` (2 s heartbeat + listener), `getThermalHeadroom(10)` (10 s cadence, API 30+), battery temp/proxy, CPU estimate, memory, power-save, `asi`, `encodedCaps`, `forceRenderState`, `smartAutoDecision`. `beginSession`/`retireSession` fence all published values. | No new thread; uses the existing 2 s service heartbeat. |
| `AsiCoordinator` | **Single authoritative workload arbitrator** for both architectures. Owns `EncodedWorkloadGovernor` (encoded FPS admission), `PerOutputThermalPolicy` (speculative slots), `ThermalWorkloadPolicy` (preview budget), session/plan sequence fencing (`executeWorkload`, `executeSharedForceRender`, `retire`), recovery/assessment gates. | No codecs, threads, or Android resources. |
| `EncodedWorkloadGovernor` | Encoded-FPS admission decisions from fresh OS status, fresh headroom, and per-group backpressure: sustained ≥10 s severe → `max(15, requested/2)` (60→30, 30→15); critical OS ≥4 → 15; recovery one +15 step per 120 s stable cool window; forecast never escalates to CRITICAL. | Pure Kotlin. |
| `ThermalAdaptivePolicy` | **Advisory rung ladder** composed via `RuntimeAdaptationCoordinator` (`thermalPolicy.update`), not a second controller. Sets preview/effects/optional-work rungs and a conservative encoded advisory cap (WARNING/CONSTRAINED 30, CRITICAL 15, stale 20). Its advisory is min-clamped onto published caps by `ThermalWorkloadMonitor.effectiveEncodedCap`. | Pure Kotlin. |
| `RuntimeAdaptationCoordinator` | One structured Smart Auto decision (`RuntimePerformanceEvidence.Snapshot` → `ThermalAdaptivePolicy` + `MemoryPressurePolicy` + `CpuGpuPressurePolicy`), with 30 s change cooldown and 20 s min observation; emergency bypasses cooldown. | Pure Kotlin. |
| `PerOutputThermalPolicy` | Bounded speculative-work slots (2→1) for backpressured/heaviest group under sustained device pressure; never retunes encoded quality directly. | Pure Kotlin. |
| `RuntimePerformanceEvidence` | Honest evidence composition: freshness/staleness, session fence, neutral-UNKNOWN battery guard, real vs proxy labels. Never claims SoC temperature or receiver FPS. | Pure Kotlin. |
| `ThermalWorkloadPolicy` | Monotonic local preview budget + `startRefusal` for critical OS status at startup. Explicitly "preview policy only; encoded safety status reported separately". | Pure Kotlin. |

`ThermalAdaptivePolicy` **has a production caller** (`RuntimeAdaptationCoordinator` via `ThermalWorkloadMonitor.applySmartAuto`), so it was retained and documented rather than removed. No competing independent thermal loop exists; no polling thread was added.

## 2. Classic production call chain (verified)

```
RtmpBroadcastService.sessionHeartbeat (2 s)
  → ThermalWorkloadMonitor.sample() [currentThermalStatus, getThermalHeadroom(10), vitals]
  → asi.evaluateThermal / RuntimeAdaptationCoordinator.smartAuto (advisory)
  → ReferenceSceneSource.Session.tick (2 s budget)
      → asi.evaluateWorkload("shared", real capture/encoder/backpressure evidence)
          → EncodedWorkloadGovernor.update() [status, headroom, backpressure]
      → asi.executeWorkload() [session/sequence/freshness fence + rollback]
      → ThermalWorkloadMonitor.effectiveEncodedCap(commandedFps)  [advisory clamp]
      → OutputPacingActuation.apply(OutputFrameClock, effectivePlan)  [source submission]
      → ThermalWorkloadMonitor.publishEncodedCaps(sessionId, [appliedFps])
  → RtmpBroadcastService T04
      → asi.executeSharedForceRender(sessionId, admittedCap, appliedForceRenderFps)
      → MultiRtmpStream.setRuntimeEncodedFpsCap(admittedCap)
      → StreamBase.setRuntimeEncodedFpsCap()
          → VideoEncoder.setForceFps / videoEncoderRecord.setForceFps
          → GlStreamInterface.forceFpsLimit / setForceRender
          → FpsLimiter gates getInputFrame() → MediaCodec input → encoded output
      → RTMP destinations (primary / secondary / extra via MultiRtmpStream)
```

**Coherence correction in this milestone:** previously `ReferenceSceneSource` drove its source `OutputFrameClock` at the un-clamped ASI `commandedFps` while `ThermalWorkloadMonitor.publishEncodedCaps` min-clamped the published cap by the Smart Auto advisory. When advisory was tighter (e.g. WARNING 30 while ASI planned 60), GL rendered frames that `VideoEncoder.fpsLimiter` immediately dropped. Both sides now use `effectiveEncodedCap`, so source submission and encoder input limiter agree; T04 also publishes the actual clamped return value of `setRuntimeEncodedFpsCap` instead of assuming the requested cap.

Session/retirement fencing: `beginSession` creates a fresh `AsiCoordinator` and clears `encodedCaps`; `executeWorkload`/`executeSharedForceRender` reject retired sessions, stale sequences and >15 s old plans; `ForceRenderRetryPolicy` bounds failed setter attempts (3 attempts, 5 s spacing); `reportSharedForceRender(returned=false)` blocks optimistic recovery. **Encoder-generation safety:** `setRuntimeEncodedFpsCap` clamps to the live prepared `videoEncoder.fps`; `EncodedCaps` carries `sessionId` (not a separate encoderGeneration field), so cap-to-generation correlation remains diagnostic-only and is never claimed as codec readback.

## 3. Dual production call chain (verified)

```
DualOutputEngine.renderOwner (2 s budget + presentation loop)
  → asi.evaluateWorkload(per-group WorkloadSample)
      → EncodedWorkloadGovernor.update() per group
      → PerOutputThermalPolicy.update() per group
  → asi.executeWorkload() [validate / rollback / session fence]
  → OutputPacingActuation.applyBatch(OutputFrameClock + OutputFrameMailbox)
  → ThermalWorkloadMonitor.publishEncodedCaps(sessionId, commandedFps per group)
  → OutputPipeline / MediaCodec surface → acceptEncoded() frameCount
      → OutputPipeline.measuredFps() [actual encoded output frames, generation-fenced]
```

- Encoder groups with shared members (`sharesNetworkEncoder = true`) are arbitrated as **one** group, so members cannot receive conflicting caps.
- A slow destination's backpressure is observed on that sample only; healthy independent siblings retain requested FPS and 2 mailboxes (source-verified; physical proof `DEVICE PENDING`).
- `OutputPacingActuation` validates/rolls back in-memory clocks and mailboxes only; `OutputPipeline.measuredFps()` separately measures actual encoded output (MediaCodec output-buffer count), and `RuntimeWorkloadEvidence` reports `UNKNOWN` until that evidence exists. Requested FPS, applied pacing cap, measured encoded FPS and receiver FPS are never conflated (`PipelineRecording.receiverPlaybackFps = NULL`).

## 4. Signal coverage (Phase 4)

| Signal | Reaches encoded workload decision? | Freshness / handling |
| --- | --- | --- |
| `PowerManager.currentThermalStatus` (API 29+) | **Yes** — governor + ASI risk + advisory + emergency stop (status ≥5) + startup refusal (4..6) | Fresh 2 s heartbeat + listener; `age <= 15_000`; UNKNOWN when null. |
| `getThermalHeadroom(10)` (API 30+) | **Yes** — governor pressure ≥0.9, critical-prevention, recovery <0.7 | Sampled ≤10 s; `freshThermalHeadroom` ≤15 s finite ≥0; stale null never fabricates pressure or recovery. |
| Battery temperature | **Yes (battery proxy, NOT SoC/CPU)** — ASI `thermalRisk` ≥450 CAUTION / ≥480 CRITICAL; `SessionAdmission` ≥430 CONSTRAINED / ≥480 UNSAFE | 10 s vitals cadence, `age <= 15_000`; neutral UNKNOWN guard in `RuntimePerformanceEvidence`. Threshold provenance: engineering assumptions, **not** device-calibrated. |
| CPU estimate (`/proc/self/stat`) | **Advisory / diagnostics** — `CpuGpuPressurePolicy` advisory, evidence snapshot; not a direct governor input | 10 s cadence; tagged approximate. |
| Available memory / `lowMemory` | **Advisory / diagnostics** — `MemoryPressurePolicy`, `SessionAdmission`, preview budget; not a direct governor input | 10 s cadence; missing never means healthy. |
| Power-save mode | **Advisory / diagnostics** — `RuntimeAdaptationCoordinator` optional-work reduction, `SessionAdmission` CONSTRAINED, recovery blocked | 10 s cadence; truthy only when read successfully. |
| Actual encoded FPS | **Yes (feedback)** — `EncoderCadenceTracker`, `RuntimeWorkloadEvidence`, `OutputPipeline.measuredFps()`, step-down gate | Generation- and config-key-fenced real windows; `UNKNOWN` when stale. |
| Frame backlog / backpressure | **Yes** — governor `Signal.backpressured`, `PerOutputThermalPolicy`, bounded mailboxes/counters | Per group/slot; slow destination isolated from healthy siblings. |

Hysteresis/cooldown: 10 s sustained pressure, 30 s rung cooldown, 120 s cool evidence for recovery, 15 s plan freshness, 5 s setter retry spacing, OS critical bypasses cooldown and emergency-stops the session. No aggressive 60↔30 oscillation is permitted by policy; physical confirmation is `DEVICE PENDING`.

## 5. GPU / CPU hot-path audit (Phase 5)

Inspected: `ReferenceSceneSource.Session.tick`, `DirectSceneGlRenderer`, `OutputFrameClock`, `OutputFrameMailbox`, `DualOutputEngine.renderLoop`, `DestinationSceneGlRenderer`, `NativeScenePreview`, `OutputPipeline`, `AudioDestinationFanout`/`AudioPcmIngressFence`, `RtmpClient`/`BaseSender`, `IsolatedEncoderSurface`.

Confirmed sound (no speculative rewrite):
- Direct GPU/SurfaceTexture architecture preserved; no `ImageReader`-to-bitmap or CPU bitmap capture shortcuts.
- Static scene-source walk cached by `continuousScene`/`continuousRevision`; transitions bypass the cache only when active.
- `OutputFrameClock` phase-preserving wakeups (`nextWakeDelayMs`), no catch-up bursts; `OutputFrameMailbox` fixed leases (capacity ≤3), no unbounded queue growth; `DualOutputEngine` reuses `duePipelines`/`activePipelines` and per-output clocks.
- `NativeScenePreview.draw` returns before any GL work when `frameClock.take(..., ThermalWorkloadMonitor.previewFps)` or `sceneEffectsAllowed` denies a draw.

Confirmed avoidable work and corrected: classic source clock vs advisory encoder cap mismatch (above), plus truthful reporting of the clamped setter result. Remaining hot-path tuning should be driven by physical profiling, not source speculation.

## 6. Bounded session-scoped diagnostics (Phase 6)

`PipelineRecording` sample JSON now exports: `thermalStatus`, `thermalMonitorObservationAgeMs`, `thermalHeadroom`, `thermalHeadroomForecastSeconds=10`, `thermalHeadroomSampleAgeMs`, `batteryTempProxyDeciC` + `batteryTempProxySampleAgeMs` + explicit `"battery temperature proxy, not SoC/CPU temperature"` note, `cpuPercentEstimate`, `powerSaveMode`, `systemLowMemory`, `memorySampleAgeMs`, `thermalPolicyLevel`, `thermalPolicyAction`, `encodedCapSessionId`, `encoderGroupAdmissionFpsCaps`, `encodedWorkloadDecisions`, `sharedForceRender` (`requestedFps`, `appliedFps=NULL` unknown codec readback, `lastSetterFps`, `result`), `encodedCapActuatorState`, `localMonitorBudgetFps`, per-group requested/recommended/commanded FPS, `receiverPlaybackFps=NULL`, and measured workload bitrate/FPS. No private identifiers, stream keys, OAuth tokens, or raw RTMP credentials are included.
