# Phase 09 — Intelligent Runtime Management (unified evidence, adaptation, arbitration, transactional recovery)

**Phase 09 status:** JVM-implemented + JVM-verified (974 tests / 123 classes / 0 failures). The current
candidate's hosted Android release build passed at source SHA
`d9e86b7d160419f08c8ffcd17f5aedec65498a14` in run #902: Android unit-test step, test-execution
gates, lint, `assembleRelease`, signing, and packaging attestation passed. The separate API 34
emulator job failed after install/identity and launch-intent notices; retries found no connected ADB
device, and process/screenshot/logcat evidence did not complete. Overall run #902 failed. The bounded
reconnect/diagnostic changes are hosted-tested but did not recover the emulator. No physical-device,
BGMI, receiver, thermal-endurance, or actual Smart Auto selection evidence exists.

This document records the split, not a proof:

- implemented = the pure-Kotlin design + pure-component production wiring (heartbeat/dual-engine call sites, class-level)
- JVM-verified = the pure components + the exact pure-component integration paths (974 tests, 123 classes, 0 failures)
- production-integration = wired in source as pure components on the production paths (classic heartbeat, dual engine); not exercised in a live session
- Android-compiled = release APK/dependency graph compiled for the exact candidate SHA in hosted CI; local Gradle/Android SDK are unavailable
- receiver-verified / physical-device = NOT VERIFIED

Phase 09 adds on top of the existing Phase 07/08 machinery and reports what remains honestly
unverified. All design evidence below is pure Kotlin, session-fenced and bounded — it makes no OS/GPU
telemetry or receiver-quality claims and does not add a Bitmap/CPU frame-copy or parallel engine.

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
composes evidence + policies into ONE decision that Smart Auto tick sites choose to consume alongside
the existing `AsiCoordinator.Plan`. `AsiCoordinator` exposes this as `runtimeAdaptation(nowMs, inputs)`
and — as THE single owned Smart Auto loop for the session — as `smartAuto(nowMs, inputs, force = false)`:

- **`SmartAutoLoop`** (`capture/SmartAutoLoop.kt`) — bounded cadence. At most one full evaluation every
  3 s; shallow (device/vitals-only) callers ride a cached FULL decision, but a FULL (streaming/
  multistream/transaction-bearing) request NEVER reuses a shallow cached decision. `retire()` on
  session teardown drops the cached decision; a handover creates a fresh loop instance.
  `AsiCoordinator.nextSession()`/`retire()` therefore own the single evaluation per session — no
  second controller exists anywhere.
- **`SmartAutoAdvisory`** (`capture/SmartAutoAdvisory.kt`) — pure application layer: `previewCap` is
  always `min(plan, advisory)`; `encodedCap` clamps published encoder caps; `optionalWorkOff` and
  `sceneEffectsAllowed` flow to the preview/overlay; `sessionStale` refuses acting. It is a strict
  clamp — the advisory surface can never loosen live limits.
- **Producers**: the heartbeat (`RtmpBroadcastService.sessionHeartbeat`, dual + classic paths)
  builds honest inputs per call — device/thermal from `ThermalWorkloadMonitor.observation` (re-read
  each heartbeat), battery/CPU/memory from the 10 s vitals observation (`asi.vitalsSnapshot()`, with
  its real timestamp), preview state from the published budget, transaction from
  `asi.mediaTransactionsSnapshot()`, and — in the dual path — multistream/health-window/transaction/
  audio from `DualOutputEngine.smartAutoInputs(now, inputs)` (one bounded pass, heartbeat-cadence,
  never per-frame, never render-thread). In the classic path, streaming evidence uses only the last
  real headroom window (`MultiRtmpStream.lastEncodedWindow`, 30 s freshness) — never fabricated.
- **Actuators**: (1) preview FPS — `ThermalWorkloadMonitor.applySmartAuto` clamps `previewFps`
  (consumed by `NativeScenePreview`); (2) published encoded caps — `publishEncodedCaps` clamps
  against the advisory encoded cap (consumed by the force-render realignment); (3) scene effects —
  `NativeScenePreview` skips scene transition animation while `sceneEffectsAllowed == false`;
  (4) overlay refresh — `OverlayRefreshPolicy.intervalMs` defers to 3 s while `optionalWorkOff`
  (overlay service call sites); (5) the classic profile step-down gate skips when advisory evidence
  is session-stale; (6) the decision is observable — changed actions emit a bounded capped diagnostic
  with the action/preview-cap/optional-flag/reason.

