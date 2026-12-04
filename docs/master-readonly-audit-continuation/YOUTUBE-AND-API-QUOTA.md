# YouTube API calls, activation and quota investigation

**Status: PARTIAL. Production source calls traced below; no user/project API requests executed.** Current optional API activity does not meet owner's explicit-activation requirement. Existing code preserved.

## Manual-mode correction

RtmpBroadcastService.startDirectControlPlane:2976+ begins when directBroadcastId exists. First iteration uses FIRST_POLL_DELAY_MS=0 regardless ytStatsMode. Subsequent Manual returns null/parks1s waits unless quotaExhausted=true, which returns300000ms. setStatsMode interrupts worker; normal sleep InterruptedException falls through to poll without manual-pending check, allowing mode-switch-triggered optional call. Spend may refuse before wire: scheduled attempt != guaranteed HTTP request. No directBroadcastId -> this worker returns without stats. These are three specific call paths, not just five-minute default.

## Actual call matrix

REST base https://www.googleapis.com/youtube/v3, Bearer token. Read youtube.readonly or broader youtube, writes youtube. Exact helpers/callers in evidence/api-call-sites.txt; trigger locations below. Official costs from fetched quota table accessed2026-11-25 [1](https://developers.google.com/youtube/data/determine_quota_cost).

| Operation / helper and endpoint | Trigger/frequency | Manual/quota/retry behavior | Cost |
|---|---|---|---|
| DirectProvisioning.provision -> listStreams GET/liveStreams |selected Direct GO LIVE, once per attempt |stats mode irrelevant; guardrail first |1 |
| -> insertStream POST/liveStreams |no compatible reusable stream |automatic explicit-start substep; no blind timeout retry |1 |
| -> listBroadcasts GET/liveBroadcasts mine |provision reusable matching broadcast |once/attempt, not timer dashboard discovery |1 |
| -> insertBroadcast POST/liveBroadcasts |no reusable broadcast |explicit-start substep; one401 auth refresh possible |1 |
| -> bindBroadcast POST/liveBroadcasts/bind |selected stream not already bound |conditional per attempt |1 |
| YouTubeLiveStartup.poll -> getBroadcast GET/liveBroadcasts id |confirmed encoder media -> verification; applicable reconnect/explicit verify |7.5s in-progress/15s slow states, service deadline, regardless stats Manual |1 |
| -> getStreamStatus GET/liveStreams id |exact bound stream ingest check before legal transition |conditional repeated reads/spend guard |1 |
| -> transitionBroadcast POST/liveBroadcasts/transition testing/live |ingest active/legal lifecycle |write cadence30s, quota terminal; success still requires authoritative read |1 |
| RtmpBroadcastService.pollDirectStatsOnce -> DirectStats.fetch GET/videos?part=liveStreamingDetails,statistics |startDirectControlPlane and explicit REFRESH |initial always, normal5min/saver10min,3softfail->10min, quota5min even Manual, mode interrupt issue above |1 |
| requestDirectCompleteAsync -> getBroadcast + transition complete |explicit local stop |max3attempts; waits4/6sec; lifecycle reread; transition quota breaks, read-error can continue another attempt |1 each |
| YouTubeChatProvider.tryIdentity -> channels GET/channels mine |enabled authorized chat worker, identity absent |success once/grant, failure no earlier10min; independent stats Manual |1 |
| ensureLiveChatId / resolveBoundBroadcastChat -> GET/liveBroadcasts |chat start/missing id/binding change/notfound recovery |session/strict-binding gates; unbound empty idle backoff; bounded notfound reresolve; not stats mode |1 |
| provider -> GrpcYouTubeChatStream.start StreamList RPC |configured nonnull stream adapter, new/recovered connection |5local units per open; errors/backoff can reopen; quota/rate exhaustion halts; no auto REST fallback from nonnull adapter |5 |
| provider -> YouTubeChatApi.listMessages GET/liveChat/messages |only stream adapter null |max(server delay,user20/30/60s or5compat), each page billed; quota terminal day; stats Manual irrelevant |5 |
| drainOutbox -> insertMessage POST/liveChat/messages |user send/retry |send spacing/quota gate, quota terminal, no unattended message generator found |20 |
| tokens.authorizeSilently/dropCached/revokeGrant |request/401/softTTL/unlink |Play-services/provider calls, not DataAPI method; first grant user UI, silent network may occur |not assigned |

