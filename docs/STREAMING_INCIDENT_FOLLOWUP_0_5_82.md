# v0.5.82 stream-cutoff incident — tracked follow-up (separate from Phase 06)

This document records the **tracked follow-up** for the v0.5.82 stream-cutoff incident. Phase 06 (production signing and AAB) made **no speculative streaming changes**: encoder FPS policy, admission governor, RTMP transport, watchdog, reconnect and capture lifecycle were not modified. Those areas belong to the streaming reliability workstreams and **Phase 09 physical-device acceptance** (`docs/PHASE09_INTELLIGENT_RUNTIME_MANAGEMENT.md`).

Status: **DEVICE PENDING / EVIDENCE MISSING** — no device or receiver reproduction was executed in Phase 06, and no root cause is claimed here.

## Required evidence for the streaming reliability workstream

| # | Evidence needed | Why it matters | Status |
|---|---|---|---|
| 1 | **Missing sender queue and socket-write diagnostics** — bounded queue depth/drops, enqueue vs write timestamps, socket write return/timeout/error reasons, per-destination isolation | Distinguishes capture/encoder starvation from transport backpressure or socket stalls | **MISSING** |
| 2 | **Encoder output and actual FPS evidence** — encoded frame count/rate, PTS continuity, dropped/input-vs-output frame counts, bitrate achieved vs configured | Separates encoder admission/FPS policy from downstream cutoff | **MISSING** |
| 3 | **Network throughput and write-latency measurements** — bytes/sec, p50/p95/p99 write latency, stall duration, uplink capacity and RSSI/link changes | Determines whether the uplink or socket write path caused the cutoff | **MISSING** |
| 4 | **Watchdog/recovery decision evidence** — watchdog tick timestamps, stall classification, reconnect/admission decisions, stop/restart triggers | Establishes whether recovery logic terminated or failed to recover the stream | **MISSING** |
| 5 | **Thermal state and headroom** — device thermal status, clock throttling signals, battery/CPU/GPU headroom during the session | Tests thermal governor hypotheses without guessing | **MISSING** |
| 6 | **Device/receiver validation** — Galaxy S25 Ultra reproduction on both local and real RTMPS/YouTube ingest, receiver-side continuity/timeout logs | Only receiver + physical-device evidence can confirm an end-to-end cutoff cause | **DEVICE PENDING (Phase 09)** |

## Scope guard
- No Phase 06 change touches streaming code or policy; `scripts/verify_streaming_wiring.py` and Phase 02/03/03A/04 evidence remain intact.
- Do not treat JVM/source checks or Phase 06 signing/AAB work as incident resolution.
- Scheduling, instrumentation and acceptance of the six items above belong to the streaming reliability workstreams and Phase 09 physical-device acceptance.

## Phase 03B follow-up evidence additions (2026-12-15)

Without claiming to have found the v0.5.82 root cause, the Phase 03B follow-up adds observable evidence for items 1–4 of the table above:
- `PipelineRecording` now exports per-destination `framing` (source/canvas/crop/destination/encoder dimensions, scaling, rotation, frame-size mismatch) and `recovery` (phase, attempts used/remaining, stalled ms, last delivery event), plus bounded enum-only `STALL_RECOVERY_SCHEDULED`, `STREAM_RETRY_FIRED` and `WATCHDOG_STOP` events.
- `DiagnosticsReport` / `PipelineRecording.textReport()` render these as a user-controlled plain-text report with `NOT AVAILABLE` for unmeasured metrics, explicitly distinguishing local render/encoder FPS from receiver playback FPS and configured/encoded/delivered bitrate.
- `RtmpBroadcastService` realigns RootEncoder's decrementing retry budget with the driver's per-episode remaining attempts before a socket-only retry, preventing an exhausted transport `reTries` counter from ending a session with live capture consent.

The six required evidence items remain **MISSING / DEVICE PENDING** until the owner runs the device and receiver reproduction. Network congestion is NOT claimed as the v0.5.82 cause.

## Phase 03B diagnostics-correction follow-up (2026-12-15)

Corrects six independent-review diagnostics defects in the evidence added above, without touching production streaming policy:

- **Framing**: classic/shared verified `DisplayBase` codec `MediaFormat` canvas and source dimensions; dual per-destination `OutputPipeline` verified canvas and `OutputTransform` placement; requested profile dimensions are never promoted to verified encoder canvas (`canvasWidth/Height` = `NOT AVAILABLE` until codec format evidence exists).
- **Video stall**: `DiagnosticEvidence.videoStallMs()` uses the destination's own `DeliveryStats.lastVideoMs` with session/generation freshness. Audio-only socket progress never resets a video stall, and a destination with no video writes yet reports `NOT AVAILABLE` rather than zero.
- **Write failures**: bounded session/transport-generation `WRITE_FAILURECounter` counts real `WRITE_FAILED` milestones, replacing the 0/1 state flag; recovery and sibling destinations cannot contaminate the count.
- **Codec identity**: removed hardcoded `avc`; verified AVC/H.264 and HEVC/H.265 identities come from codec `MediaFormat` MIME and observed parameter-set headers, with requested codec labelled separately as selected-only.
- **Audio lifecycle**: `AudioEncoder.isRunning()` and real AAC packet progress replace MediaProjection activity as the audio encoder status, with explicit active-confirmed, initialized-without-progress, packets-progressing, stopped and `NOT AVAILABLE` states.
- **Encoded bitrate**: latest fresh, session- and generation-matched compressed codec-output window replaces `firstOrNull()` ASI command selection; setter commands are never labelled measured bitrate.

