# Thermal/performance execution costs and S25 Ultra protocol

**Status: PARTIAL source investigation; PHYSICAL TEST REQUIRED for attribution.** No measured power, temperature reduction, gameFPS or thermal stability claimed.

## Revalidated work, frequency, resource and reuse analysis

| Complete route / trigger | Code-derived activity | Resources/scaling | Safe opportunity + required proof |
|---|---|---|---|
| DualOutputEngine.renderLoop -> wait -> OutputFrameClock.nextWakeDelayMs when referenceContext or activeVideo | Requested1–8ms waits absent notification, ~125wake opportunities/sec at8ms, not a guaranteed actual CPU rate | locks/scheduler/source lookups and output snapshots; drawing still clock-gated | Wait earliest actual output/repeat/animation deadline OR producer/scene/stop/resize event. Fake-clock ordering and wake trace; do not reduce encodedFPS |
| renderLoop -> sceneNeedsContinuousFrames -> visible IMAGE/TIMER/CHAT/ALERT/CAMERA/VIDEO or transition | pending=true every visit, composition up to configured per-outputFPS even static image/no chat change | CPU scene scan plus GPU layers, resolution×FPS×outputs | Revision/deadline-based invalidation; animated image/camera/timer rollover/chat/transition correctness |
| **ReferenceSceneSource.Session.tick -> clock.take(now,true)** | all shared native post-first-frame ticks, even static source; posts1–8ms | full shared scene at configuredFPS independent of fanout count | Producer+scene event scheduling/cached re-present; static vs moving pixels and receiver repeat test |
| DirectSceneGlRenderer.render BLUR -> quad twice | each due scene with blur; transition subscenes can each blur | output-size GPU9+9tap background plus foreground; memory FBO; pixels×FPS×scene instances | static source blur cache; separable already; downsample not assumed identical. Pixel parity and GPU-stage timing |
| draw transition -> target out/in -> render twice -> alpha composite | transition-active; targets retained afterward |2scene passes plus composite; potentially per-subscene blur and prior buffers retained | cache unchanged outgoing scene, retire no-longer-used targets safely; animated outgoing/alpha correctness |
| renderLoop drewAny -> NativeScenePreview.draw -> independent renderer/swap | attached open monitor only, early return without valid request | additional preview-dimension composition on same GL owner; may block siblings | reuse exact compatible scene/time/crop final texture; otherwise visible preview cadence change needs UX approval. Slow-consumer isolation |
| draw finally sets/flatten + nativeScenePlan; PCM copies/mix arrays | each scene draw; mixer100ticks/sec plus callbacks | allocation/GC CPU; layers×outputs×FPS, audio sample rate/channels | owned pools/revision cache without stale data or async buffer reuse; allocation/GC/p99 measurements |
| DeviceVitals/recording/heartbeat | display tick1s/service2s, optional recording5s/120samples | PSS/syscall/format cost not proven dominant | recording-on/off overhead trial, don't delete honest telemetry |

## Event-driven feasibility

Frame listener already notifies dual frameAvailableLock; stop/release notify. To extend waits beyond8ms safely, also notify scene Take, draft/preview attach/size, widget revisions, video/camera new frames and animation deadlines. Otherwise static capture can starve chat/timer/camera and regress source freshness. Keep per-output deadline phases and static repeat policy. Shared clock always-true trigger is independent additional production workload missed by prior summary.

Static scene reuse mostly helps paused/static capture. Moving BGMI invalidates capture-dependent blur and scene every frame; caching overlay geometry doesn't eliminate current producer sampling. Different portrait/landscape framing remains separate work. Creating final FBO for preview reuse adds storage/blit; measure tradeoff rather than assume zero-copy gain. Preserve exact resolution/FPS/quality and all on-air animation.

## Thermal observation/control boundary

DeviceVitals reads battery deci°C, OS currentThermalStatus and PSS/app core-equivalent CPU estimate. Battery°C is not CPU/GPU/SoC°C. No headroom integration/controller found. Network SustainableAbrPolicy adjusts network bitrate, not thermal workload. Missing sensor is unavailable, never0. No universal public GPU-utilization API or OEM SoC sensor access assumed. No OS thermal/clock bypass found.

Prospective session observer/controller must handle UNKNOWN/NORMAL/ELEVATED/SERIOUS/CRITICAL/RECOVERING, support API/NaN/stale signals and calibrated hysteresis/dwell. Remove redundant work first; explicit visible owner-approved per-output adaptation later if necessary, respecting OS emergency action. Not implemented.

## Separate S25 Ultra measurement plan

1. Exact APK SHA/package/cert/source snapshot; SKU/SoC/Android/OneUI/game/version/graphics/gameFPS; displayHz/brightness; full-display vs app capture; scenes/audio/routes/effects/output dimensions/FPS/bitrates/codec names; endpoint anonymized; ambient/case/network/start battery/charging power/OS thermal state. Complaint supplies model+heating only; other fields UNKNOWN.
2. Matched game training/replay route. Game-only baseline keeps same network/game voice/display workload. Separate charging and battery, cold and warm; randomized order/cooldown to comparable start. Suggested3repeats/configuration, not performed.
3. Game-only; single; identical fanout2; independent portrait+landscape; maximum ACTUALLY ADMITTED; preview off/on; blur/transition A/B; good/impaired network. No global quality cut.
4.0–5min ramp,30min and60min. Capture arrival/latch/scene/EGL/codec/enqueue/write rates and p50/p95/p99 duration; drops/withheld/queue items+bytes+oldest age if instrumented; reconnect episodes; receiver timestamp/chirp markers for actualFPS/drift.
5. Game frame-time/input latency through supported OEM/Perfetto data, not app renderFPS; CPU/PSS/GC; GPU counters only available/documented. OS thermal status, supported headroom cadence; battery°C/level/current with true units/sign and missing values. Record diagnostic overhead.
6. Stop for OS/device safety warnings or concerning user symptoms, never force continued load. Acceptance numerical limits must be agreed from game-only/known-good matched baselines, not invented degrees/FPS/battery budgets. Attribute stage workload before claiming dominant heat source.

Low/mid plan in DEVICE-COMPATIBILITY.md. Owner needn't operate PC/ADB; existing bounded app exports and human protocol possible, engineering instrumentation later needs authorization/hardware. No physical test completed.

