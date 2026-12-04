# Multistream resource architecture

## Current routing (retained)
- One landscape or portrait output: one capture, one encode, one network destination.
- Two identical complete profiles/scenes/framing/audio: existing shared encoder fanout, per-destination transports/recovery.
- Landscape+portrait or different resolution/FPS/scene/framing: one capture/EGL owner, separate encoders and surfaces, one common AAC processing leg where profile rules permit.
- Maximum independent outputs remains the existing cap2; no constant-only increase. Existing shared extra destinations retained.
- A mixed set with duplicate profiles plus a distinct profile does NOT yet coalesce into grouped shared encodes; this is explicitly unfinished, not advertised as optimized.

## Implemented
Before independent engineEGL allocation, EncoderWorkloadReader enumerates hardware surfaceAVC candidates and obtains dimensions/rate/bitrate, max-instance hints and optional performance-point evidence. EncoderWorkloadAdmission assigns all requested independent encoders jointly, honours named codecs and counts aliases against their canonical resource. The chosen names are passed to the actual OutputPipeline creation; this is not merely a UI capability check. Startup search is bounded. Missing/unsupported configurations refuse with a reason; no hidden downgrade.

No transport/lifecycle/recovery/queue ownership was merged. Existing boundedVideoBacklogPolicy discards obsolete dependency chains and waits for a keyframe rather than growing indefinitely. Pending producer buffers remain latest-frame coalesced. No buffer size increase.

## Not yet proven
Per-destination transport progress/LIVE confirmation semantics remain separate from receiver confirmation. No assertion that anRTMP connection proves publication. Socket isolation is not codec/GPU isolation: serial swaps can still interfere. Shared fanout queues and slow-destination stress must be tested on the final build. No multi-output hardware throughput or mixed-set optimization claim.


## Additive repository/Android execution update

Earlier no-build/no-commit statements describe their historical checkpoint. See [reconciliation/EXECUTION-STATUS.md](reconciliation/EXECUTION-STATUS.md) for preserved-file fast-forward reconciliation, logical commits/pushes, successful exact-source Android compile/unit/lint/APK packaging, artifact access limitation, failed emulator verification and still-open architecture/physical acceptance gates. This update does not declare the overhaul complete.