The `DualOutputEngine` workload sweep itself still actuates through the EXISTING `AsiCoordinator.Plan`
→ `workloadTargets` → preview caps admission path — the advisory never rewrites live ASI state.
The `RuntimeAdaptationCoordinator` additionally feeds the existing per-group recovery path (unchanged).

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

## Final-completion additions (mission Phases 01–09)

The mission targeted the following gaps; the current state is:

| Gap | Resolution |
|---|---|
| 01 Classic async transaction lifecycle | GATE lifecycle rebuilt: `begin` arms the machine, `onSubmission` binds the real tx id, `onTerminal` is the only async terminal path (foreign/stale/older-generation events ignored, exactly-once); session retirement via `cancelInFlight`; never applied/committed from submission alone |
| 02 Gate terminal handling | Sync terminal advances before any applied claim; async terminal only after matching real tx id; COMMITTED_DOWNSTREAM_VERIFIED→success, ROLLED_BACK_VERIFIED→verified rollback, ROLLBACK_UNVERIFIED→explicit failure, timeout/cancel/owner-gen change→explicit terminal; at most one terminal per tx; reset never erases a live transaction |
| 03 Dual-output gate unification | Gate created per engine session; leader-only FPS step-down; pending recovery/uncertain rollback block the step; the step is fenced to session/group/encoder generation/config key/tx id; terminal events forwarded from the engine's verification sweeps; no second loop |
| 04 Truthful outcome reporting | Bounded ledger (16 entries) of real production tx records: STARTED/APPLIED/COMMITTED_DOWNSTREAM_VERIFIED/ROLLED_BACK_VERIFIED/ROLLBACK_UNVERIFIED/REJECTED/FAILED/CANCELLED — submitted vs applied distinguished; local codec/destination-lineage vs receiver playback verification kept distinct; receiver-verified never claimable; rate-limited diagnostic logging |
| 05 Resolution step-down | NOT implemented — honestly deferred and never returned: the shared root encoder cannot reconfigure resolution mid-stream (rejection is wired), no device-verified step-down capability exists, and a resolution suggestion is never fabricated. See `RuntimeAdaptationCoordinator` (`resolutionSuggested = null`; never selected) |
| 06 Network/battery re-audit | Unchanged paths: per-destination ABR + SharedNetworkHealth (no second controller); fresh low battery/power-save → OPTIONAL_WORK_OFF only; stale/missing battery never healthy; stale CPU/memory/thermal/encoder/network/audio/multistream never qualify; session transitions invalidate prior adaptation and gate state |
| 07 Production integration tests | `QualityStepGateLifecycleTest` (16 tests, 122 classes) + the 15 Phase 09 production-integration tests cover classic/dual gate lifecycle, tx terminal delivery, fencing, lifecycle, resolution-unsupported |
| 08 Performance / safety | One gate per session; no per-frame work; no unbounded history; no new loops; direct GPU texture path and Phase 02/08 ordering/reservations preserved |
| 09 Verification + docs | JVM harness: 974 passed, 0 failed, 123 classes (18 new sync-terminal-evidence tests); hosted Android release build/test/lint/package passed at SHA `d9e86b7` in #902; emulator, receiver, and physical-device verification remain NOT VERIFIED |
| 10 Commit/push discipline | No history rewrites; tested candidate artifact/evidence are recorded in Phase 10; no release/tag publication or physical-device claim |

## Honest status split (evidence — what is claimed, and what is NOT)

