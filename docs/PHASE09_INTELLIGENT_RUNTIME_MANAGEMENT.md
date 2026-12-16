# Phase 09 — Intelligent Runtime Management (unified evidence, adaptation, arbitration, transactional recovery)

**Status: JVM implementation + tests, no Android build, no device validation.** This document records
what Phase 09 adds on top of the existing Phase 07/08 machinery, what was verified, and what remains
honestly unverified. All code below is pure Kotlin, session-fenced and bounded — no OS access, no GPU
telemetry claims, no Bitmap/CPU frame-copy, no parallel engine.

## What was built (new, not duplicating)

### Unified runtime evidence (`RuntimePerformanceEvidence.kt`)
One bounded, session-fenced as-of snapshot covering: device (thermal status/headroom/CPU/memory/battery
+ derived severity), streaming (measured/target FPS, backpressure, freshness), network (throughput kbps,
pressure, staleness), audio (as-of state, unstaleness), preview (limited flag, FPS cap), multistream
(fresh healthy count, unmeasured count, reservation held, configured/measured px/s), transaction
(in-flight, rollout state).

- `sessionStale` demotes the whole snapshot to UNKNOWN + reason (fence; UNKNOWN never published healthy).
- Non-monotonic timestamps demote the corresponding domain to UNKNOWN.
- Out-of-range or stale per-domain readings demote that domain only — neighbouring domains are not
  fabricated healthy.
- GPU is never claimed: there is no direct GPU telemetry on the supported Android API surface.

### Thermal adaptation (`ThermalAdaptivePolicy.kt`)
Four-level ladder NORMAL / WARNING / CONSTRAINED / CRITICAL:
- sustained-trend detection (10 s) — a single warning sample never escalates a rung,
- critical OS status takes effect immediately (not cooldown-gated),
- recovery requires 120 s of sustained healthy evidence, one rung per recovery window,
- 30 s cooldown between non-emergency rung changes (oscillation-blocked),
- stale / session-fenced evidence → conservative CONSTRAINED, never recovery.

**Adaptation order** (background → overlay/chat → preview → effects/scene → CPU/GPU → stream FPS):
treatment is background-off → effects-off → preview-cap → encoded-cap. The stream itself is NEVER
moved when background/preview can relieve the pressure; the critical thermal emergency stops
background/effects/preview and caps encoded FPS at the hard floor.

### Memory pressure (`MemoryPressurePolicy.kt`)
OK / WARNING / CONSTRAINED:
- optional-work-first reduction; encoder/capture protection is never delegated to this policy
  (it never releases live resources, never tears down codecs/EGL),
- sustained-pressure detection (10 s), emergency path (critical severity or headroom fraction < 0.08),
- never releases live resources; unknown evidence keeps optional work limited, never reports healthy.

### CPU/GPU pressure (`CpuGpuPressurePolicy.kt`)
Honest CPU/GPU handling:
- CPU is observed through the unified snapshot's derived CPU severity (≥ 70 % warning, ≥ 100 % constrained,
  sustained 10 s) with the same sustained/recovery/cooldown discipline as thermal,
- GPU is STRUCTURALLY UNKNOWN — no GPU claim is ever made, so there is no GPU-specific decision.
  GPU-relevant workload evidence (encoder severity) is read from the streaming domain.

### Unified Smart Auto arbitration (`RuntimeAdaptationCoordinator.kt`)
One coherent decision layer consumed by the production Smart Auto tick path. It:
- composes thermal + memory + CPU/GPU policies over the unified evidence,
- takes EMERGENCY (critical thermal/memory/CPU, ROLLBACK_UNVERIFIED, overall CRITICAL), FPS_STEP_DOWN
  (encoder constrained), OPTIONAL_WORK_OFF (thermal/memory/CPU adaptation), PREVIEW_LIMIT
  (preview-limited), HOLD (healthy), or RECOVER (sustained clean streak ≥ 20 s observation window),
- never promotes an unverified profile as proven,
- carries a structured reason + structured evidence on every decision,
- preserves last-known-good and never jumps directly back to the requested profile,
- never changes live config by itself: decisions are consumed by the EXISTING actuation paths
  (`AsiCoordinator` plan → actuator).

