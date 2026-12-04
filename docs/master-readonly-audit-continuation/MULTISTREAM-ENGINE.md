# Multistream engine: groups, isolation, queues and retirement

**Status: PARTIAL / PHYSICAL TEST REQUIRED for sustained isolation.**

## Grouping and admission

DualOutputPlan.decide validates each DestinationProfile and compares all through sameRendering. DestinationProfileRules.sameOutput includes sceneId, orientation, quality, snapped FPS, effective bitrate, video/audio codecs, AAC rate/channels; sameRendering adds scaling/pan/tilt. Identical sizes alone cannot share arbitrary composition. All-identical -> SHARED_ENCODER; otherwise one DUAL_PIPELINE per destination, cap2. Cap is application allowance, not hardware guarantee.

A/A/B is not subgroup-clustered: differing3 exceeds cap, even if two compatible encoder groups theoretically suffice. No constant-only increase justified. Shared MultiRtmpStream has primary/secondary and CopyOnWrite extras; metadata cached for late attachments. It saves encode, not per-destination upload/FLV/enqueue cost. Independent identity/error/recovery must remain even in shared fanout.

## Per-output execution

OutputPipeline.startEncoder -> named hardware AVC/surface -> drain worker -> engine EGL window -> connect. Transport accepted is CONNECTED; media-sent evidence is transport LIVE; YouTube publication separately verified. stopPipeline supersedes one transport/cancels timer; actual EGL retirement occurs on render owner between passes. Its old comment describing caller-thread context migration is stale relative to implementation.

OutputReconnectPolicy retries recoverable transport only,5/outage,2/4/8/16/30sec delays,20sec attempt bound. Auth/capture/internal/encoder terminal. LIVE resets budget; repeated genuine recoveries create multiple bounded episodes, not five attempts per entire session. No tight runaway proved.

## Queue limits

VideoBacklogPolicy high=fps+47 AAC packets/sec, low=quarter, capacity2×high.60FPS ->214items/high107/low26;30FPS ->154/high77/low19. These are requested item bounds, not proven bytes/age. High watermark withholds video and requests keyframe once; resume requires low queue plus keyframe. Audio bypasses this video policy. Explicit dropped counter exists; no lossless guarantee.

Pinned upstream BaseSender clones into pooled buffer and trySends; consumeFrame returns buffer after consumer. This supports nonblocking enqueue/buffer ownership at upstream source, not proof exact resolved common binary. IDR sizes make item limits insufficient MB bounds. Shared route queue behavior must be reviewed separately before claiming parity.

## Can one destination stall another?

Structurally yes: one render owner serially binds/draws/swaps per output then preview. Blocking driver/codec swap can delay sibling independent of socket queue isolation. Common capture/AAC faults also affect both. Actual incidence/duration NOT MEASURED.

Retirement invalidates timers/generations, source stops before GL deletion, workers join before context destruction. Several background joins lack deadline: a permanently blocked driver can hold completion; that's unresolved hang hypothesis, not demonstrated deadlock/leak. Need injected slow socket AND slow codec AND preview AND source revoke as distinct tests; receiver healthy-sibling timestamps/gaps, not LIVE alone. Stop one destination must preserve sibling actual media, pending callbacks cannot revive retired generation. Full60min network-flap/resource-idle evidence absent.

