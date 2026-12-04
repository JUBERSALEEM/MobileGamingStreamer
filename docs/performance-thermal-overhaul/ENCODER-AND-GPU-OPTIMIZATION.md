# Encoder / GPU implementation

## Hardware and admission
OutputPipeline retains hardware-only AVC selection and surface input. Joint admission now checks compatible hardware size/rate/bitrate and per-canonical-codec instance hints before codec creation. A broken codec-capability query no longer hides every other readable encoder inEncoderCapabilityProbe. Explicit names are retained. Performance points are recorded as optional coverage, not a guaranteed game+GPU+multiple-instance throughput budget. VBR, requested dimensions/FPS/bitrate/I-frame, CSD handling and monotonicPTS remain unchanged.

## Allocation reduction
DirectSceneGeometry.writeVertices fills caller-owned8float scratch. The old allocatingvertices API remains for existing callers/tests. DirectSceneGlRenderer owns one scratch array per EGL-owner renderer and writesUVs directly to its reusableFloatBuffer. Pixel geometry is tested across portrait/landscape1440p and rotations. Output image-retention sets now reuse identity-based sets rather than `used.toSet()` + `flatten().toSet()` per draw. They are cleared on retirement/release.

Blur passes, output resolution, media layers, GPU transitions and crop/fit/Stretch semantics are not removed or globally simplified. No thread-priority escalation, CPU codec fallback or larger backlog. Normal hidden preview already has no surface to draw; thermal budgeting only affects an attached local monitor.

## Open
nativeScenePlan still rebuilds layout data, imported media may allocate/upload frames, full-resolution blur/transition targets have nontrivialGPU/VRAM cost, and downstream shared RootEncoder GL still force-renders. Cache changes beyond scratch/sets require revision-complete invalidation tests to prevent stale media/geometry. No measuredGPU utilization or driver stall improvement available.


## Additive repository/Android execution update

Earlier no-build/no-commit statements describe their historical checkpoint. See [reconciliation/EXECUTION-STATUS.md](reconciliation/EXECUTION-STATUS.md) for preserved-file fast-forward reconciliation, logical commits/pushes, successful exact-source Android compile/unit/lint/APK packaging, artifact access limitation, failed emulator verification and still-open architecture/physical acceptance gates. This update does not declare the overhaul complete.
