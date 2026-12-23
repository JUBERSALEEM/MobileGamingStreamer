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
