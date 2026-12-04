# Application architecture and ownership

**Status: PARTIAL — source routes traced, full module/UI semantic and packaged reachability closure absent.**

## Entrypoints and execution routes

MainActivity is exported MAIN/LAUNCHER; AudioStudioActivity/YouTubeAuthActivity non-exported. MainActivity.acknowledgeGoLiveTap checks selected destinations, disclosure, review summary and configuration consistency before GO LIVE. Selected Direct YouTube provisioning may precede OS screen picker. Successful fresh consent goes to RtmpBroadcastService; startup/tap/session guards resist duplicate handoffs but are not a proof of every race. MgsApplication initializes process state.

Manifest declares non-exported broadcast/overlay/capture services. RtmpBroadcastService supports mediaProjection|microphone|camera, selects applicable runtime mask. Two ScreenCaptureService implementations serve diagnostic/editor paths; existence isn't proof concurrent capture. Accessibility exported under BIND_ACCESSIBILITY_SERVICE, system-bound and user-enabled. Narrow FileProvider handles explicit report export.

```mermaid
flowchart TD
 User[User review and programme] --> Activity[MainActivity]
 Activity --> YT[Selected YouTube provisioning]
 Activity --> Consent[Runtime grants and fresh OS consent]
 Consent --> Service[RtmpBroadcastService]
 Service --> Plan{DualOutputPlan}
 Plan -->|all identical| Shared[ReferenceSceneSource + MultiRtmpStream]
 Plan -->|differing at most2| Dual[DualOutputEngine / per-output AVC]
 Shared --> Network[Local patched RTMP clients]
 Dual --> Network
 Service --> Audio[Audio source / processing / common AAC]
 Audio --> Network
 Dual --> Monitor[Optional NativeScenePreview]
 Shared --> Monitor
 Network --> Health[Per-output delivery and recovery]
 YT --> API[Lifecycle verify / separate optional telemetry]
 Health --> HUD[App / notification / floating dashboard]
 API --> HUD
```

## Ownership/failure domains

CaptureOwnership.gate synchronizes process-wide single holder with ticketed release: stale owner cannot free new session. BROADCAST covers shared/dual, DESIGNER local preview, DIAGNOSTIC probe. OS independently revokes; not cross-process/OS-wide mutex.

Dual engine owns one VD/OES producer, EGL owner and common audio; each output owns codec/window/drain worker/transport generation/timer. Shared stream owns common encode and multiple clients. Socket failure can isolate; shared capture/AAC/GL owner faults affect siblings. Shared OutputAggregate.live means ANY LIVE; independent PipelineSet.sessionOverall requires ALL required LIVE. UI must preserve PARTIAL distinction.

ReferenceScenes programme vs editor draft are separate; NativeScenePreview may show draft. Therefore preview cannot always reuse on-air composition. Frozen reviewed scene state is correctness input, not decoration.

## Thread/resource graph

Main service Handler controls lifecycle/commands; capture Handler signals frames; render thread/HandlerThread owns EGL; per-codec workers drain; recorders/mixer/AAC run audio; RTMP coroutines/queues; lifecycle verify/stats/chat separate daemon workers. DualSessionGate, transport generations, callback routers, stats tokens and chat link generations guard different stale-callback boundaries. No universal transaction covers all; every delayed callback needs session match.

Preferences retain profiles/settings/API cadence, vault ciphertext stores optional keys/Twitch bundles, Google auth provider owns grant/cache, private reports share only explicitly. Existing architecture uses holders/factories/injected transports; not evidence a full DI framework.

Remaining: merged manifest/class inventory; all UI/legacy-route semantics; process death/preview handoff/stop-start/duplicate tap/restore tests. Diagrams describe code design, not physical traces or complete call graph.

