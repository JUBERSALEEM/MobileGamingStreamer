# Dashboard, LIVE and metric provenance

**Status: PARTIAL. Core sources traced; all UI/provider/receiver parity not verified.**

## Message count semantics

ChatBus.receivedCounts separate from bounded messages list. FloatingControlService.currentMessageCount requires active/starting session plus any LIVE chat provider, sums received counts. Avoids list freezing at100 but cannot equal provider-wide authoritative total: late joining/disconnect/dedup/nontext/reset alter observed messages. One connected provider can coexist with another's retained disconnected count, so combined provenance matters. Local received vs provider total must be separate; unavailable not0. Official YouTube totalChatCount requires liveBroadcast statistics/conditions and explicit integration, not invented from client list.

## LIVE and elapsed

Independent PipelineLifecycle CONNECTED != LIVE until media sent; shared OutputAggregate.live ANY output vs PipelineSet.sessionOverall ALL required before aggregateLIVE. Preserve PARTIAL and per-destination states. Native preview isn't evidence published. YouTube authoritative lifecycle=live required; socket/frame insufficient.

LiveDashboardModel.liveSinceMs nullable supports YouTube actualStartTime or custom local confirmation. Custom RTMP has no provider publication timestamp, label transport/media uptime, not YouTube-style authoritative on-air duration. directLiveStartMs latches videos.list actualStartTime; transient null doesn't erase. API-off/manual may leave actualStart unavailable; do not fabricate at GO LIVE tap.

## Requested vs measured FPS/configuration

Overlay sets fps=lastFps active/starting. Dual onRenderFps counts passes with any output presentation;30+60 outputs cannot be represented as both encoded/receiverFPS by single counter. Requested profile dimensions/FPS legitimately selected settings but not measured pipeline throughput. Distinguish capture/render/codec/enqueue/socket/receiver rates, requested/applied bitrate and actual output format. No measured receiver60FPS evidence.

## Freshness and UI overhead

DirectStats.polledAtMs is response parse/receipt wall time, not provider observation timestamp; actualStartTime is authoritative event time. Need source(if supplied)/request/receipt/validation/lastknown/stale/unavailable. Existing store preserves prior successes and poll time but complete end-to-end validation timestamps not established. Hidden/absent viewer field is unavailable not0.

Overlay1s/service heartbeat2s; preview runs separate scene composition on shared GL owner, not just text cost. Hiding panel should detach unneeded monitor while notification/broadcast remains honest. Profile attached/hidden before blaming text formatting for heat.

## Tests required

No frame/connected/no media; primary down secondary live; required output stop; revoke; stale API; absent viewers; >100 messages; missed pages/late join/two providers one disconnected; restart state; clock changes; unknown format. Unit/source tests names in original inventory, no current Android/UI execution. Physical/provider comparison actualStart and authoritative messages under explicit API activation, per-output receiver pace. No removal of data/status to disguise missing evidence.

