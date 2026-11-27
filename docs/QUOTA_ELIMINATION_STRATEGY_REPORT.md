# MGS — STREAMLABS-STYLE INTEGRATION, YOUTUBE QUOTA ELIMINATION, CHAT TRANSPORT & STREAM RELIABILITY — ENGINEERING REPORT

Date: 2026-11-25 · Branch `arena/335c0c6e-mobilegamingstreamer`
Cycle start: `c987214` (verified clean tree, both CI workflows green) · Implementation commit: `a34fd9a` · Report commit: see `git log`.

Evidence labels used throughout: **VERIFIED** (code, test, CI, or official documentation), **OBSERVED** (directly measured during execution), **ESTIMATED** (arithmetic from stated assumptions), **PROPOSED** (recommended, not implemented), **UNVERIFIED** (not establishable here).

---

## 1. Exact repository HEAD and branch

- Branch `arena/335c0c6e-mobilegamingstreamer`, working tree clean, HEAD verified with `git log`/`git status` before any change. **[VERIFIED]**
- Commit history this cycle: `c987214` (start, matches the reported baseline) → `a34fd9a` (chat quota hardening + instrumentation) → report commit. The reported HEAD `c987214` was still current; CI on it was green at verification time. **[VERIFIED]**

## 2. Existing architecture summary (preserved, unchanged)

- Device-to-platform RTMP: the phone encodes and pushes RTMP directly to YouTube's ingest (Automated Direct mode with provisioning) or to any Custom RTMP endpoint. **No MGS backend, no video relay.** **[VERIFIED: source]**
- YouTube Direct GO LIVE chain (validation → auth → provisioning → consent → RTMP → LIVE) and the prior GO-LIVE fixes are untouched this cycle; regression tests stay green. **[VERIFIED: harness]**
- Floating dashboard (viewers, likes, comments/chat, total views, duration, stream health), Studio surfaces, auth, audio pipeline, 1440p60 encoder configuration: unchanged. **[VERIFIED: diff scope — 13 files, all quota/instrumentation-related]**
- Three independent systems preserved: RTMP engine / YouTube account+dashboard integration / floating dashboard.

## 3. Existing quota implementation audit (§5 of the task)

Inventory of MGS's quota accounting layers before this cycle **[VERIFIED: source inspection]**:

| Layer | File | Scope | Persisted | Day boundary |
|---|---|---|---|---|
| Chat guardrail | `ChatQuotaLedger` via `PrefsChatQuotaStore` (`mgs_chat_prefs`) | chat + chat-adjacent calls in the provider | yes (`youtube_quota_ledger_v1`) | UTC midnight |
| Direct guardrail | `DirectQuota` (`mgs_direct_prefs`, cap 3,000) | provisioning/transitions/stats polls | yes (`youtube_direct_ledger_v1`) | UTC midnight |
| Session display ledger | `YouTubeSessionTelemetry.SessionLedger` | stats + Studio discovery only | no (session-scoped; last-session units persisted separately) | n/a |

Findings and corrections:

1. **Undercount (defect, fixed):** the overlay's "YouTube API: N units this session" counted only stats+discovery — the chat provider's spend (the dominant consumer) was invisible in that line. Fix: a new honest second line "Today ≈ N units (device estimate)" (`EXTRA_STATUS_YT_DAILY_UNITS`), combining both persisted day guardrails + discovery units. **[VERIFIED: implemented + unit tested]**
2. **Double counting (checked, avoided):** stats polls are counted by BOTH the direct guardrail (pre-spend) and the session ledger (post-wire display). The new daily estimator adds chat-guardrail + direct-guardrail + discovery-only session units, deliberately excluding stats to avoid double counting. **[VERIFIED: construction + `theDailyEstimateCombinesBothGuardrailsAndDiscovery`]**
3. **Wire-reaching vs initiated:** the session ledger records only requests that reached Google (transport failures excluded; the stats path explicitly skips `Kind.NETWORK`). **[VERIFIED: source + prior-cycle pins]**
4. **Instrumentation gaps remaining (PROPOSED, not implemented):** per-request HTTP response code, retry counter, and foreground/background state are not yet ledger fields. Streaming-state is implicit: every session-ledger request occurs inside a bound session by construction. **[VERIFIED for what exists; PROPOSED for gaps]**
5. **Costs:** official-cost table pinned by `theDocumentedCostsMatchTheOfficialQuotaTable` and `quotaCostsMatchDocs`. **[VERIFIED: unit tests]**
6. **Day boundary:** both guardrails bucket by UTC midnight while Google resets midnight PT — the ledger may reset early and allow spend Google still counts against yesterday. Mitigation already in code: the API's `quotaExceeded` answer is always terminal-for-the-day and wins over any ledger. Kept; documented; PT alignment is a small future change. **[VERIFIED: source comments + PROPOSED change]**
7. The ledger explicitly presents estimates as estimates ("YouTube API: N units this session", "Today ≈ N units (device estimate)") — never as Cloud Console measurements. **[VERIFIED: UI strings]**

