# Six-hour YouTube API estimate and GO LIVE feedback repair

## This is an estimate, not your measured usage

No Cloud Console quota report or six-hour device diagnostic was supplied. The figures below use the current checkout's locally reserved cost estimates and cadence. They are not a reading of a Google project. MGS reserves before a request and retains ambiguous attempts; actual project use can differ because of network outcomes, retries, other clients sharing the project, settings, session boundaries, and the Pacific-day reset.

1440p60 (2K60), bitrate, and portrait/landscape do not directly multiply API requests. Media is sent over RTMP(S); API requests handle broadcast setup, lifecycle, chat, and stats. Two windows displaying the same stats are not two API pollers.

## Six-hour receive estimate: documented short-lived gRPC plus paced fallback

Google documents `liveChatMessages.streamList` as a short-lived server stream that closes after about 10 seconds (with a 30-second RPC deadline); clients should reopen using the latest `nextPageToken`. The quota calculator lists **5 units per `streamList` call**, so reconnecting is not free. A hypothetical immediate reopen every 10 seconds would be about 2,160 opens × 5 = **10,800 estimated chat units in six hours**, before setup, sends, stats, and other clients. That is not a viable default-quota estimate.

MGS treats a clean server-side close as the normal end of that short-lived call and enters quota-paced REST fallback. REST-only and fallback polling enforce a **180-second minimum interval**, on both responses and failures; a longer server `pollingIntervalMillis` or retry delay wins. The user-selected 5/20/30/60-second freshness preference cannot shorten that three-minute floor. While fallback is active, gRPC probes start at five minutes and back off up to fifteen minutes. One page from a short-lived probe does not end fallback; the 30-second recovery-stability timer starts at the first actual data page (not RPC open/READY), and fallback ends only if that stream remains connected for the full window. This intentionally trades message freshness for a conservative request budget.

The deterministic six-hour simulation, under the documented short-lived-stream path, reports:

| Work | Requests | Published units/request | Estimated units |
|---|---:|---:|---:|
| Channel identity (`channels.list`) + active chat resolution (`liveBroadcasts.list`) | 2 | 1 each | 2 |
| `liveChatMessages.streamList` opens, including bounded recovery probes | 26 | 5 | 130 |
| `liveChatMessages.list` fallback pages at the 180-second floor | 119 | 5 | 595 |
| Combined viewers/views/likes/start/end stats (`videos.list`), every 5 minutes | 72 | 1 | 72 |
| Media packets/encoding at 1440p60 | Not Data API requests | N/A | 0 Data API quota units |
| **Simulation total** | **219 API method calls** | — | **799** |

The chat-session estimate is **727/900 planned-target/1,000 hard-limit units** (2 setup + 26 stream opens + 119 REST pages); the 72 stats units are accounted separately. A second deterministic transient-failure scenario used 27 stream opens and 118 REST pages, also totaling 799 estimated units. These are simulated policy scenarios, not a universal ceiling, a Cloud Console receipt, or proof of device/server behavior. The simulated session starts with a live broadcast/chat already resolvable, performs one channel-identity lookup and one chat resolution, uses NORMAL stats cadence, and has no outgoing chat sends or manual stats refreshes. It estimates chat receive plus scheduled stats; it excludes GO LIVE provisioning, lifecycle transitions/verification, repeated empty-broadcast resolution, and requests from other clients. A real start may add documented-cost `liveStreams.insert`, `liveBroadcasts.insert`/`bind`/`transition`, verification, retries, and user-triggered calls.

The test also retains an artificial one-open lower-bound accounting case: one `streamList` open + two setup lookups + 72 stats polls = **79 estimated units**. It is explicitly **not** a representative six-hour gRPC scenario because the official method reference documents server-side stream closure after about 10 seconds. Do not quote 79 as expected six-hour usage.

For continuous REST-only operation at the local floor, six hours allows at most about **120 list calls** (600 estimated chat units) before setup, stats, sends, gRPC probes, or other methods are added. A longer YouTube server interval reduces that count. Fallback may delay newly posted chat by at least three minutes; no claim of sub-minute fallback freshness is made.

Each message SENT through this app adds a local estimate of **20** units. Each additional manual stats refresh reserves 1 local estimate. Normal stats combines viewer count, total views, likes, and live timing in ONE `videos.list` call. Stats battery-saver (10 minutes) is about 36 units in six hours, saving about 36 relative to normal. Manual mode has the initial reading and user-triggered reads rather than normal recurring polling.