### Production integration (`RuntimeAdaptationBridge.kt` + `AsiCoordinator.runtimeAdaptation`)
`RuntimeAdaptationBridge` is a session-scoped, advisory-only integration point: `bridge.evaluate(now, inputs)`
composes evidence + policies into ONE decision that Smart Auto tick sites can choose to consume alongside
the existing `AsiCoordinator.Plan`. `AsiCoordinator` now exposes this as
`runtimeAdaptation(nowMs, inputs)` — advisory only; live actuation stays on `Plan` → actuator.
Session reset is the bridge's responsibility (fresh bridge per `nextSession()`; the AsiCoordinator
owns it), and no runtime-adaptation history carries across sessions.

**Not wired yet:** the production heartbeat tick sites (`DualOutputEngine`,
`RtmpBroadcastService`, `ThermalWorkloadMonitor`) do not call `runtimeAdaptation` yet — doing so would
require Android-path compilation this sandbox cannot perform. The bridge is the integration point for
that follow-up wiring.

### Transactional quality recovery (`TransactionalQualityRecovery.kt`)
Bounded state machine for one quality step per transaction (prepare → apply → verify downstream →
commit/rollback). Session-fenced, single-transaction-in-flight, terminal-state discipline:
- producer profile → validate capability → validate workload → validate thermal/memory → verify
  network demand → validate destination compatibility → prepare → apply → verify downstream →
  commit after healthy evidence → rollback on failure,
- UNKNOWN evidence never authorizes a transaction,
- emergency/critical thermal/memory state never takes a transaction path (optional work is already
  stopped),
- rollback is never a commit; the caller must re-apply last-known-good via the existing transaction
  path after a rollback.

## Verified (JVM harness + benchmark)

- 841 tests pass in the JVM harness: 72 new tests covering evidence (14), thermal (8), memory (7),
  CPU/GPU (10), arbitration (12), bridge (5), transactional recovery (12) and AsiCoordinator integration (4),
  plus the Phase 07/08 suite.
- Phase 09 benchmark (`tools/phase09-benchmark/`): ~6 µs/op evidence snapshot, ~20 µs/op coordinator
  evaluate (2,000 iters, GC-warm, JVM sandbox). 500/500 critical-thermal EMERGENCY. Session-fence
  HOLD with `restoreEligible=false`.
- `git diff --check` is clean; the full harness is green.

## NOT verified (honestly)

- Android build — NOT attempted (no Gradle distribution, no Android SDK, no AGP in this sandbox;
  not downloadable — allowed hosts only github.com/codeload.github.com/api.github.com/registry.npmjs.org/pypi.org/files.pythonhosted.org).
  No APK exists; do not claim one.
- Device/thermal/battery/GPU/codec throughput — NOT measured on any physical device. The battery and
  Android sensor paths are unverified.
- Live Smart Auto wiring — **not done**: `AsiCoordinator.runtimeAdaptation(...)` is exposed (advisory),
  but no production tick site in `DualOutputEngine`/`RtmpBroadcastService`/`ThermalWorkloadMonitor`
  calls it yet. Doing so properly requires Android-path compilation this sandbox cannot perform.
  The new arbitration layer is advisory-only; the existing actuation path remains the only writer
  of live config.
- Network adaptation is fed through the existing `SustainableAbrPolicy`/`SharedNetworkHealth` path —
  not a new parallel network controller. A speed test is not live capacity; configured bitrate is
  not available bandwidth; no upstream-capacity claim is made.
- Transactional recovery — the state machine and the fence discipline are implemented and unit-tested,
  but no live codec switch has ever been exercised through this path.

## Files

| File | Role |
|---|---|
| `capture/RuntimePerformanceEvidence.kt` | Unified bounded as-of evidence snapshot |
| `capture/ThermalAdaptivePolicy.kt` | 4-level sustained thermal ladder |
| `capture/MemoryPressurePolicy.kt` | Sustained/emergency memory management |
| `capture/CpuGpuPressurePolicy.kt` | CPU sustained ladder (GPU honest UNKNOWN) |
| `capture/RuntimeAdaptationCoordinator.kt` | Smart Auto arbitration over the evidence stack |
| `capture/RuntimeAdaptationBridge.kt` | Production-reachable session-scoped bridge |
| `capture/TransactionalQualityRecovery.kt` | Transactional quality-step state machine |
| `tools/phase09-benchmark/` | JVM production-path microbenchmark |