## 4. Full YouTube API endpoint inventory (current state)

**[VERIFIED: source]** — unchanged by this cycle (no new endpoints; `resolveLiveChatIdStrict` reuses the same `liveBroadcasts.list` request):

| Endpoint | Used | Mode | Purpose | Cost |
|---|---|---|---|---|
| `videos.list?part=liveStreamingDetails,statistics&id={cached}` | yes | Direct + Custom | ONE combined stats request (viewers, views, likes, actualStart/actualEnd) | 1 |
| `liveChatMessages.list?liveChatId&nextPageToken` | yes | provider worker | chat feed, server-paced ≥5s floor | 5 |
| `liveChatMessages.streamList` | **no** | — | see §6 | 5/call |
| `liveBroadcasts.list?part=snippet,status&mine=true&maxResults=10` | yes | chat resolve (idle strict / in-session fallback) + one-per-episode chat id | attach chat | 1 |
| `liveBroadcasts.list?broadcastStatus=active&mine=true&maxResults=50` | yes | Studio discovery (≤5/session) | dashboard attach | 1 |
| `channels.list?mine=true` | yes | per grant, in-memory | "connected as" | 1 |
| `liveChatMessages.insert` | yes | user sends chat | 20 |
| `liveBroadcasts.insert/bind/transition`, `liveStreams.insert` | yes | **Automated Direct only** | provisioning | 50 each |
| `search.list` | **never** | — | absent | — |
| Any mutation in manual RTMP mode | **never** | — | manual mode makes zero mutation calls | — |

## 5. Streamlabs-style integration comparison

Answers to the ten required questions are embedded per row. **[VERIFIED]** where marked; everything else **[UNVERIFIED]**.

| Option | Who fetches YouTube data | Whose quota/credentials | Push delivery | YouTube chat available | Stats available | Officially supported | Separate account link | Works with manual RTMP + Studio event | Terms allow overlay display | Cost at 100 / 1,000 / 10,000 users |
|---|---|---|---|---|---|---|---|---|---|---|
| **A. Native `list` polling (current)** | MGS app itself | MGS's credential project — ONE 10,000/day pool shared by ALL installations **[VERIFIED attribution model]** | no (server-paced poll ≥5s) | yes | yes | yes | no | yes | n/a (own data) | ~3 simultaneous chat-connected streamers exhaust one project's day pool (§12) |
| **B. Native `streamList` (gRPC)** | MGS app itself | same project | **yes** (server push) | yes | stats still via `videos.list` | yes — documented method + official demo guide | no | yes | n/a | ~5 units per connection; hundreds of streamer-hours/day per project (§12) |
| **C. Streamlabs Public API / Socket API** | Streamlabs' backend for THEIR app | Streamlabs' quota (limits unpublished) **[UNVERIFIED]** | socket push for THEIR event families | **not offered** — public API documents donations/merch/alerts events, not raw YouTube chat **[VERIFIED by docs search]** | no | Streamlabs API is official to Streamlabs; YouTube-chat-over-it is undocumented; their own YouTube OAuth broke in Apr 2025 **[VERIFIED: community reports]** | yes — Streamlabs account + YouTube link | unclear | **UNVERIFIED** | not viable for this use |
| **D. Social Stream Ninja** | Their extension/app does **browser page capture** of YouTube chat DOM, or user's own API creds | Their default project hits the same 10,000/day cap; "bring your own project" offered **[VERIFIED: their docs]** | websocket relay of captured messages | yes (via capture) | yes (subscriber stats polled ~5min ≈ 288 u/day) | their product; the YouTube ingestion is page capture = scraping — **banned by MGS constraints** | yes-ish (extension/session id; desktop app) | capture-based, but requires their browser/extension stack — **not viable on an Android-only phone workflow** | **UNVERIFIED** | their infra, no SLA; quota-bound the same way |
| **E. Hybrid (recommended)** | MGS app: `streamList` primary during sessions, `list` fallback; strict idle resolve | MGS's project | yes (B) with A fallback | yes | yes | yes | no | yes | n/a | ≈ B; fallback spend bounded |

