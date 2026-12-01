# Phase N — YouTube Direct + True Multistreaming

Date: 2026-11-23. Status: N1–N6 IMPLEMENTED (not
device-verified); N-device gates open. Nothing here claims a
working multistream until a real broadcast is created/selected,
bound, and streamed to alongside Manual RTMP on device
(commits `01f2514` pure layer, `06e769f` Android layer,
`abf9800` structure pins; harness 1332/0, 93 classes).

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
  day-capped ledger BEFORE calling. Provisioning reuses when
  possible: best case 52 units, worst case 152.
- `insertBroadcast` requires the API-mandated ISO-8601
  `scheduledStartTime` (the UI supplies "now" for go-live-now).
- Stream keys are key material: memory-only, redacted toString,
  never logged, persisted only via the Keystore vault.
- Account eligibility (verified channel, live enabled, good
  standing) is account-side and cannot be pre-checked; API
  errors (`liveStreamingNotEnabled`, `forbidden`, …) propagate
  with reasons for honest UI surfacing. Do NOT claim YouTube
  Direct works until the N-device gate below passes.

N1 session/UI completion is implemented under N3 below.

## N2 — Engine (implemented; dual behavior added in N4)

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
- At N2, the service constructed `MultiRtmpStream` with the
  existing primary checker while the secondary checker recorded
  diagnostics only. With only the primary connected, behavior is
  identical to the previous `GenericStream` (same encoder path,
  one client, same checker, primary telemetry).
- N4 evolution: the secondary branch is now live (own callback
  router, recovery driver, retry budget, health monitor, startup
  deadline, confirmation). Non-terminal secondary callbacks
  republish the current aggregate message unchanged; terminal
  secondary failures fail only the output. The N2
  recorder-only pin was therefore retargeted to the implemented
  secondary-seams contract, not deleted.

## RootEncoder 2.8.1 file audit (durable record)

The N-cycle audit fetched the published 2.8.1 library sources and
checked the paths N4 relies on. The fetched files were ephemeral;
these conclusions are the durable record:

- The primary/secondary split is per-client at the sender and
  queue layers. A disconnected output is a send no-op; a stalled
  output sheds through its own bounded queue and per-client drop
  counters. Shared encoder packets do not create a shared failure
  domain at the socket layer.
- Encoder codec configuration enters each client through
  `setVideoInfo(SPS/PPS/VPS)`. `MultiRtmpStream.onVideoInfoImp`
  forwards the emitted configuration to both clients. The service
  attaches the secondary immediately after the primary
  `startStream`, before encoder output begins, so both configured
  outputs receive the emitted configuration in the implemented
  flow.
- The library requests a keyframe on `reTry` but not on an initial
  `connect`. The service therefore requests one shared-encoder
  keyframe after secondary `CONNECTED`/`RECOVERED` so a newly
  attached output does not wait a full I-frame interval for its
  first picture.
- Codec-configuration replay is deliberately absent: the app does
  not cache and re-supply SPS/PPS for an output attached after
  configuration emission. No implemented flow does that; if a
  future flow detaches/reattaches an output mid-session, it must
  add configuration replay before claiming support.
- Retry behavior stays library-official: bounded attempts through
  `setReTries` + `reTry`/`reTrySecondary`; capture, encoder,
  mixer, and MediaProjection are untouched by socket recovery.

## N3 — YouTube Direct lifecycle (implemented)

Implemented in `01f2514` + `06e769f`, not device-verified.

- `DirectLifecycle`: pure session reducer —
  `IDLE → PROVISIONING → READY → GOING_LIVE → LIVE → COMPLETING → IDLE`,
  with `FAILED` only from provisioning. Transition failures are
  warnings; provisioning failures are fatal before projection.
  The RTMP key never enters lifecycle state.
