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
- API: official YouTube Data API v3 (`liveBroadcasts.list` resolve,
  `liveChatMessages.list` poll honoring `pollingIntervalMillis` over a
  5s floor, `liveChatMessages.insert` send). Quota: 1 / 5 / 20 units;
  every spend goes through a persisted day-capped ledger (default cap
  10,000 units/day); `quotaExceeded` is terminal-for-the-day.
- Storage: nothing token-shaped is persisted. The grant lives in the
  user's Google account; access tokens live in Play services' cache
  plus provider memory. Disconnect drops the in-memory token, clears
  the Play services cache entry, and stops the provider.
- Identity: the app never fetches the channel/user identity, so the
  UI reports "Connected" without naming an account. Showing a channel
  name would need a new API call — not added.
- Entry points: Settings → Accounts & Integrations, the Scenes home
  live-chat panel, and the floating overlay. All three drive the one
  process-wide `ChatSessionManager`, so they always agree.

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

## Privacy note

Linking an account grants the app provider-side data access under the
listed scopes (YouTube: live-chat read/send on your broadcasts;
Twitch: chat read/send + viewer counts). The in-app Privacy Policy
(`ProductPages.PrivacyText`) and `docs/privacy-policy.html` describe
the current flows; extend them — never silently — if a new platform
is added.