## Triggers and nontriggers

MainActivity.provisionDirectYouTube -> AuthorizedYouTubeTransport -> DirectProvisioning; production enableAutoStart=false keeps service transition authority. Authorized wrapper retries ONE explicit401 after silent renewal+reservation, no timed-out insert retry. Lifecycle/stats service uses raw UrlConnectionTransport separately, so different auth behavior must be tested.

startDirectLiveVerification invoked on media/relevant reconnect or explicit verify. pollDirectStatsOnce deliberately does not renew verification timeout, preventing stats from indefinite STARTING. Dashboard redraw/update does not directly issue HTTP; explicit REFRESH sets flag/interrupt. Chat binding can reset resolution. YouTubeSessionTelemetry.discoveryDecision/pickBroadcast have NO production caller found; don't count their theoretical bounded calls as real automatic execution.

Stop invalidates worker token and interrupts; in-flight HTTP may still finish server-side, gate prevents stale UI publication not wire cost. Chat enable/link triggers independent automatic identity/resolve/stream/polls; Manual statistics is not global API-off.

## Quota/accounting and audience findings

QuotaAccounting refunds quotaExceeded/dailyLimitExceeded/rateLimitExceeded and asserts never billed. Official table says requests including invalid cost >=1, does not substantiate unconditional zero-charge refund. Actual exception charging UNKNOWN; local estimate can undercount/retry. Service session ledger also omits some network errors while reservation commits unknown transport outcome, so display and guardrail can diverge. No monetary cost claim; Cloud usage authoritative. Need endpoint/error contract or conservative unknown accounting, not refund-funded repeats.

YouTubeDirectApi.insertBroadcast hardcodes selfDeclaredMadeForKids=false based on interactive gaming assumption. Gaming does not prove every broadcast audience. Exact UI audience choice not found in reviewed production call; owner needs truthful applicable audience selection/confirmation, separate from app rating. Existing broadcast settings must not be overwritten by assumption. Old KDoc says50 insert units while constants/table now1; comments aren't executing quota cost.

## Required tests / missing evidence

No optional call with app API off or Manual before first tick; mode switch during sleep; quota/refund/manual; grant revoked; stop/inflight; reconnect; chat stream failure cannot silently switch to paid/REST fallback. Inject clocks/transports across EACH row, verify total reservation/request counters, actual body audience. Live project quota/error billing/OAuth scope verification need owner Cloud access, no credentials in chat. No scraping/undocumented endpoints/hidden paid fallback proposed; current code stays present until separate approved change.


## Additional inspected lifecycle/auth activity

ChatSessionManager.startAll starts persisted enabled providers when UI/overlay starts; setEnabled(true) starts immediately; interactive grant/denial revives enabled worker. Session binding can restart resolution. Thus returning to chat surfaces can resume automatic identity/discovery/stream attempts without current RTMP session. Idle unresolved unbound worker10min; bound retry exponential2..60sec; explicit chat-not-found max3 re-resolves; terminal quota/auth policy distinct. These remain optional calls independent of statistics Manual.

PlayServicesYouTubeTokens.authorizeSilently caches remembered token5min monotonic, serializes authorization, Tasks.await30sec on network refresh, generation fences unlink. Provider TOKEN_SOFT_TTL and silentRenew make hourly/post401 automatic renew possible; transient silent renewal retries once after RETRY_PARK_MS. revokeGrant explicitly unlinks exact captured token using HTTPS POST `https://oauth2.googleapis.com/revoke`, urlencoded body, redirects disabled, connect/read10sec, async best effort, no silent new token minted solely to revoke. This auth endpoint isn't DataAPI quota method. Full remaining Android auth activity/account/UI paths remain PARTIAL. Documentation-only comments calling tokens stateless or quota UTC aren't stronger than actual caches/Pacific ledger implementation.