Key structural fact the comparison forces: **a third-party relay does not create quota — it moves the same YouTube Data API consumption into the provider's project pool (shared across that provider's users) or back into the user's own project.** Only a push transport (`streamList`) actually reduces the number of billable calls. Neither Streamlabs nor Social Stream Ninja offers a compliant, Android-viable, YouTube-chat push for MGS. **[VERIFIED from their documentation]**

## 6. `liveChatMessages.streamList` — verified feasibility and quota accounting

Verified directly against the official reference page (fetched 2026-11-25, "Last updated 2026-11-12 UTC") and the official "Streaming Live Chat" guide:

- **Quota definition:** "Quota impact: A call to this method has a quota cost of 5 units." — **5 units is per CALL (per connection establishment), NOT for the connection's lifetime.** Every reconnect is a new billable call. The task's suspicion was justified: the earlier "5 units per connection (lifetime)" framing was wrong. **[VERIFIED: official wording]**
- **Mechanics:** server-streaming connection; recent history at connect; new messages pushed as posted; each response carries `nextPageToken` — after a disconnect, pass it as `pageToken` on the new connection to resume. **[VERIFIED]**
- **Errors/lifecycle:** gRPC `FAILED_PRECONDITION` = LIVE_CHAT_DISABLED / LIVE_CHAT_ENDED; `RESOURCE_EXHAUSTED` and the web-mode `403 rateLimitExceeded` fire when reconnecting "too quickly after the previous request" — bounded reconnect backoff is mandatory. **[VERIFIED]**
- **Auth:** OAuth 2.0 access token (API key also shown in the demo) — **no new scope beyond MGS's existing chat scopes**. **[VERIFIED]**
- **Client path:** the official guide demonstrates **gRPC only** (`stream_list.proto`, grpcio, channel-pooling for high load). A "When using web traffic to connect" error table exists, implying an HTTP-capable mode, but its protocol is undocumented — hand-rolling gRPC/gRPC-Web framing over MGS's dependency-free `UrlConnectionTransport` is **UNVERIFIED** territory and not attempted.
- **Compatibility:** adoption requires a gRPC Android dependency (Google-maintained grpc-kotlin/grpc-android). This is a dependency decision requiring approval — **PROPOSED, not implemented** (change control: no deps without justification and approval).
- **Not adopted this cycle:** the existing `list` pipeline remains; streamList is designed-in as the future primary transport with `list` as automatic fallback (§7).

**Quota projections (chat transport only, per session; ESTIMATED arithmetic — not measurements):**

| Horizon | `list` @ 5s floor (current, active chat) | `streamList` (1 connection + bounded reconnects) |
|---|---|---|
| 1 hour | 3,600 | ≈ 7–12 (connect 5 + resolve/identity ~2 + occasional reconnect 5) |
| 4 hours | 14,400 | ≈ 7–25 |
| 12 hours | 43,200 | ≈ 7–40 |
| 24 hours | 86,400 | ≈ 10–60 |

Assumptions: `pollingIntervalMillis` stays at the 5s floor for the whole horizon (worst case; the server often grants longer intervals, which lowers the `list` column); reconnects with exponential backoff (0–4 typical, up to ~11 across 24h on a flaky network); token mints are not quota. Idle fix (§9) reduces the non-session burn separately.