- `DirectProvisioning`: conservative reuse-or-create —
  reuse an idle stream, reuse an unbound streamable broadcast,
  otherwise insert, then bind. It never rebinds a bound broadcast
  (never steals another session's ingest). Broadcast privacy is
  validated (`private`/`unlisted`/`public`); inserts fall back to
  private only through the API-layer validator.
- Provisioning runs on `MGS-Provision`, off the main thread:
  silent token → quota-guarded provision → projection. Failure
  reports the mapped reason and never requests projection. Denied
  consent clears the provisioned endpoint; handoff clears it after
  the service intent is built; activity destruction cancels the
  worker so no stale handoff can fire after recreation.
- Manual RTMP remains independent: no Google account, same
  validation/vault behavior. DUAL requires both legs.
- `DirectQuota`: separate 1,000-unit/day control-plane guardrail
  shared by provisioning/transitions/stats. Spend-before-call;
  API `quotaExceeded` remains authoritative.
- `DirectErrors`: AUTH/QUOTA/ELIGIBILITY/NETWORK/REQUEST/UNKNOWN
  taxonomy with retryability and user-action wording. Eligibility
  failures point at YouTube Studio; quota failures name the daily
  reset and preserve already-provisioned keys.
- Control-plane hardening in the service is best-effort:
  live on first confirmed frames, complete on stop, stats poll at
  1 unit every 20 seconds. Control-plane failures land in diagnostics and
  dashboard warnings, never in session teardown.
- Reuse is automatic and conservative; there is no manual
  broadcast picker. The N-device gate must therefore verify
  reuse-or-create behavior, not a picker that does not exist.
- Stats-mapping caveat: the service currently polls
  `videos.list` with `EXTRA_DIRECT_VIDEO_ID` when present and
  otherwise falls back to the broadcast id. No producer yet sets
  the explicit video id, and the `DirectLifecycle.VideoId` late-fill
  seam has no Android caller. The N-device gate must confirm that
  the fallback resolves to the live video's statistics before the
  viewer-count path is called proven.

## N4 — Modes and independent dual outputs (implemented)

Implemented in `01f2514` + `06e769f`, not device-verified.

- Modes: `YOUTUBE`, `MANUAL_RTMP`, and `DUAL`. DUAL is an explicit
  mode, not an arbitrary output set: one Start, one capture, one
  shared video/audio encoder, one A/V packet stream, two
  independent RTMP outputs. YouTube is primary and Manual RTMP is
  secondary in dual mode.
- Shared media: both outputs receive the same encoded A/V packets
  from the running encoder. That is packet-level coherence, not a
  measured lip-sync offset; no output-specific A/V delay is
  measured or corrected.
- Independent state: per-output connection state, confirmation,
  reconnect budget, startup deadline, bitrate, drops, health, and
  retry scheduling. Secondary STOP effects fail the secondary
  output only. A failed primary can fail over to the live secondary
  instead of stopping; the session ends only on explicit stop,
  invalid setup, single-output exhaustion, or exhaustion of the
  last live-capable output in dual mode.
- Never silent: an invalid configured secondary refuses the whole
  start loudly; output failures name the failed leg and the
  surviving leg; retries show attempt counts and delays.
- Startup/retry bounds: 25s startup bound per output, 5 attempts
  per failure episode, 2s/4s/8s/16s/30s deterministic backoff,
  120s overall episode bound. Deadlines are output-scoped.
- Aggregate truth: `OutputAggregate.combine` reports whether
  anything is live, whether anything remains live-capable, and a
  one-line per-output dashboard string. Single-output behavior is
  unchanged.
- Destination UI implements the mode contract directly: linked
  YouTube selection, manual setup, dual selection, title/privacy
  only when YouTube is selected, provisioning status, and an
  honest GO LIVE gate. Incomplete configuration blocks with the
  exact missing requirement.

## N5 — Floating dashboard (implemented)

Implemented in `06e769f`, not device-verified.

- Three surfaces, one creation site each: bubble, compact
  dashboard, full panel. Visibility toggles only; no duplicate or
  stale windows.
- Compact dashboard: status, outputs line, requested/applied/
  measured bitrate, Stop, and expand. Full panel keeps existing
  bitrate/chat/speaker/stream-audio/stop/minimize/close behavior
  and adds a measured session section: outputs/retries, bitrate
  triple + ABR proof, drops/fps, watch/chat counts, device vitals.
- Auto-open: the first confirmed connection of a session raises
  the compact dashboard once per session, never against an
  explicit user hide and never over the open full panel. A
  restored live session reopens compact rather than the bare
  bubble.
- Dismiss-safe and service-owned: hiding/minimizing/closing the
  overlay never stops the stream. Drag-to-dismiss removes overlay
  views while live and stops only the idle overlay service. Bubble
  tap reopens compact while live/starting and the full panel while
  idle.
- Chat scope is unchanged: the existing overlay chat controller
  and Studio status surfaces remain the chat UX. N5 adds dashboard
  counts and preserves chat; it does not add reply threading or an
  unread indicator.

## N6 — Measurement, governor, audio, notification (implemented)

Implemented in `01f2514` + `06e769f`, not device-verified.

- Measurement truth: requested bitrate (manual ceiling), applied
  bitrate (encoder truth), measured bitrate (smoothed socket-
  accepted throughput), per-output drops, per-output reconnect
  counts, encoder fps, encoder/sender/network progression flags,
  queue/congestion behavior, and control-plane poll timestamps.
  Existing profile options are preserved; the manual bitrate is
  both the clamp authority and the ABR ceiling.
- Governor: `SustainableAbrPolicy` is the only automatic bitrate
  control. It follows measured delivered throughput only. Down
  needs measured throughput below 85% of applied for 3 watchdog
  samples (~15s); up needs 125% headroom for the next rung for 12
  samples (~60s); cooldown is 20s after a down move and 90s after
  an up move; manual changes re-arm. Invalid signals — unconfirmed
  session, open reconnect, interrupted/recovering capture, quiet
  encoder — hold and reset streaks. Moves are one ladder rung and
  use the shared on-the-fly setter; the adjust path contains no
  prepare/release/restart.
- Proof and fallback: every applied move carries a reason string
  shown as "Last change" plus diagnostics. Governor off, invalid
  signal, or profile floor means hold/applied-manual: the encoder
  keeps a known rate rather than hunting.
- Stats honesty: concurrent watchers and cumulative views are
  separate; absent concurrent reads as "counting…", absent stats
  read as unavailable, and the poll age is shown. The service polls
  once per minute after an initial delayed poll; the stats worker
  cannot stop RTMP.
- Audio independence: stream-audio mute silences the whole mix;
  mic mute zeroes only the ProcessedMix microphone leg in both the
  mixer path and the mic-only direct path. GAME mode has no mic
  leg, so the mic toggle honestly refuses there. The local speaker
  toggle never affects the stream.
- Notification: reconnect-preserved wall-clock chronometer,
  current status text, aggregate outputs line, destination labels,
  expanded BigText view, open action, and Stop.
- Restore: dashboards re-read persisted outputs/bitrate/ABR/mic/
  fps/epoch/stats truth after recreation instead of inventing
  fresh state.

## N6 measurement gaps (explicit)

- GPU load/clock: unavailable (no public API; OEM-only).
- SoC temperature: unavailable; battery temperature is measured
  but labeled as battery temperature, not SoC temperature.
- End-to-end A/V sync offset: unmeasurable client-side; encoder
  fps, audio-capture state, and queue/drop behavior are shown as
  proxies and labeled as such.
- CPU share: estimated from `/proc/self/stat` deltas and tagged
  `≈`; short windows and multithreaded load can exceed 100%.
- YouTube ingest and viewer-side health: not visible to the app;
  confirm in YouTube Studio.
- Self-view: watching your own stream from the same account does
  not reliably count as a viewer; concurrent counts are delayed
  server-side and exclude discounted views. The UI says delayed and
  shows poll age.
- No capacity claims are made from estimates. Combined-bitrate
  behavior is observed per-output output, not predicted.

## N-structure pins (implemented)

`abf9800` adds `PhaseNStructureTest` (11 pins): secondary output
independence, keyframe-on-attach, primary failover order, 17-dashboard-extra
end-to-end flow, independent mic-mute paths, notification chronometer/
destinations/Stop, off-main provisioning plus key clearing, best-effort
transitions/stats, dismiss-safe compact ownership, watchdog-only governor
ticks, and transport/auth reuse.

Four older pins were retargeted because the implemented N contracts
explicitly supersede their earlier assumptions:

- Phase M no-ABR → governor-gated ABR only, through the single
  shared applier, with no re-prepare/restart.
- N2 secondary records-only → secondary-seams-only:
  message-preserving republish plus output-scoped failure.
- Interruption gate count 2 → 3, adding anchored governor-validity
  freezing while capture is interrupted.
- Activity onDestroy banned → session-safe onDestroy containing
  only provision cancellation, with no stop signal.

## N-device gates (all open, S25 required)

1. YouTube Direct: reuse-or-create broadcast + stream, bind, go
   live, verify on YouTube; confirm the stats video-id fallback;
   transition to complete; quota/eligibility error surfacing.
2. Dual output: YouTube + Manual RTMP simultaneously; kill
   one (bad key / airplane-toggle) and prove the other
   survives; independent retry; combined-bitrate behavior.
3. Dashboard: per-output status truthful; viewer count real
   or unavailable; chat round-trip; dismiss/reopen safety.
4. Long run: 2-hour dual stream — stability, A/V sync,
   thermal, battery.

## Post-N audit (2026-11-23; code-verified, NOT device-verified)

Implemented on `arena/239daa25-mobilegamingstreamer` (`a3d5902` +
fixes; harness 1386/0; Android CI `45179644356` green; PR #2 OPEN).

- Connecting stuck (gate-3 setup path): an armed YouTube link
  nobody completes posted CONNECTING forever on Settings, Stream,
  overlay, and Scenes. Now bounded everywhere — provider link
  watchdog (180s), manager-routed completions with
  stopped-provider revival, a 60s `authorize()` watchdog, and
  disarm-on-open-failure at all four sign-in entries; a grant
  landing late still wins.
- Stats video source (gate 1): the broadcast id IS the video id
  (official Live Streaming API: one resource, one shared ID —
  verified against the docs). Provisioning now records it
  explicitly (`Provisioned.videoId`), the handoff carries it
  (`EXTRA_DIRECT_VIDEO_ID`), and the poll prefers it; the
  broadcast id remains as the documented fallback. No extra quota.
- Dashboard truth (gate 3): concurrent/cumulative unchanged
  (independent, honest unavailable, poll age); elapsed
  (`formatSessionElapsed`) and chat-this-session (`sessionChatLine`,
  exact counters) added to the Stream dashboard, and a
  watching/chat/elapsed mini-line added to the overlay compact.
- Overlay layers (gate 3): Layer 1 (compact dashboard) accepted
  with the mini-line; Layer 2 (automatic translucent incoming-chat
  cards: 3 visible / 8 queued, 8s auto-dismiss, draggable +
  persisted, tap opens Stream Controls, hidden while the panel is
  open) added beside the untouched MGS Stream Controls.
- Dual/audio (gates 2–4): independence, exhaustion-gated stop,
  frames-only live transition, mic-leg gain, single-applier ABR,
  and the notification chronometer re-verified in code; no changes.

Device drills added to the gates: Connecting stuck-drill
(airplane/cancel mid-link, then retry), stats/elapsed/chat line
checks, Layer-2 cards during live gameplay, and the dual
kill-one-leg drill — all on the user's S25 Ultra.