| Claim | Status |
|---|---|
| Unified runtime evidence / SmartAutoLoop / bridge / policies | IMPLEMENTED, JVM-verified |
| FPS-step-down actuation (candidate derivation + live classic/dual paths in source) | IMPLEMENTED + JVM-verified; Android source graph compiled in hosted release build #902; NOT device-tested |
| Quality-step gate + transactional recovery (WARN + rollback + verification discipline; async terminal lifecycle; bounded outcome ledger; fencing) | IMPLEMENTED + JVM-verified, source-wired, NOT on device |
| Network evidence (honest, read-only from existing ABR; no second controller) | IMPLEMENTED + JVM-verified, NOT on device |
| Battery / power-save → optional-work reduction (bounded, never quality reduction alone) | IMPLEMENTED + JVM-verified, NOT on device |
| Multistream per-group health (FPS vs target, backpressure never healthy, identity fencing) | IMPLEMENTED + JVM-verified, NOT on device |
| Retirement vs destination reservations (separated, no double-count) | IMPLEMENTED + JVM-verified, NOT on device |
| Sustained degradation → actuator; session retirement/handover cache clearing | IMPLEMENTED + JVM-verified, NOT on device |
| Downstream verification before commit; rollback honesty | JVM-verified at machine level; source-wired, NOT on device |
| GPU-direct GPU texture-to-encoder delivery, audio invariants | PRESERVED (no bypass); JVM-verified tests only; NOT on device |
| Android build/APK | VERIFIED for candidate SHA `d9e86b7` by hosted run #902; APK and signer hashes are in `docs/PHASE10_ANDROID_INTEGRATION.md`; emulator runtime remains NOT VERIFIED |
| Receiver playback, physical-device thermal/battery/display/throughput | NOT VERIFIED; no S25 Ultra session or receiver recording exists |


## Phase 09.1 correction — synchronous transaction-terminal discipline

The defect: `QualityStepGate.begin()` arms the recovery machine to PREPARING, and a synchronously-terminal
record (the shared root encoder always fails the switch and returns ROLLBACK_UNVERIFIED/REJECTED synchronously) could then be handled as if the machine were already APPLIED/VERIFYING — the handler
would call `markVerifying()` from PREPARING (refused — not applied), call `commit()` without reaching
VERIFYING, or record a verified terminal outcome without checking transition verdicts. That mismatch meant
the outcome ledger could claim ROLLED_BACK_VERIFIED/COMMITTED_DOWNSTREAM_VERIFIED for a transaction whose
recovery machine never reached the required state.

What the correction does:
- A synchronously-terminal record is advanced immediately, before any APPLIED claim; `onSubmission`
  re-binds the real transaction id and never claims APPLIED for a terminal record.
- Every terminal record — sync or async — is classified by driving the recovery machine through its own
  validated transitions from its honest current state, all verdicts checked. Missing or incoherent
  evidence is never success: COMMITTED_DOWNSTREAM_VERIFIED requires the record to carry applied readback;
  ROLLED_BACK_VERIFIED requires restored readback plus a locally-restored flag. Transition failures
  produce an honest FAILED outcome; the machine honestly ends CANCELLED (or ROLLED_BACK/COMMITTED when
  the transitions genuinely succeeded) and is released exactly once.
- The gate never artificially marks a transaction applied: for COMMITTED/ROLLED_BACK_VERIFIED records the
  machine is driven VALIDATING/PREPARING → APPLIED → VERIFYING → COMMITTED (or → ROLLED_BACK) only via the
  real validated transitions; for records proving no application (rejected/prepare-failed/unknown) it
  cancels honestly.
- ROLLBACK_UNVERIFIED is never a success. Rejected / prepare-failure / superseded / unknown states are
  never success. Gate reset while unresolved is refused; session retirement resolves the gate exactly once;
  foreign / stale / mismatched-generation terminal events never advance another transaction;
  duplicate sync+async terminal events never advance twice.
- Async path is unchanged (onTerminal is the only async terminal carrier; foreign records never consumed).
- New deterministic tests in `QualityStepGateTerminalEvidenceTest` assert BOTH the QualityStepGate outcome
  AND the TransactionalQualityRecovery state reached (COMMITTED / ROLLED_BACK / CANCELLED / IDLE).

## Verified (JVM harness + benchmark)

- 974 tests pass in the JVM harness (0 failures, 123 test classes). Phase 09 coverage:
  evidence (20+), multistream health / identity / backpressure (~20), thermal (8), memory (7),
  CPU/GPU (10), arbitration (12+), bridge (5), transactional recovery (12), quality-step gate (12),
  network + battery honesty (9), FPS-step-down candidate ladder (7), SmartAutoLoop cadence/depth/
  retire/force (8+), SmartAutoAdvisory clamps (4), the classic+dual decision/actuator pair, and
  15 production-facing integration tests (session handover clears, stale evidence refuses, gate
  terminal-once, rollback, honest network read-only wiring, retirement vs reservation honesty).
