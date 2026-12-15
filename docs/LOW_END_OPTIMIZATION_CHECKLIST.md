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
| 08. Multistream Workload Optimization | Not started | Not assessed or started in Phase 02. |
| 09. Intelligent Runtime Performance and Thermal Management | Not started | Not assessed or started in Phase 02. |
| 10. Integration, Benchmarking and Real-Device Verification | Partial | Previously reported partial; physical-device verification remains pending. |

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
shutdown blocked on the outstanding future) and then the presenter worker's completion (it
proves its own EGL teardown). Only after BOTH gates pass may best-effort cleanup (codec stop/
release, input-surface release, destination release) run — failures are recorded and never
reported as success. If either gate fails or a worker cannot start, NO resource is released
at all: the generation is quarantined, the retirement future completes exceptionally with the
original failure, and the quarantine is tracked (`quarantined()`) for shutdown diagnostics.
Quarantined retirements are never dropped: unrelated obligations proceed normally and capacity
is released for new work, but the quarantine is preserved. A hung drain/presenter keeps the
retirement pending; a hard gate failure completes the future exceptionally.

Shutdown closes new admission but tracks already-owned obligations, awaits every outstanding
future (including deferred ones), and then checks the quarantine before destroying the shared
EGL display/context/surface: any quarantine present withholds EGL teardown and fails the
release with an explicit diagnostic. Sibling pipelines are untouched by one output's retirement.

Still required: Android/EGL build, real context-loss and resize/replacement scenarios,
physical-device verification, and genuine receiver/playback evidence. A hung driver or an
unproven quarantine still blocks genuine completion (by design) — nothing is released early.
JVM/stub tests cannot establish device verification.