If streamList is not approved: the best compliant fallback is the **current `list` pipeline with the idle hardening shipped this cycle** (strict idle resolve + slow idle cadence + persisted daily guardrail caps + `quotaExceeded` terminal handling), accepting that an active chat still consumes ~3,600 units/hour.

## 7. Best recommended chat architecture

**[PROPOSED for streamList; the idle parts are IMPLEMENTED this cycle]**

1. **During a bound session (streaming):** `streamList` (gRPC) as primary once approved — 5 units per connection, push delivery, `nextPageToken` resume; on `rateLimitExceeded`/transport failure reconnect with the existing `ChatBackoff` ladder; fall back to `list` polling if the stream connection cannot be established. Chat failure remains isolated from RTMP (unchanged).
2. **Idle (no bound session):** strict live-stage resolve (no archived-chat attach) + 10-minute resolution cadence — **implemented and tested this cycle**. A genuinely-live broadcast (user streaming from Studio/another tool) still attaches and previews chat — that dashboard feature is preserved, at its real quota cost, capped by the persisted daily guardrail.
3. **Fallbacks everywhere:** missing/ended chat → honest state lines; quota exhausted → terminal-for-the-day; provider/YouTube outage → cached values + stale marker; RTMP never affected.

## 8. The 9,945/10,000 incident — status: REMAINS OPEN, MGS-side contributors identified and fixed

**Attribution limits (stated first):** the repo contains **no OAuth client id, project id, or project number constants** for YouTube (Play-services `Identity.getAuthorizationClient(...).authorize(...)` attributes scopes via package + signing identity, not a packaged client string). **[VERIFIED: exhaustive grep]** Therefore MGS's quota project cannot be identified from the codebase, and the Cloud dashboard the user showed **cannot be confirmed to be the project MGS bills**. Any of the following may also consume that project: other apps/tools using the same project's credentials, other OAuth clients or API keys, other people with access, or Google's reset-window alignment. **[UNVERIFIED — no Cloud Console access here]**

**MGS-side mechanisms found by this audit (code-verified before the fix):**

1. **Idle resolution ladder (was ≈60 units/h):** with no bound session and a chat surface visited (`startAll()` from Studio/Accounts/ChatStatusPanel), the worker re-attempted `liveBroadcasts.list` on the reconnect ladder capped at 60s — ~60 units/hour while the app sat open. **[VERIFIED: source]**
2. **Archived-chat attach (the 9,945 shape):** `pickLiveChatId` fell back to ANY broadcast with a `liveChatId` when nothing was `live`/`liveStarting` — including the **last completed** broadcast. An idle dashboard could resolve a dead chat and poll it at the server floor: **≈3,600 units/hour until `offlineAt` appears or the persisted daily guardrail halts at its cap.** A day-burn shape landing near ~9.9k units on a non-streaming day is arithmetically consistent (e.g., 1,988 × 5 + 5 × 1 = 9,945 exactly) — but that is **arithmetic consistency, not attribution**. **[VERIFIED: code path; attribution UNVERIFIED]**
3. **Genuine-live idle preview (by design):** while idle, a *live* broadcast's chat polls at the server floor by design (MGS as a chat dashboard for Studio-managed streams). Cost ≈3,600/h until the daily cap. **[VERIFIED: behavior; PROPOSED: optional idle cap as a product decision]**
4. **No polling while app closed:** worker threads die with the process. **[VERIFIED]**

**Fixes shipped this cycle (`a34fd9a`):** idle resolution now uses `resolveLiveChatIdStrict` (live/liveStarting only — archived chats are never attached while idle) and waits `IDLE_RESOLVE_DELAY_MS = 600s` (6 units/h max) instead of the 60s ladder, only for the "nothing live" case; recoverable errors keep the fast ladder. **[VERIFIED: unit tested, harness 2417/0, CI green]**

**Required follow-up (user action, cannot be done here):** in Cloud Console → YouTube Data API → Quotas/Metrics, compare the per-method breakdown for the day of the incident against MGS's on-device "Today ≈ N units (device estimate)" line (now displayed in the overlay). If the methods do not match MGS's shape (chat+list vs search etc.), the project is not MGS's or other credentials consumed it. The incident stays open until that comparison exists. **[PROPOSED / UNVERIFIED]**

