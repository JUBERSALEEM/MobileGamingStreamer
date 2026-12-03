# Capture and lifecycle reliability

**Status: PARTIAL. Historical startup/minimize incidents NOT reproduced or fixed.**

## Dual native source ordering

RtmpBroadcastService selects DualOutputEngine for differing assignments. Engine.start initializes EGL display/context/pbuffer, callbacks, native render worker; caller awaits5s setup readiness. GL objects on owner: OES texture/SurfaceTexture/capture Surface, one VD, output EGL windows/codecs and shared audio. Frame callback signals; owner updateTexImage/getTransformMatrix latches real frame. No black pre-capture success.

CaptureFrameGate initial bound10s; encoder start/drain happen before surface submission/CSD publication. INFO_OUTPUT_FORMAT_CHANGED returns CSD later; no explicit source wait cycle makes first render contingent on CSD. Driver/setup/library stall still possible, not ruled out by source ordering.

Resize invalidates hasLatchedFrame BEFORE changing SurfaceTexture buffer+VD size; availability cleared before resize so callback arriving during resize isn't erased afterward. New wait epoch; no fresh buffer -> CAPTURE_RESIZE_NO_FRAMES if prior capture else CAPTURE_NO_FRAMES. No silent second VD on same token.

## Newly traced shared route difference

ReferenceSceneSource.Session.tick checks hasFrame or elapsed<4000ms, so shared native first/post-resize gate is **4s**, not dual10s. It uses clock.take(now,true) every post-first tick regardless producer freshness, separate performance issue. fail marks inactive and calls service source error. An incident cannot be attributed using only dual timeout or aggregate UI wording.

```mermaid
stateDiagram-v2
 [*] --> Idle
 Idle --> Review: deliberate start
 Review --> Permission
 Permission --> OSConsent
 OSConsent --> FGS: fresh grant
 FGS --> EGLSetup
 EGLSetup --> AttachVD: one projection producer
 AttachVD --> AwaitFirst
 AwaitFirst --> Drawing: callback plus successful latch
 Drawing --> CodecOutput: CSD/keyframe drain
 CodecOutput --> Publish
 Publish --> YouTubeLIVE: authoritative lifecycle
 Drawing --> Resizing
 Resizing --> AwaitFresh
 AwaitFresh --> Drawing
 AwaitFirst --> CaptureFailed: dual10s / shared4s
 AwaitFresh --> CaptureFailed: route bound
 Drawing --> ProjectionStopped: chip / lock / revoke
 Publish --> OutputRetry: socket only
 OutputRetry --> Publish: new transport generation
 CaptureFailed --> Release: dual terminal
 ProjectionStopped --> Release: dual
 ProjectionStopped --> Interrupted: shared policy
 Interrupted --> FreshConsent: explicit user action
 FreshConsent --> AttachVD: shared source swap
 Release --> Idle: completion
```

## All identified frame-loss boundaries

Denied/stale consent; FGS prerequisite/type exception; getProjection/registerCallback/createVD refusal; source size/visibility/task closure; OS chip/lock/new projection/process kill; producer notification absent or handler starved; context/surface invalid/updateTexImage failure; all outputs terminal; draw/swap failure; render RuntimeException; driver swap blocked; low-memory allocation failure; intentional stop. Receiver missing video can also be codec/drain/queue/endpoint, not proof producer stopped.

## Recovery and failure propagation

Dual first-frame capture failure fails outputs then releaseAsync; capture reason is not recoverable socket fault. Engine does NOT restart producer after failed first frame. Need a new valid session/consent, not just reconnect transport. Shared interruptCapture/CaptureSessionPolicy can retain sockets/codec and request fresh user consent, swapping new source under retained session identity; dual explicitly tears down instead. Reauth cancellation/denial and audio retention need physical tests. Android14+ stopped projection/token cannot be reused.

Release: invalidate timers/generations, release VD, notify/join render worker, join retirements, stop AAC before sockets, bind pbuffer/context, delete output/render/preview resources, release SurfaceTexture/listener/callback handler, destroy EGL, report ended. Join-before-destroy prevents known use-after-owner pattern; unbounded joins can retain pending teardown if driver never returns. Not a demonstrated deadlock.

Required incident evidence: exact installed APK/source/route; consent/FGS/VD epoch; callback/latch/resize/visibility; EGL bind/draw/swap durations/errors; codec configure/CSD/first frame; enqueue/socket write/receiver timestamps; stop completion. No such trace supplied.0.5.76 startup+minimize failures remain unexplained; don't blame Stretch/default scenes or declare timeout wording correction a fix.


## Additional source concern — shared recovery accepts aggregate bitrate

Service `onNewBitrate` at1939–1957 promotes RECOVERING to ACTIVE after attach latch solely on positive bitrate; stream reference/session guards do not identify fresh capture pixels. Local RtmpSender adds both AUDIO and VIDEO packet sizes to bytesSendPerSecond; pinned common BaseSender periodically reports their sum. Therefore audio-only post-attach transmission can satisfy this branch's supposed “frame signal.” Independent FPS listener at2216+ is stronger video-specific evidence, but forced rendering can encode retained texture: neither alone proves a new captured frame. DeliveryHealth separately reports video starvation after10sec, does not undo captureState ACTIVE. This is a concrete source-condition gap, NOT a reproduced incident or proof actual device took it. Require epoch-scoped captured-buffer/frame evidence after attach, separate from audio/encoder/socket progress, with audio-only and stale texture fake-integration tests and physical receiver corroboration. Do not inject fake frames/extend timeout as repair.

Existing legacy silent-compositor fallback also needs explicit parity scrutiny: `maybeFallbackSilentSceneSource` at282+ switches `SceneSource` to `ScreenSource` and re-arms25sec startup once, guarded no confirmed output/stopping/alreadydone. This bypasses requested scene composition in that eligible route; do not label it parity-preserving recovery. Native `ReferenceSceneSource` is a different source class and the exact runtime reachability of legacy SceneSource under current settings still needs all caller/config review. Positive audio bitrate can also set primaryConfirmed before video and suppress this fallback. No fallback added or changed here.