- Latest Phase 09 benchmark (`tools/phase09-benchmark/`): evidence snapshot 16,733 ns/op and
  coordinator evaluation 22,457 ns/op (2,000 iterations each), 500/500 critical-thermal EMERGENCY,
  session-fence HOLD with `restoreEligible=false`. JVM-only; not device evidence.
- `git diff --check` is clean; the full harness is green.

## NOT verified (honestly)

- Local Android build reproduction — NOT available in this sandbox (no Gradle distribution or Android
  SDK; required Maven repositories are outside the local allowlist). The exact candidate was built in
  hosted run #902 and the APK is available as a GitHub Actions artifact; artifact retrieval from this
  sandbox's GitHub API failed with EOF. This build evidence does not establish live streaming or
  device performance.
- Device/thermal/battery/GPU/codec throughput — NOT measured on any physical device. The battery and
  Android sensor paths are unverified.
- Live Smart Auto wiring — **wired in source and compiled in the hosted release build; not device-verified**:
  the loop (`smartAuto`) is invoked from `sessionHeartbeat` (dual + classic paths); preview FPS,
  published encoded caps, scene effects and overlay refresh are actuated from the decision; the
  classic profile step-down gate respects session-stale advisory evidence. The build does not show
  that a Smart Auto decision was made or started on a phone; record the actual selection during S25
  qualification and do not force a target profile.
- Network adaptation is fed through the existing `SustainableAbrPolicy`/`SharedNetworkHealth` path —
  not a new parallel network controller. A speed test is not live capacity; configured bitrate is
  not available bandwidth; no upstream-capacity claim is made.
- Battery honesty — bounded: fresh low battery (<=15%) or power-save mode forces OPTIONAL_WORK_OFF
  only; battery evidence never forces quality reduction alone; stale/missing battery is never
  healthy. NOT on device.
- Network honesty — read-only from the existing per-destination ABR + SharedNetworkHealth; no second
  controller; no fabricated capacity; `currentNetworkEvidence()` in AsiCoordinator exposes the honest
  read-only reflection (never fabricated throughput, never healthy when stale). NOT on device.
- Transactional recovery — the state machine and the fence discipline are implemented and unit-tested,
  but no live codec switch has ever been exercised through this path.
- Quality-step gate (classic heartbeat + dual-engine sweeps) — one in flight per session, armed only
  for a validated session-fenced candidate; the gate binds the real engine transaction id and never
  claims applied from submission alone; sync terminal records advanced immediately, async terminal
  records only after a matching real tx id (foreign/stale/older-generation events never consumed);
  session retirement resolves the gate via cancelInFlight; commit only after
  COMMITTED_DOWNSTREAM_VERIFIED; unverified rollback recorded as an explicit failure, never a success.
  Classic path: the shared root encoder cannot switch profiles mid-stream, so most submissions end in
  an honest, explicit failure/cancel (REJECTED_UNSUPPORTED/SUPERSEDED/ABORTED_PREPARE_FAILED/
  ROLLBACK_UNVERIFIED) — never a claimed applied step. Dual path: real transaction; downstream
  verification governed by the engine sweep; terminal outcomes forwarded to the gate exactly once.
- Resolution step-down — NOT IMPLEMENTED (Phase 05, honestly deferred): no device-verified resolution
  reconfiguration capability exists in the current paths (Shared RootEncoder cannot change resolution
  mid-stream; direct dual engine can switch codec but is fenced by plan-level constraints); the
  coordinator never selects RESOLUTION_STEP_DOWN and never exposes a resolution suggestion. A FPS
  step-down through the gate is the only live actuator, bounded to same-resolution/next-lower-rung
  derivation. The honest fix requires a new device-verified resolution actuation capability, which
  has not been implemented and is not claimed.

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
| `capture/SmartAutoLoop.kt` | ONE owned bounded-cadence evaluation loop per session |
| `capture/SmartAutoAdvisory.kt` | Pure clamp layer for advisory → viewable actuators |
| `tools/phase09-benchmark/` | JVM production-path microbenchmark |
