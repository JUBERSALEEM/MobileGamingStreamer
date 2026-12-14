# MGS Low-End Optimization Checklist

Status labels: **Not started**, **Partial**, **Implemented**, **Verified**, **Device proven**.
Implemented describes source implementation and review, not Android build, real GPU behavior,
receiver playback, sustained performance, power, or thermal evidence. JVM/stub tests cannot
establish device verification. Preserve the phase names and order when updating this list.

| Phase | Status | Evidence / next gate |
|---|---|---|
| 01. GPU Memory and Texture Optimization | Implemented | Source reviewed; device verification pending. |
| 02. GPU Synchronization Optimization | Partial | Hardening in progress: render-owner replacement can block on an indefinitely quarantined worker; Android/EGL and physical-device verification pending. |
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
a broken driver can therefore prevent native cleanup from completing. In particular,
`DualOutputEngine` synchronously awaits old presentation completion during encoder replacement
on the capture command/render owner. A hung fence, driver or swap can stall that owner and
its healthy sibling outputs; shutdown can also remain pending. `OutputPipeline.switchToCandidateCodec`
also joins the old drain on that owner, and the current replacement path releases the old codec
before presenter completion. No shared admission limit exists for the complete generation.
Merely timing out and freeing the codec, EGL display or shared textures would be unsafe. A complete fix requires an
asynchronous retirement design that preserves display/context and codec leases across
replacement and shutdown, with bounded outstanding retirements and recovery tests. The
current hardening does not solve that liveness issue. Presenter failure events and codec-drain
failures are queued with owner/generation checks, and codec observations are fenced against
replacement; other callback and resource-lifecycle paths still require review. These changes
do not constitute coordinated asynchronous retirement. Full Android/EGL, context-loss,
resize/replacement, receiver and physical-device testing are still required.