## 9. Idle/background API request findings

| State | Before this cycle | After `a34fd9a` |
|---|---|---|
| App open, not streaming, chat surfaces not visited | 0 requests (worker not started) | 0 **[VERIFIED: start sites unchanged]** |
| App open, not streaming, chat/Studio/accounts panel visited | identity 1u per grant + resolution ≤60s ladder + possible dead/live-chat polling | identity 1u per grant + strict resolve on 600s cadence + live-chat preview only for genuinely-live broadcasts **[VERIFIED: tests]** |
| App backgrounded (process alive via overlay service) | worker continues at the above rates | same, at the reduced idle rates **[VERIFIED: no lifecycle stop added — behavior preserved]** |
| App closed | 0 (threads die) | 0 **[VERIFIED]** |
| After stream STOP | session unbinds (`bindChatSessionIfPresent(null)`) → worker idles on the ladder | idles on the 600s cadence **[VERIFIED]** |
| Overlay service itself | 0 API calls | 0 **[VERIFIED: grep]** |

The RTMP stats worker remains session-scoped (starts only with a broadcast session, dies with it) — structure pins unchanged. **[VERIFIED: harness]**

## 10. Actual versus estimated quota consumption

- MGS's ledgers produce **ESTIMATED** device-side figures: session units (stats+discovery), persisted daily guardrails (chat; direct control plane), and the new combined daily line. These are labeled as estimates in the UI. **[VERIFIED]**
- **OBSERVED** consumption against Cloud Console was NOT performable in this sandbox (no Google account, no device). The Console remains the only authority; MGS never claims its ledger equals the Console. **[UNVERIFIED — explicitly out of scope here]**
- Known estimator caveats: UTC-vs-PT bucket skew (conservative, documented); chat quota is recorded by the provider's guardrail while the direct guardrail covers provisioning/transitions/stats; OAuth refreshes are never counted (not quota). **[VERIFIED]**

## 11. Projections — 1 / 4 / 12 / 24 hours (ESTIMATED)

Per-session totals including connection-time one-offs (discovery ≤5, chat-id resolve 1–2, identity 1):

| Horizon | Chat = `list` @5s floor | Chat = `streamList` (proposed) | Stats NORMAL (60s) | Stats SAVER (120s) | Session one-offs | TOTAL typical |
|---|---|---|---|---|---|---|
| 1h | 3,600 | ≈5–15 | 60 | 30 | ≤8 | list ≈3.7k / stream ≈90 |
| 4h | 14,400 | ≈10–30 | 240 | 120 | ≤8 | list ≈14.7k / stream ≈300 |
| 12h | 43,200 | ≈10–45 | 720 | 360 | ≤8 | list ≈43.9k / stream ≈800 |
| 24h | 86,400 | ≈15–60 | 1,440 | 720 | ≤8 | list ≈87.9k / stream ≈1.5k |

The default project quota is 10,000 units/day: with `list` polling of an active chat, even a 4-hour stream can exceed the entire daily pool; with `streamList` a full day of streaming fits comfortably. Idle-state burn after this cycle: ≤6 units/hour (resolution) + chat preview of a genuinely-live broadcast (server-paced) — bounded by the persisted daily guardrail. **[ESTIMATED throughout]**

## 12. Scalability — 100 / 1,000 / 10,000 / 100,000 simultaneous streamers (ESTIMATED)

Separation first: registered users cost nothing (no MGS backend); daily active users cost nothing unless streaming; the API-consuming population is simultaneous chat-connected streamers + stats readers.

Worst-case per-streamer-day (1h stream): stats 60 + chat `list` 3,600 + one-offs ≈ **3,668 units**; with `streamList`: ≈ **73 units**; with stats MANUAL: subtract ~57.

| Simultaneous streamers | Current (`list`) — streamer-hours/day before the project's 10,000 units are gone | With `streamList` adopted |
|---|---|---|
| 100 | **~2–3** (10,000 ÷ ~3,700) — one project dies instantly | ≈130–150 streamer-hours/day per project; a 100-simultaneous fleet needs ~20–25 quota pools or a quota increase |
| 1,000 | impossible on a single default project | ~2 pools/day per 300 streamer-hours… fleet needs hundreds of pools or Google quota increases |
| 10,000 | impossible | requires Google quota-increase program (free, audit-based) or per-region credential pools; still no MGS video relay |
| 100,000 | impossible | same economics; the bottleneck is Google's quota allocation, not MGS infrastructure |