## Current local guardrails

- Chat partition: 8,400 units/day.
- Direct control partition: 600 units/day.
- Direct stats partition: 400 units/day.
- Combined local partition ceilings: 9,400, leaving 600 units of planning headroom against the documented 10,000-unit default bucket for most other endpoints. These are ceilings, not predicted spend, and project settings may differ.
- Per-bound-session chat plan: 900 routine estimated units, with a 1,000-unit hard ceiling. The local ledgers do not coordinate quota across devices or other clients.
- The project's actual Google quota is authoritative. A real `quotaExceeded` response is handled separately from a local guardrail refusal.
- OAuth token refresh and rendering/opening the floating UI are not Data API poll requests.

Source locations: chat/ChatAndroidWiring.kt (default gRPC stream), chat/GrpcYouTubeChatStream.kt, chat/YouTubeChatProvider.kt, chat/YouTubeChatTransportCoordinator.kt, chat/YouTubeChatApi.kt, chat/ChatSessionQuotaGuard.kt, chat/YouTubeApiRequestLedger.kt, direct/YouTubeSessionTelemetry.kt, direct/DirectStats.kt, direct/DirectQuota.kt, capture/RtmpBroadcastService.kt.

### Quota-source reconciliation (rechecked 2026-12-15)

The official Google for Developers [Quota Calculator](https://developers.google.com/youtube/data/determine_quota_cost) lists `liveChatMessages.list = 5`, `liveChatMessages.streamList = 5`, `liveChatMessages.insert = 20`, and `videos.list`, `channels.list`, and `liveBroadcasts.list = 1` unit each. The current source was last updated 2026-12-03. These published values are the source for the app's local estimates (`COST_CHAT_LIST = 5`, `COST_CHAT_INSERT = 20`, and the corresponding 1-unit methods). A legacy-path search snippet showed a conflicting 1-unit `list` value; the fetched canonical calculator lists 5 and is used here.

The official [REST `list` reference](https://developers.google.com/youtube/data/reference/rest/v3/liveChatMessages/list) documents `pollingIntervalMillis` and continuation-token behavior. The [REST `streamList` reference](https://developers.google.com/youtube/data/reference/rest/v3/liveChatMessages/streamList) documents the short-lived stream, its approximate ten-second server closure, the 30-second RPC deadline, and reopening with the latest token. The official [streaming guide](https://developers.google.com/youtube/data/live/streaming-live-chat) shows the reconnect loop; the [insert reference](https://developers.google.com/youtube/data/reference/rest/v3/liveChatMessages/insert) covers sending. Published costs and local ledgers are estimates, not a project quota receipt or a substitute for the Google Cloud Console quota report.

## GO LIVE feedback defect and repair

The click handler performed selection/credential/Keystore preflight and started floating-service work before setting provisioning/startup state. YouTube provisioning deliberately happens BEFORE Android screen-capture consent; its network round trips cannot be skipped safely, but the app must acknowledge the click while they run. The Stream card only showed a generic STARTING button, not an animated progress row with the current status.

The handler now latches an accepted tap immediately, disables duplicate starts through the existing startup UI, and schedules preflight after the next render frame. The card displays an indeterminate progress indicator and actual status text. CANCEL STARTUP invalidates the queued tap as well as the existing provisioning generation. No arbitrary multi-second delay, fabricated percentage, consent bypass or extra API call is introduced.

## Verification evidence and boundaries

- Focused chat/direct JVM harness, Kotlin 2.2.20: **112 passed, 0 failed across 18 test classes**. Includes the 180-second floor, normal server-close fallback, data-page-based stable recovery qualification, lifecycle/network fencing, request accounting, and six-hour simulations.
- Capture-policy JVM harness: **1,039 passed, 0 failed across 131 test classes**. Capture-continuity harness: **32 passed, 0 failed**. Android source-structure harness: **55 passed, 0 failed across 7 test classes**.
- Twelve supplementary Python contract scripts: **73 passed, 0 failed**. Source-integrity check verified the vendored upstream files and found **0 duplicate imports across 978 Kotlin files**.
- These JVM and structural checks do not compile Android/Compose/GL or the Android gRPC adapter and do not replace native/device validation. No full Android/Gradle build, APK, device run, Cloud Console quota receipt, or externally confirmed request count is available. The local ledgers and six-hour simulation remain estimates; Google's project quota report is authoritative.
