# Device capability and workload admission

## Implemented
Hardware list comes fromMediaCodecList REGULAR_CODECS, encoder/hardware-accelerated AVC and COLOR_FormatSurface. Query failures are isolated to the failing entry. New joint independent-session admission uses:
1. Exact requested width/height/FPS and video bitrate support.
2. Explicit encoder-name constraint, if set.
3. Per-canonical-codec simultaneous-instance hint, including alias sharing.
4. Optional supportedPerformancePoints coverage per requested profile.
5. CriticalOS thermal refusal beforeEGL/codec allocation.

The allocator searches most constrained requests first, with at most4096 nodes and at most8 requested allocations (engine still caps independent outputs2). A search-bound refusal is distinguished from insufficient instance hints. Returned names actually feedMediaCodec.createByCodecName throughOutputPipeline. Unsupported/unknown size/rate cannot be presented as supported. Unknown instance limits permit a labelled attempt, NOT a sustainability pass. Missing performance points remain unknown; uncovered points are advisory because these are not exhaustive game+codec capacity guarantees.

Tests include2K60, portrait/landscape joint assignment, compatible instance exhaustion, explicit encoder refusal, unknown capabilities/limits, canonical aliases and thermal refusal. New instrumentation exercises actual repeated/concurrent hardware configuration/start/retirement but has NOT run.

## Scope gaps
Existing selector controls/shared encoder prepare fallback remain; joint allocator applies to independent engine startup, not every diagnostic/shared-source consumer. NoGPU timer/memory-bandwidth/codec utilization data or concurrent performance budget is available. Android performance points are per-codec advertised evidence, not a global pixel-rate budget: summing them or treating maxInstances×2K60 as guaranteed would be false. No universal2K60 promise, no model-name optimization, no claim thatRAM/GPU/current-game admission is complete.


## Additive repository/Android execution update

Earlier no-build/no-commit statements describe their historical checkpoint. See [reconciliation/EXECUTION-STATUS.md](reconciliation/EXECUTION-STATUS.md) for preserved-file fast-forward reconciliation, logical commits/pushes, successful exact-source Android compile/unit/lint/APK packaging, artifact access limitation, failed emulator verification and still-open architecture/physical acceptance gates. This update does not declare the overhaul complete.