Bottleneck ranking **[VERIFIED structure, ESTIMATED numbers]**: (1) the credential project's 10,000/day pool shared by ALL installations — the single hard ceiling; (2) Google's per-user/per-project rate limits; (3) MGS infrastructure ≈ zero (device-to-platform RTMP; no relay servers to run). Honest conclusion: without `streamList` (or Google quota increases), the product supports a handful of simultaneous chat-connected streamers per day; with it, hundreds per project-pool, scalable further only via Google's quota program. No "unlimited users" claim is made.

## 13. Third-party integration costs and limitations

- **Streamlabs:** no YouTube chat over its public API; requires a Streamlabs account link; rate limits unpublished; their own YouTube OAuth broke for weeks in 2025 — adding them would put a critical dashboard feature behind a third party with a demonstrated fragility. **[VERIFIED: docs + community reports] Not adopted.**
- **Social Stream Ninja:** ingestion is browser page capture (scraping — excluded by MGS constraints); their default project hits the same 10,000/day cap; no SLA; desktop/browser stack required. **[VERIFIED: their docs] Not adopted.**
- **Verdict:** no third-party service adopted this cycle; none can honestly claim to remove YouTube quota. The only compliant quota-eliminator is a push transport from MGS itself (`streamList`).

## 14. Security and privacy assessment

- No new dependencies, no new scopes, no auth-flow changes, no credentials in logs/UI/reports (unchanged policy; tokens stay in the Keystore vault / memory). **[VERIFIED: diff scope]**
- The strict idle resolve reads the same `liveBroadcasts.list` payload MGS already fetches; nothing new is displayed or stored. **[VERIFIED]**
- The daily estimate reads MGS's own persisted ledger encodings (`dayBucket:spentUnits`) from MGS's own prefs — no user content involved. **[VERIFIED]**
- If `streamList` is adopted later: same OAuth scopes, same bearer transport to `youtube.googleapis.com:443` (TLS-only policy unchanged); the gRPC dependency must be reviewed for size/provenance before approval. **[PROPOSED]**

## 15. RTMP independence verification

- The existing RTMP-isolation structural test is untouched and green. **[VERIFIED: harness 2417/0]**
- This cycle's chat changes only pace resolution and pick which broadcast to attach to — no code path can start/stop/restart a broadcast; the telemetry object's design rule ("no branch can stop, start or restart a broadcast") still holds. **[VERIFIED: source + tests]**
- CI green on both workflows at `a34fd9a`. **[AGP build verified / Emulator verified: smoke only]**

## 16. Automated tests and results

- JVM harness: **2417 passed / 0 failed**, 212 classes (was 2413; +4 net new tests). Type: JVM unit tests (mixed Kotlin/JVM; Robolectric where present). **[VERIFIED]**
  - `idleResolveCadenceIsSlowAndDistinctFromReconnectLadder` — 600s idle cadence ≥ 10× the reconnect cap.
  - `strictPickAttachesOnlyLiveStageBroadcasts` — live/liveStarting attach; completed broadcast ignored; unstrict fallback still serves in-session attach (compatibility pinned).
  - `ledgerEntriesCarryTheirCause` — cause field recorded; blank causes never clobber.
  - `theDailyEstimateCombinesBothGuardrailsAndDiscovery` — sum correct; stale day buckets contribute zero; missing/garbled ledgers are honest zeros.
  - Provider flow fakes updated to include `status.lifeCycleStatus` (real API fidelity — `part=snippet,status` is hardcoded in the request); no assertion weakened.
- Idle/background behaviors are covered by the pacing/strict-pick tests + unchanged session-scoping pins. RTMP-during-dashboard-failure isolation remains pinned structurally. **[VERIFIED]**
- **[Physical-device verified: NOT PERFORMED]** — no claims beyond JVM/CI.

## 17. CI status

