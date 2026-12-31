# MGS Low-End Optimization Checklist

Status labels: **Not started**, **Partial**, **Implemented**, **Verified**, **Device proven**.
Implemented describes source implementation and review, not Android build, real GPU behavior,
receiver playback, sustained performance, power, or thermal evidence. JVM/stub tests cannot
establish device verification. Preserve the phase names and order when updating this list.

| Phase | Status | Evidence / next gate |
|---|---|---|
| 01. GPU Memory and Texture Optimization | Implemented | Source reviewed; device verification pending. |
| 02. GPU Synchronization Optimization | Implemented | Source + JVM/fake-EGL retirement tests pass; Android/EGL build and physical-device verification pending. |
| 03. CPU and Garbage Collection Optimization | Partial | Previously reported partial; not reassessed in Phase 02. |
| 04. Rendering and OpenGL Optimization | Not started | Not assessed or started in Phase 02. |
| 05. Audio Processing Optimization | Partial | Previously reported partial; not reassessed in Phase 02. |
| 06. Preview, Overlay and Background Workload Optimization | Not started | Not assessed or started in Phase 02. |
| 07. Low-End Device Capability and Encoder Optimization | Not started | Not assessed or started in Phase 02. |
| 08. Multistream Workload Optimization | Partial | Source reviewed; pure components JVM-verified (745 tests, 0 failures); benchmark harness green (15 scenarios); Android build and physical-device verification pending. Pre-start admission wired into BOTH production start paths (dual + classic) before any allocation, live-join admission wired before secondary/extra outputs commit, duplicate-id refusal, single-pass workload accounting, honest live uplink; all JVM-verified, Android/service wiring and device evidence NOT VERIFIED. |
| 09. Intelligent Runtime Performance and Thermal Management | Partial | Source reviewed + JVM-verified (861 tests, 0 failures; 86 new tests). Unified as-of evidence (`RuntimePerformanceEvidence`), four-level thermal ladder (`ThermalAdaptivePolicy`), sustained/emergency memory management (`MemoryPressurePolicy`), CPU/GPU pressure (`CpuGpuPressurePolicy` — GPU honest UNKNOWN), unified Smart Auto arbitration (`RuntimeAdaptationCoordinator`), the ONE owned bounded-cadence Smart Auto loop (`SmartAutoLoop`), the pure clamp advisory surface (`SmartAutoAdvisory`) and session-scoped transactional quality recovery (`TransactionalQualityRecovery`). Phase 09 benchmark: ~6 µs/op evidence snapshot, ~20 µs/op arbitration, 500/500 critical-EMERGENCY, session-fence HOLD. Heartbeat wired (source-level, dual + classic): preview FPS clamp, scene-effects skip, optional-work-off overlay refresh, encoded-cap clamp, session-stale step-down gate, capped observable diagnostic. Android build and physical-device verification pending. See `docs/PHASE09_INTELLIGENT_RUNTIME_MANAGEMENT.md`. |
| 10. Integration, Benchmarking and Real-Device Verification | Partial | JVM harness + benchmark harness green (745 tests, 0 failures; 15 scenarios); Android/device verification remains pending. |

Phase 02: stale producer-only frames wait directly on their existing producer fence; normal
frames retain producer and consumer synchronization. Timeout/failure does not grant reuse.
Startup visibility and teardown, consumer-fence creation failure, and unpublished producer
writes retain conservative `glFinish()` paths. Unprovable completion quarantines ownership;
a broken driver can therefore prevent native cleanup from completing. That liveness limit is
deliberately kept: nothing is freed before it is proven safe.

Retirement lifecycle (source-implemented, JVM/fake-EGL tested): every detached generation
(switch, rollback, failed candidate startup, terminal retirement, whole-pipeline release,
shutdown) is handed to a bounded `RetirementCoordinator`. Admission (`reserve()`) never blocks
the render owner: it returns null and the stream keeps running instead of stalling the frame
loop; normal retirements hold a slot until cleanup genuinely completes; emergency retirements
are deferred (queued) rather than dropped and never spawn unbounded threads. Capacity is
enforced under one lock for held reservations and in-flight retirements; a reservation is
consumed exactly once; cancellation is idempotent; failed cleanup cannot double-release.

Safety gates before any resource release: the coordinator first positively confirms drain-worker
exit (join, bounded by genuine exit — a hung or unproven drain keeps the future pending and the
shutdown blocked on the outstanding future), then positively confirms the drain exited
normally (an exceptional termination is detected and quarantined explicitly), and then the
presenter worker's completion (it proves its own EGL teardown). Only after BOTH gates pass may
best-effort cleanup (codec stop/release, input-surface release, destination release) run —
failures are recorded and never reported as success. If either gate fails or a worker cannot
start, NO resource is released at all: the coordinator keeps a STRONG reference to the complete
quarantined obligation — the drain thread, the presenter and the exact resource-owning cleanup
lambda — so the generation and its dependencies remain owned until safe recovery is explicitly
proven or the process terminates. The retirement future completes exceptionally with the
original failure; the quarantine is tracked (`quarantined()`) for shutdown diagnostics and is
never dropped, released or treated as success. A hung drain/presenter keeps the retirement
pending; a hard gate failure completes the future exceptionally.

Shutdown closes new admission but tracks already-owned obligations, awaits every outstanding
future (including deferred ones), and then checks both outstanding and quarantined ownership
before destroying the shared EGL display/context/surface: any quarantine present withholds EGL
teardown, keeps the resources alive and fails the release with an explicit diagnostic naming
the quarantined generations. Sibling pipelines are untouched by one output's retirement, and
quarantined obligations never cancel unrelated obligations.

Still required: Android/EGL build, real context-loss and resize/replacement scenarios,
physical-device verification, and genuine receiver/playback evidence. A hung driver or an
unproven quarantine still blocks genuine completion (by design) — nothing is released early.
JVM/stub tests cannot establish device verification.