All six required evidence items in the table above remain **MISSING / DEVICE PENDING** until owner device and receiver reproduction. Local socket/encoder/capture evidence is not receiver playback proof; network congestion is NOT claimed as the v0.5.82 cause.

## Phase 03B final diagnostics correction (2026-12-15)

Four lifetime/freshness/honesty defects in the diagnostics evidence added above are corrected on `b7fc914`:

- **Write-failure counter lifetime**: persistent `DestinationFailureLedger(3)` owned by `RtmpBroadcastService`, scoped to session epoch and transport generation, deduplicated by event timestamp, reset at session/generation boundaries, isolated per destination. Multiple publish cycles no longer discard accumulated counts.
- **Codec-evidence freshness**: `VideoPipelineProbe.CodecIdentityEvidence` binds MIME/parameter-set evidence to a capture/encoder generation; `configure()` and every session/encoder boundary clear old evidence, and all `recordVideoFormat`/`recordObservedParameterSetCodec` call sites pass their generation. Late callbacks cannot leak a previous session's codec identity.
- **Classic source honesty**: classic/shared producer source and placement are `NOT AVAILABLE` (`CODEC_CANVAS_ONLY` basis) rather than substituting the verified codec canvas; dual-output `PRODUCER_MEASURED` geometry remains intact.
- **Transport-generation equality**: authoritative expected generation comes from `OutputPipeline`/`DualOutputEngine`/`MultiRtmpStream` and is compared as `MATCH`/`MISMATCH`/`UNKNOWN` separately from session identity; stale delivery, failure, stall, bitrate and audio progress are rejected.

All six required evidence items in the table above remain **MISSING / DEVICE PENDING** until owner device and receiver reproduction. Local socket/encoder/capture evidence is not receiver playback proof; network congestion is NOT claimed as the v0.5.82 cause.

### Phase 03B final two-defect correction (2026-12-15)

- **Destination failure isolation**: ledger capacity and keys now use `CustomDestinationPolicy.MAX_DESTINATIONS` (8) with 1-based stable slots, and `RtmpBroadcastService` maps extras by `ExtraOutputSlot.index` rather than list position; `PipelineRecording.publish()` accepts all 8 destinations. Invalid indices return `NOT AVAILABLE` instead of clamping; session/generation scoping and timestamp deduplication are unchanged.
- **Classic/shared codec generation**: `StreamBase` (superclass of `MultiRtmpStream`, the actual classic/shared owner) now establishes a unique positive probe generation in `prepareVideo()` before encoder/format callbacks, exposes generation-fenced `diagnosticVideoFormat(generation)` and records MIME/canvas in `onVideoFormat`, refreshing/clearing on `stopStream()`, `resetVideoEncoder()` and `release()`. The parallel `DisplayBase` applies the same unique-generation fencing in `prepareVideo` / `resetVideoEncoder` / `stopStream`. `VideoPipelineProbe.configure(true)` no longer erases active-session evidence; stale generation callbacks are rejected.

The six required receiver/owner evidence items above remain **MISSING / DEVICE PENDING**. Local codec canvas and socket observations are not receiver playback proof; network congestion is NOT claimed as the v0.5.82 cause.

### Phase 03B final source closure (2026-12-15, on `7090f2d5`)

Source-level closure adds immutable per-codec callback ownership (`CodecCallbackOwnership` + `BaseEncoder`), owner-scoped unified codec evidence (`VideoPipelineProbe`), generation-fenced `StreamBase`/`DisplayBase`/`MultiRtmpStream`/`OutputPipeline` parameter sets, video-only `DeliveryStats.lastVideoMs` stall detection with distinct video-only/audio-only/full stall kinds, unified `SystemClock.elapsedRealtime()` socket clock, `activeSessionToken` failure counters, and actual active-path geometry (`OUTPUT_GL_PROGRAM_ACTUAL` / `SCENE_PLAN_ACTUAL` / `DIRECT_SCREEN_ACTUAL` / `NOT_AVAILABLE`). Fresh post-implementation audit, second defect matrix (including D-A16 clock domain, D-A17 visibility, D-A18 sibling-live generation retention), closure answers and the owner acceptance procedure are in [`PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT`](PHASE03B_POST_IMPLEMENTATION_CLOSURE_AUDIT.md).

The six required receiver/owner evidence items above remain **MISSING / DEVICE PENDING**. Local codec canvas and socket observations are not receiver playback proof; network congestion is NOT claimed as the v0.5.82 cause; `ANDROID QUALIFICATION` is BLOCKED locally.