- `a34fd9a`: Development CI `45948684029` ✓ and Android Emulator Smoke Tests `45948684015` ✓ (build, signingReport, unit tests, lint, emulator smoke). **[VERIFIED]**
- No release, tag, or publication. **[VERIFIED]**

## 18. Physical-device tests still pending

- Samsung Galaxy S25 Ultra Tests A–F — **PENDING (no device in this environment).**
- Real YouTube Direct end-to-end — **PENDING.**
- Real Custom RTMP receiver end-to-end — **PENDING.**
- On-device comparison of the "Today ≈ N units (device estimate)" line against Cloud Console metrics — **PENDING** (required to close §8).

## 19. Exact files changed and commits created

**`a34fd9a` — "Chat quota hardening: idle cadence + strict live-stage resolve (no archived-chat polling), cause-tagged ledger entries, combined daily estimate in overlay"** — 13 files, +328/−16:

| File | Change |
|---|---|
| `chat/ChatBackoff.kt` | +`IDLE_RESOLVE_DELAY_MS` (600s) with rationale |
| `chat/YouTubeChatApi.kt` | +`resolveLiveChatIdStrict` + `pickLiveChatIdStrict` (live-stage-only pick) |
| `chat/YouTubeChatProvider.kt` | strict resolve when no session bound; idle cadence for the "nothing live" case; `lastResolveWasEmpty` flag |
| `chat/ChatAndroidWiring.kt` | `PrefsChatQuotaStore.KEY_LEDGER` made public for the daily estimate |
| `direct/YouTubeSessionTelemetry.kt` | +`cause` on ledger entries; +`combinedDailyUnits` estimator |
| `capture/RtmpBroadcastService.kt` | cause tags on 4 record sites; `ytDailyEstimateUnits()`; `EXTRA_STATUS_YT_DAILY_UNITS` |
| `overlay/FloatingControlService.kt` | "Today ≈ N units (device estimate)" footer line |
| `chat/ChatCoreTest.kt`, `chat/YouTubeChatApiTest.kt`, `direct/YouTubeSessionTelemetryTest.kt` | +4 tests |
| `chat/YouTubeAuthFlowTest.kt`, `chat/YouTubeChannelConnectTest.kt`, `chat/YouTubeSendRateTest.kt` | fake payloads made faithful to the real API shape |

Plus the report commit (this document). No other files touched; no RTMP/encoder/auth changes.

## 20. Recommended next implementation steps (ordered by priority)

1. **Adopt `liveChatMessages.streamList` (gRPC) as the in-session chat transport with `list` fallback** — 5 units per connection vs 3,600/hour polling; requires approving one Google-maintained dependency (grpc-kotlin/grpc-android); bounded reconnect backoff per the documented `rateLimitExceeded` behavior; same OAuth scopes. **[PROPOSED — the single biggest quota lever; needs approval before implementation]**
2. **Close the 9,945 incident with evidence:** on a device with the linked account, compare the overlay's daily estimate with Cloud Console per-method metrics for the same day; check which Cloud project MGS's Play-services identity actually bills (Play Console / Cloud Console). Until then the incident stays open. **[PROPOSED — user action required]**
3. **Decide the idle chat-preview policy:** an optional cap (e.g., 2,000 units/day for idle chat preview of genuinely-live broadcasts) — a product decision, costed at ≈3,600/h at the server floor. **[PROPOSED]**
4. **Ledger enrichment:** per-request HTTP response code, retry counter, foreground/background flag. **[PROPOSED]**
5. **PT-midnight bucket alignment** for both persisted guardrails (currently UTC — conservative under-spend only). **[PROPOSED, low risk]**
6. Physical S25 Ultra Tests A–F + real YouTube/real RTMP end-to-end when a device is available. **[PENDING — external]**

---

**Bottom line:** the broadcast never depended on the dashboard and still doesn't; this cycle removed the two worst idle quota burners (archived-chat attach and the 60s idle ladder), made the daily device-side estimate visible and honestly labeled, verified streamList's real quota definition (5 units per call — reconnects included), and established that no third-party integration can eliminate YouTube quota — only a push transport can. Streaming quality, RTMP behavior, and all user-facing features are unchanged.
