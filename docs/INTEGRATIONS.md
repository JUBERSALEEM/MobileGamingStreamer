# Accounts & Integrations

Live-chat account integrations for Mobile Gaming Streamer: what is
implemented today, what was researched for the future, and what was
rejected. Research date: 2026-11-23. Platform APIs change — re-check
the linked official docs before implementing anything listed here as
coming soon.

Principles: no duplicate OAuth flows, no second token stores, no new
Google scopes to make a screen look complete, no mandatory backend,
no paid services. Free developer registration never implies
unlimited free API access (YouTube's 10,000-units/day quota is the
in-house example).

## Implemented

### YouTube — live chat (read + send)

- Flow: Google Play Services `AuthorizationClient` (`YouTubeAuthActivity`
  for the first grant's account picker + consent; silent re-authorize
  afterwards, including hourly renewal mid-stream).
- Scopes: `youtube.readonly` (resolve broadcast + read chat),
  `youtube` (send chat). No other Google permissions are requested.
- API: official YouTube Data API v3. Chat receive uses the TLS/gRPC
  `liveChatMessages.streamList` method by default (5 published units per
  call); YouTube documents short-lived server closes and resume via the
  latest `nextPageToken`. A clean close is treated as normal and selects
  REST `liveChatMessages.list` fallback, paced at a **180-second local
  minimum** (longer server `pollingIntervalMillis` and retry delays win).
  Bounded gRPC recovery probes keep fallback active until a data-bearing
  connection has remained stable for 30 seconds from its first page.
  Published costs are 1 unit per `channels.list`/`liveBroadcasts.list`,
  5 per `liveChatMessages.list`/`streamList`, and 20 per `insert`.
  Costs are local estimates, not Google project-usage receipts; the
  persisted chat partition is capped at 8,400 estimated units/day,
  with separate Direct control/stats partitions and planning headroom. A real `quotaExceeded`
  response is authoritative and terminal-for-the-day. See
  [six-hour estimate and source reconciliation](SIX_HOUR_API_USAGE.md),
  [official quota calculator](https://developers.google.com/youtube/data/determine_quota_cost),
  and the official [streamList reference](https://developers.google.com/youtube/data/reference/rest/v3/liveChatMessages/streamList).
- Storage: nothing token-shaped is persisted. The grant lives in the
  user's Google account; access tokens live in Play services' cache
  plus provider memory. Disconnect drops the in-memory token, clears
  the Play services cache entry, and stops the provider.
- Identity: a best-effort `channels.list(mine=true)` call (1 published
  unit per call) fetches the own-channel title after a grant; a failed
  lookup is retried no more often than every 10 minutes. The title lives
  in provider memory plus a memory-only bus note and is shown on the Stream destination card
  only while the grant is genuinely authorized (the note can linger
  past an unlink, so auth state — not the note — gates display).
- OAuth repair (2026-11-23): chat resolve used to fail with
  `400 incompatibleParameters` because `liveBroadcasts.list` combined
  `mine=true` with `broadcastStatus=active` — YouTube's filters are
  alternatives, not combinable. The fix resolves with the single
  `mine=true` filter and picks the live chat client-side (live, then
  liveStarting, then any item with an id). Request-shape errors are
  surfaced as request problems, never as re-auth prompts.
- Entry points: Settings → Accounts & Integrations, the Scenes home
  live-chat panel, the floating overlay, and the Stream page's
  destination card. All four drive the one process-wide
  `ChatSessionManager` through the same link/unlink calls, so they
  always agree. No second OAuth flow, no second token store.

### Twitch — live chat (read + send) + viewer count

- Flow: RFC 8628 device-code flow. The user pastes a Twitch Developer
  Client ID once (free registration: dev console → Applications →
  Register Your Application; Client IDs are public, no secret is
  needed for this flow — see [Register Your App](https://dev.twitch.tv/docs/authentication/register-app/));
  CONNECT issues a code, the user approves it at the shown
  verification URI, the provider polls and stores the grant.
- Scopes: `chat:read chat:edit` (see `TwitchChatApi.SCOPES`).
- API: `id.twitch.tv/oauth2/device` + token/validate endpoints,
  Helix for identity/viewers, IRC for chat. Viewer count polls at most
  every 60s (`VIEWERS_POLL_MS`).
- Storage: the token bundle is encrypted with an Android Keystore
  AES-GCM key and kept in app-private storage (`SECRET_TWITCH_TOKENS`).
  Disconnect wipes the bundle and stops the provider.
- Entry points: same three surfaces as YouTube, same shared manager.

## Coming soon (researched, not implemented)

Cards on the Accounts page render from `ComingSoonCatalog` with no
buttons and no click handlers — they cannot start OAuth. Each entry
below names the official docs and the honest capability picture.

### Kick — under evaluation

- API + docs: Kick Public API at `api.kick.com`, OAuth 2.1 sign-in
  on `id.kick.com`, official docs at https://docs.kick.com (verified
  2026-11-23: "KICK's Public API", public changelog through 2025).
- Developer registration: self-serve app management in the Kick
  developer dashboard (the docs changelog lists app CRUD). Free; any
  review step is unverified — confirm in the docs before promising.
- OAuth scopes (13 published): `user:read`, `channel:read`,
  `channel:write`, `chat:write`, `events:subscribe`,
  `moderation:ban`, `moderation:chat_message:manage`, channel-reward,
  KICKs and ads scopes ([API guide](https://repostit.io/kick-api-guide/),
  [Kick API explained](https://kickbot.com/docs/api/start/kick-api)).
- Chat sending: SUPPORTED — `POST /public/v1/chat` with `chat:write`
  (500 chars, user or bot), plus reply support.
- Chat reading: NOT backendless — received chat arrives only over
  `events:subscribe` server webhooks ([guide](https://repostit.io/kick-api-guide/)).
  There is no REST poll endpoint, so an on-device-only app cannot read
  Kick chat without a hosted webhook receiver (which this project does
  not operate). Third-party Pusher-WebSocket readers exist but are
  unofficial and must not be presented as the integration.
- Viewer count: SUPPORTED — `GET /livestreams` and `GET /channels`
  expose viewer counts (per the official changelog).
- Stream management: PARTIAL — `channel:write` updates title/category/
  tags; `streamkey:read` reads the stream URL/key (handle with the same
  care as any stream key).
- Quota/paid: no published free-quota bucket was found; endpoints are
  rate-limited (429 retry documented by third parties). No paid tier
  was found, but limits are at Kick's discretion. RTMP ingest to Kick
  is unaffected by all of the above.

### Facebook Live — under evaluation

- API + docs: Live Video API + Graph API comments/SSE, official docs
  under developers.facebook.com ([Interacting with Viewers](https://developers.secure.facebook.com/documentation/live-video-api/interact-with-viewers),
  [Live Comments SSE](https://developers.facebook.com/docs/graph-api/server-sent-events/endpoints/live-comments/?locale=ar_AR)).
- Developer registration: free Facebook app; production use needs App
  Review for the required permissions, and business verification may
  apply. Registration being free does not mean the review is waived.
- OAuth/permissions: Page-scoped model — reading and publishing live
  comments needs the appropriate Page permissions granted through a
  reviewed app. Exact permission set must be re-confirmed at
  implementation time (Meta renames these).
- Chat reading: SUPPORTED — poll `GET /{live-video-id}/comments` every
  few seconds, or subscribe to real-time comments over Server-Sent
  Events at `streaming-graph.facebook.com/{live-video-id}/live_comments`.
- Chat sending: SUPPORTED with permission — publishing a comment on the
  live video object (permission-gated, Page identity).
- Viewer count: SUPPORTED — the LiveVideo `live_views` field.
- Stream management: SUPPORTED with review — LiveVideo create/update.
- Quota/paid: no separate paid tier; Graph API platform rate limits
  apply. Limitations: review overhead, Page-token model (personal
  profiles are second-class here), a Facebook Login SDK dependency for
  Android sign-in, and Meta's history of deprecating Live API surface —
  re-verify availability before building.

## Evaluated and rejected

### TikTok LIVE — no card

TikTok offers no public official API for reading livestream chat; the
ecosystem is unofficial scrapers that wrap the site's internal Webcast
protocol ([TikTok-Live-Connector FAQ: "TikTok does not offer a public
official API for reading livestream events"](https://github.com/zerodytrash/TikTok-Live-Connector)).
Depending on an undocumented protocol risks breakage and account/ToS
trouble, so TikTok is documented here and NOT listed as coming soon.
Revisit only if TikTok ships an official developer API. (RTMP ingest
to TikTok via a stream key is a separate, unaffected path.)

### Rumble — no card

No public chat API was found (RTMP ingest only; chat lives on Rumble
pages with no documented third-party read/send surface). Revisit only
if Rumble publishes one.

## Stream destinations (unified model)

The Stream page and Settings share one `StreamDestination` model
(`NONE`, `YOUTUBE`, `MANUAL_RTMP`) with one pure policy object
(`StreamDestinationPolicy`): manual validation, first-run default
(existing working setups stay on Manual RTMP — never a silent
switch), persisted selection + server, and the GO LIVE gate. The
gate blocks `NONE` (pick first), always blocks `YOUTUBE` (see the
verdict below), and blocks Manual RTMP until the server URL and key
are valid — with the exact reason shown above a disabled GO LIVE.
The flow re-checks the gate before starting (defense in depth), and
no error path ever changes the selection. Chat authorization lives
in the chat stack, not the destination store, so unlinking chat can
never erase the manual RTMP setup.

### YouTube broadcast verdict — NOT supported (audited 2026-11-23)

The app has no YouTube broadcast creation or selection: no
`liveBroadcasts.insert`/`liveStreams` wiring, no bound-stream
lifecycle, and no UI for picking a broadcast — the YouTube grant
covers live chat only. The Stream YouTube card therefore links the
account for chat but is never offered as a stream target, and the
Settings card is labelled chat-only. To stream to YouTube today,
select Manual RTMP and paste the server URL + stream key from
YouTube Studio (RTMP ingest is the supported path and needs no
extra API scopes, no backend, and no paid service). Real in-app
YouTube broadcasting would additionally need broadcast/stream
lifecycle UI plus the already-held `youtube` scope used against the
insert/bind endpoints — not implemented, not claimed.

## Privacy note

Linking an account grants the app provider-side data access under the
listed scopes (YouTube: live-chat read/send on your broadcasts;
Twitch: chat read/send + viewer counts). The in-app Privacy Policy
(`ProductPages.PrivacyText`) and `docs/privacy-policy.html` describe
the current flows; extend them — never silently — if a new platform
is added.
