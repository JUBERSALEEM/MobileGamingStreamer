# Six-hour YouTube API estimate and GO LIVE feedback repair

## This is an estimate, not your measured usage

No Cloud Console quota report or six-hour device diagnostic was supplied. The figures below use the current checkout's locally reserved cost estimates and cadence. They are not a reading of a Google project. MGS reserves before a request and retains ambiguous attempts; actual project usage can differ because of transport outcomes, other clients sharing the project, settings, retries, session boundaries, and the Pacific-day reset.

1440p60 (2K60), bitrate, and portrait/landscape do not directly multiply API requests. Media is sent over RTMP(S); API requests handle broadcast setup, lifecycle, chat, and stats. Two windows displaying the same stats are not two API pollers.

## Default clean six-hour session

Assumptions: one YouTube Direct broadcast, normal stats (5 minutes), no sent messages, no manual stats refreshes, one successful default gRPC chat stream with no reconnects, and no repeated startup failures. Setup and teardown requests are shown separately because reuse and lifecycle progress vary. Initial/final boundary polls can change totals slightly.

| Work | Approximate requests | Units/request used by app | Estimated units |
|---|---:|---:|---:|
| Default Android chat receive: gRPC `liveChatMessages.streamList` open | 1 | 5 | 5 |
| Combined viewers/views/likes/start/end stats, every 5 minutes | 72 | 1 | 72 |
| Setup, chat identity/resolve, bound-stream and lifecycle reads, transitions, completion | Depends on reuse, lifecycle progress, errors | Method-dependent | Additional; not a fixed six-hour tax |
| Media packets/encoding at 1440p60 | Not Data API requests | N/A | 0 Data API quota units |
| **Recurring subtotal (no reconnects)** | **73** | — | **77** |

With one successful stream connection, a clean six-hour session is approximately **77 estimated units plus setup/teardown, chat resolving, reconnects, retries and user actions**. A stream reopen is another request and local 5-unit reservation; pushed message batches are not charged as one request each. Do not treat 77 as an exact bill or guarantee. Successful lifecycle verification stops its startup polling after LIVE confirmation; it is not intended to poll every 15 seconds for all six hours.

Each message SENT through this app adds a local estimate of **20** units. Each additional manual stats refresh reserves 1 local estimate. Normal stats combines viewer count, total views, likes and live timing in ONE `videos.list` call.

## REST `liveChatMessages.list` fallback estimates (not the Android default)

The production Android wiring uses the server-pushed gRPC `streamList` transport; it does not make a REST list request every freshness interval. The choices below apply only when the provider runs its REST polling fallback, assuming YouTube's server polling interval is no slower than the selected floor. A slower server interval reduces requests. The official table lists both `list` and `streamList` at 5 units/request.

| Selected REST freshness floor | Approx. `list` requests in six hours | Chat units | With normal stats (before setup/actions) |
|---|---:|---:|---:|
| 5 seconds compatibility | 4,320 | 21,600 | 21,672 — exceeds the local daily chat guardrail |
| **20 seconds default** | **1,080** | **5,400** | **5,472** |
| 30 seconds | 720 | 3,600 | 3,672 |
| 60 seconds | 360 | 1,800 | 1,872 |

In REST mode, the provider honors the greater of server `pollingIntervalMillis` and the selected freshness floor, so a slower server interval reduces polling. Errors can back off or stop requests. The 5-second option will NOT actually run unchecked to 21,600 estimated units: with a fresh 8,400-unit chat partition and no other chat costs, it reaches the local guardrail at about 2h20m. Sent messages and earlier usage shorten that time.

Stats battery-saver (10 minutes) is about 36 units in six hours, saving about 36 relative to normal. Manual mode has the initial reading and user-triggered reads rather than normal recurring polling.

## Current local guardrails

- Chat partition: 8,400 units/day.
- Control partition: 600 units/day.
- Stats partition: 400 units/day.
- Combined local partition ceilings: 9,400; these are ceilings, not predicted spend.
- The project's actual Google quota is authoritative and shared with other devices/clients using that project. Local ledgers do not coordinate quota across devices.
- OAuth token refresh and rendering/opening the floating UI are not Data API poll requests.

Source locations: chat/ChatAndroidWiring.kt (default gRPC stream), chat/GrpcYouTubeChatStream.kt, chat/YouTubeChatProvider.kt, chat/YouTubeChatApi.kt, direct/YouTubeSessionTelemetry.kt, direct/DirectStats.kt, direct/DirectQuota.kt, capture/RtmpBroadcastService.kt, direct/DirectProvisioning.kt.

### Quota-source reconciliation (checked 2026-12-15)

The current Google for Developers [Quota Calculator](https://developers.google.com/youtube/data/determine_quota_cost?hl=en) lists `liveChatMessages.list = 5` and `liveChatMessages.streamList = 5`; `liveChatMessages.insert = 20`; `videos.list` and the listed Live Streaming control/list methods are 1 unit each. The current table is the source for `COST_CHAT_LIST = 5`, `COST_CHAT_INSERT = 20`, and these tests. An earlier cached search-index result for the older `/youtube/v3/determine_quota_cost` path showed `liveChatMessages.list = 1`, but a fresh fetch of Google's canonical current Quota Calculator shows **5**, so the earlier 1-unit entry is treated as stale and is not used. The [method reference](https://developers.google.com/youtube/data/reference/rest/v3/liveChatMessages/list) confirms the REST endpoint/behavior; quota costs are taken from the calculator table, not inferred from the method-reference page.

These remain documented cost estimates used by local device-side guardrails. They are not a project quota receipt or a substitute for the Cloud Console report.

## GO LIVE feedback defect and repair

The click handler performed selection/credential/Keystore preflight and started floating-service work before setting provisioning/startup state. YouTube provisioning deliberately happens BEFORE Android screen-capture consent; its network round trips cannot be skipped safely, but the app must acknowledge the click while they run. The Stream card only showed a generic STARTING button, not an animated progress row with the current status.

The handler now latches an accepted tap immediately, disables duplicate starts through the existing startup UI, and schedules preflight after the next render frame. The card displays an indeterminate progress indicator and actual status text. CANCEL STARTUP invalidates the queued tap as well as the existing provisioning generation. No arbitrary multi-second delay, fabricated percentage, consent bypass or extra API call is introduced.

Verification for the current quota/accounting update: the focused JVM harness compiled 39 pure production sources with 45 focused test sources; all 350 tests passed. The duplicate-import scan and the GO LIVE, YouTube-ingest-reservation, source-integrity, and evidence-honesty scripts also passed. A broader capture-pipeline harness was attempted but did not compile because of unrelated existing errors in `RuntimePerformanceEvidence.kt:297` (nullable comparison) and `ProductionIntegrationTest.kt` (ambiguous overloads). `git diff --check` is clean. No full Android/Gradle build, APK, device run, Cloud Console quota report, or six-hour simulation is claimed.
