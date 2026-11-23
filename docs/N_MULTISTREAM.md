# Phase N — YouTube Direct + True Multistreaming

Date: 2026-11-23. Status: N1 API + N2 ENGINE IMPLEMENTED (not
device-verified); N3–N6 DESIGNED, service/UI/dashboard integration
pending. Nothing here claims a working multistream until a real
broadcast is created/selected, bound, and streamed to alongside
Manual RTMP on device.

## N1 — YouTube Direct control plane (implemented)

`direct/YouTubeDirectApi` (pure, harness-tested): the official
YouTube Data API v3 live lifecycle — `liveBroadcasts.list`,
`liveBroadcasts.insert`, `liveStreams.list`, `liveStreams.insert`,
`liveBroadcasts.bind`, `liveBroadcasts.transition`, plus a
`getBroadcast` ingestion-state monitor.

- Authorization REUSED: the existing Play-services supplier mints
  the token; the already-granted `youtube` scope covers
  insert/bind/transition (lists need only `youtube.readonly`).
  No new OAuth flow, no new scopes, no backend.
- Phase-1 lesson applied: list calls use the single `mine=true`
  filter; eligibility (ready/testStarting/testing/liveStarting/
  live; complete/revoked excluded) filters client-side.
- Quota (documented values, pinned in tests): list 1, insert 50,
  bind 50, transition 50. Call sites spend from the shared
  day-capped ledger BEFORE calling. A full
  create-broadcast + create-stream + bind + go-live cycle costs
  ~200 units against the 10,000/day project budget — affordable
  alongside chat, but the session layer must still surface
  `quotaExceeded` honestly.
- `insertBroadcast` requires the API-mandated ISO-8601
  `scheduledStartTime` (the UI supplies "now" for go-live-now).
- Stream keys are key material: memory-only, redacted toString,
  never logged, persisted only via the Keystore vault.
- Account eligibility (verified channel, live enabled, good
  standing) is account-side and cannot be pre-checked; API
  errors (`liveStreamingNotEnabled`, `forbidden`, …) propagate
  with reasons for honest UI surfacing. Do NOT claim YouTube
  Direct works until the N-device gate below passes.

Pending (next): `YouTubeDirectSession` (token + ledger + state
machine), Stream-page broadcast select/create UI (title,
description, privacy, readiness), and wiring the retrieved
ingestion address + key into the engine as an output.

## N2 — Engine (implemented, single-output mode)

Library audit (RootEncoder 2.8.1 sources): `GenericStream` holds
ONE `RtmpClient` and one `connectedType` — true multistreaming
is impossible with it. Two engine instances would mean duplicate
encoding + a second MediaProjection consumer: rejected.

Implemented instead: `capture/MultiRtmpStream : StreamBase`
(the same seam `GenericStream` uses — engine preserved, not
replaced) with TWO `RtmpClient`s over the ONE shared video +
audio encoder:

- `startStream(url)` / `stopStream()`: primary output lifecycle
  (owns the shared encoder lifecycle, as before).
- `startSecondaryStream(url)` / `stopSecondaryStream()`:
  attach/detach while the encoder runs.
- `DualRtmpStreamClient`: config fans out to both; telemetry
  getters report the primary (M6 health semantics preserved);
  `reTry` stays primary-only with a separate `reTrySecondary`.
- Isolation evidence (audited `BaseSender.sendMediaFrame`): a
  disconnected client drops sends as a no-op; a stalled client
  sheds through its own bounded queue with per-client drop
  counters. One destination cannot OOM, block, or corrupt the
  other. Each client also has its own `ConnectChecker`.
- Migration: the service now constructs `MultiRtmpStream` with
  the existing primary checker; the secondary checker records
  diagnostics only and never touches recovery/status/retry.
  With only the primary connected, behavior is identical to
  the previous `GenericStream` (same encoder path, one
  client, same checker, primary telemetry). Pinned by
  `MultiStreamStructureTest` (subclass seam, exactly two
  clients, fan-out call sites, service construction,
  recorder-only secondary).

## N3–N6 — Pending design (next implementation slice)

- N3 independent lifecycle: per-output state (YouTube:
  auth/broadcast/binding/connection/ingestion/lifecycle;
  Manual: config/connection/health), independent retries,
  never silent-switch. State model + service commands.
- N4 destination UI: selectable YouTube Direct + Manual RTMP
  cards (multi-select), pre-start "will stream to" summary,
  incomplete-config blocking. Extends the `StreamDestination`
  model to a SET of active outputs (single-select preserved
  as the default).
- N5 floating live dashboard: overall status, elapsed time,
  per-output status, real YouTube viewer count (unavailable
  state when absent — never fabricated), recent chat +
  replies + new-message indicator, expanded/compact/
  minimized states, dismiss-safe (service owns the session).
- N6 bandwidth/recovery/thermal: combined-bitrate warnings
  (measured, never estimated capacity), failure-isolation +
  reconnect drills, long-duration runs.

## N-device gates (all open, S25 required)

1. YouTube Direct: create broadcast + stream, bind, go live,
   verify on YouTube; select-existing flow; transition to
   complete; quota/eligibility error surfacing.
2. Dual output: YouTube + Manual RTMP simultaneously; kill
   one (bad key / airplane-toggle) and prove the other
   survives; independent retry; combined-bitrate behavior.
3. Dashboard: per-output status truthful; viewer count real
   or unavailable; chat round-trip; dismiss/reopen safety.
4. Long run: 2-hour dual stream — stability, A/V sync,
   thermal, battery.
