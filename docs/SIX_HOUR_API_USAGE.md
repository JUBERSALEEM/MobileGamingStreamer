# Six-hour YouTube API estimate and GO LIVE feedback repair

## This is an estimate, not your measured usage

No Cloud Console quota report or six-hour device diagnostic was supplied. The figures below come from the current checkout's request costs and intervals. They are not a reading of the user's Google project. Actual accounting depends on successful requests, API errors, other clients sharing the project, settings, retries, session start/end time, and the Pacific-day boundary.

1440p60 (2K60), bitrate, and portrait/landscape do not directly multiply API requests. Media is sent over RTMP(S); API requests handle broadcast setup, lifecycle, chat, and stats. Two windows displaying the same stats are not two API pollers.

## Default clean six-hour session

Assumptions: one YouTube Direct broadcast, normal stats (60 seconds), default chat freshness (20 seconds), server chat interval not slower than selected floor, no sent messages, no manual refreshes, no repeated startup failures. Network response time makes wall-clock polling slightly slower than this idealized calculation. Initial/final boundary calls can change totals by a call or two.

| Work | Approximate requests | Units/request used by app | Estimated units |
|---|---:|---:|---:|
| Chat message reads, every 20 seconds | 1,080 | 5 | 5,400 |
| Combined viewers/views/likes/start/end stats, every 60 seconds | 360 | 1 | 360 |
| Setup, chat identity/resolve, bound-stream and lifecycle reads, transitions, completion | Depends on reuse, lifecycle progress, errors | Method-dependent | Additional; not a fixed six-hour tax |
| Media packets/encoding at 1440p60 | Not Data API requests | N/A | 0 Data API quota units |
| **Recurring polling subtotal** | **1,440** | — | **5,760** |

A clean session is therefore approximately **5,760 units plus setup/teardown, chat resolving, retries and user actions**. Do not treat a rounded ~5.8k estimate as an exact bill or guarantee. Successful lifecycle verification stops its fast startup polling after LIVE confirmation; it is not intended to poll every 15 seconds for all six hours.

Each message SENT through this app adds **20** units. Incoming messages are obtained per chat-list page: 100 viewer messages do not mean 100 insert requests billed to this app. Each additional manual stats refresh adds 1 unit. Normal stats combines viewer count, total views, likes and live timing in ONE videos.list call.

## Chat freshness choices (same six hours)

| Selected freshness floor | Approx. chat-list requests | Chat units | With normal stats (before setup/actions) |
|---|---:|---:|---:|
| 5 seconds compatibility | 4,320 | 21,600 | 21,960 — exceeds the local daily chat guardrail |
| **20 seconds default** | **1,080** | **5,400** | **5,760** |
| 30 seconds | 720 | 3,600 | 3,960 |
| 60 seconds | 360 | 1,800 | 2,160 |

The provider honors the greater of server pollingIntervalMillis and the selected freshness floor, so a slower server interval reduces polling. Errors can back off or stop requests. The 5-second option will NOT actually run unchecked to 21,600 units: with a fresh 8,400-unit chat budget and no other chat costs, it reaches the local guardrail at about 2h20m. Sent messages and earlier usage shorten that time.

Stats battery-saver (120 seconds) is about 180 units in six hours, saving about 180 relative to normal. Manual mode has an initial reading and user-triggered reads rather than normal recurring polling.

## Current local guardrails

- Chat partition: 8,400 units/day.
- Control partition: 600 units/day.
- Stats partition: 400 units/day.
- Combined local partition ceilings: 9,400; these are ceilings, not predicted spend.
- The project's actual Google quota is authoritative and shared with other devices/clients using that project. Local ledgers do not coordinate quota across devices.
- OAuth token refresh and rendering/opening the floating UI are not Data API poll requests.

Source locations: chat/YouTubeChatApi.kt, direct/YouTubeSessionTelemetry.kt, direct/DirectStats.kt, direct/DirectQuota.kt, capture/RtmpBroadcastService.kt, direct/DirectProvisioning.kt.

Official method references consulted: https://developers.google.com/youtube/data/live/reference/rest/v3/liveChatMessages/list (5 units), https://developers.google.com/youtube/v3/live/docs/liveChatMessages/insert (20 units), https://developers.google.com/youtube/v3/docs/videos/list (1 unit). Live control method constants in this checkout are 1 unit; this report does not claim independent validation of every control method's current server-side accounting.

## GO LIVE feedback defect and repair

The click handler performed selection/credential/Keystore preflight and started floating-service work before setting provisioning/startup state. YouTube provisioning deliberately happens BEFORE Android screen-capture consent; its network round trips cannot be skipped safely, but the app must acknowledge the click while they run. The Stream card only showed a generic STARTING button, not an animated progress row with the current status.

The handler now latches an accepted tap immediately, disables duplicate starts through the existing startup UI, and schedules preflight after the next render frame. The card displays an indeterminate progress indicator and actual status text. CANCEL STARTUP invalidates the queued tap as well as the existing provisioning generation. No arbitrary multi-second delay, fabricated percentage, consent bypass or extra API call is introduced.

Verification in this turn: source wiring regression script and duplicate-import scan. Android compilation, Compose frame timing and a new APK are NOT claimed. The checkout initially referenced e1dc6cb while containing the newer source as working files. Before pushing, the current branch was reconciled with its existing remote tip without discarding files. This left only MainActivity.kt, StreamControlCentre.kt, this report and the new source-wiring test as the intended commit. Prior streaming/UI work remains in history; no unrelated patchset was recommitted. APK compilation has not been run for this feedback repair.
