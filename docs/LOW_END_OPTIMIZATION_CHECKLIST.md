# MGS Low-End Optimization Checklist

Status labels: **Not started**, **Partial**, **Implemented**, **Verified**, **Device proven**.
Implemented describes source implementation and review, not Android build, real GPU behavior,
receiver playback, sustained performance, power, or thermal evidence. JVM/stub tests cannot
establish device verification. Preserve the phase names and order when updating this list.

| Phase | Status | Evidence / next gate |
|---|---|---|
| 01. GPU Memory and Texture Optimization | Implemented | Source reviewed; device verification pending. |
| 02. GPU Synchronization Optimization | Implemented | Source changes and JVM/fake-EGL tests; Android compilation, real EGL and physical-device verification pending. |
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
a broken driver can therefore prevent native cleanup from completing. Full Android/EGL,
context-loss, resize/replacement, receiver and physical-device testing are still required.
