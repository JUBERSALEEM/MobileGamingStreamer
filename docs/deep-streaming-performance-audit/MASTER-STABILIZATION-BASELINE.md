# Master stabilization — baseline and staged execution

Status: **PARTIALLY VERIFIED — NOT RELEASE APPROVED**. This is a new staged engineering run, not a claim that the full architecture/physical qualification mission is complete.

## Repository preservation before implementation

- Requested repository/branch confirmed: `JUBERSALEEM/MobileGamingStreamer`, `arena/335c0c6e-mobilegamingstreamer`.
- Initially restored Git HEAD: `e1dc6cb372e28c9e91da9b5d046bc623487db47f`. Status contained 511 apparent entries (188 modified, 5 deleted, 318 untracked entries, including directories).
- Fetched only the active branch. All **1,372** remote tracked files at `f2bff8e561516eafd179af4799cc37111fe25b8b` matched workspace blob hashes; none missing/different. Verified ancestor relation. Aligned stale index with `git read-tree` and fast-forwarded the existing branch; no workspace file overwrite/reset/clean/checkout/history rewrite. Result: clean status.
- Engineering baseline: **f2bff8e561516eafd179af4799cc37111fe25b8b**. User-named `2d2dcb8` is historical, not current source. Preserve capture-drain correction, preview clock repair, and floating Audio tab.
- No signing file modifications. New request's verification-before-commit restriction applies to new work; no automatic preservation commit is needed.

## Baseline evidence boundaries

Prior exact runtime `b32b214b01c7c7c985fe33016cf5ce469360acfc` (baseline differs only in documentation): CI 47159102107 succeeded; app 2785 / scene 231 / RTMP 67 tests, zero failures/errors/skips. Native 7 pass / 3 hardware skips / 0 failures. These are historical results, not a new test execution. See FLOATING-AUDIO-FOLLOWUP.md for immutable APK identity.

No physical S25 Ultra is attached/available. No baseline BGMI delivered FPS, frame age/p50/p95/p99, GPU completion cost, gameplay responsiveness, temperatures, receiver AV synchronization or 30/60/120-minute endurance measurements exist in this environment. Mark all such measurements **BLOCKED**, never zero or pass. Emulator capacity skips do not establish hardware concurrency support.

## Current traced ownership map (audit in progress)

```text
Activity / Android consent -> RtmpBroadcastService (main Handler; session identity/consent lease)
  -> MediaProjection (single active capture; Android revocation callback)
  -> DualOutputEngine VirtualDisplay -> Surface -> SurfaceTexture/OES
     callback/main Handler -> synchronized arrival counter + pending flag
     DualOutput render owner -> updateTexImage / transform / size application
       -> DirectSceneGlRenderer / per-output scene composition (shared owner)
       -> immutable RGBA slots + producer EGL fence
       -> IsolatedEncoderSurface worker (one per actual encoder group)
          eglWaitSync -> sample slot -> glFinish -> codec-window swap
          -> OutputPipeline MediaCodec callbacks -> destination-specific RTMP queues
       -> NativeScenePreview on same render owner (common blocking boundary)
  shared ProcessedMixAudioSource -> shared audio encoder / session media clock
     -> each healthy destination's audio delivery
  release executor -> stop producers, join native owners, retire resources
     -> completion future -> service releases CaptureOwnership lease
```

- Per-session: projection grant, VirtualDisplay, acquisition texture, render owner, audio source/clock. Capture failure is common, not independent output failure.
- Per-compatible encoder group: codec/presentation slots; compatible destinations can share encoded work. Separate destination transport generation does not prove independent GPU scheduling.
- Per-destination: RTMP session/generation/retry/queue/health. Network writes must remain off render owner.
- Render work is sequential; presentation workers bound codec-window backpressure but cannot isolate a GPU-wide driver hang. `glFinish` still exists every consumed frame; do not remove before completion ownership proof.
- Release deliberately waits for native completion rather than deleting resources in use. A permanently blocked driver can retain the capture lease. Bounded reporting/recovery remains to audit; do not replace safe joins with unsafe forced deletion.

Locations: `capture/DualOutputEngine.kt` renderLoop/applyPendingCaptureSize/createVirtualDisplay/releaseInternal; `capture/IsolatedEncoderSurface.kt` submit/consume/retireProducer; `capture/OutputFrameMailbox.kt`; service onConfigurationChanged/start/stop and releaseCaptureOwnership. This map is not a substitute for completing the full caller, shared-path, effects, networking and audio audits.

## Confirmed source defect selected for next regression (Stage B)

**P0-CAPTURE-SIZE-AUTHORITY — VERIFIED source hazard, phone incident causality NOT VERIFIED.**

- Locations: `RtmpBroadcastService.onConfigurationChanged` unconditionally forwards physical display bounds to `DualOutputEngine.onDisplaySizeChanged`; `captureResizeCallback.onCapturedContentResize` also publishes authoritative projection content bounds. Both write `CaptureSizeMailbox`, which currently accepts the last writer without source priority.
- Runtime path: on Android 34+, a valid app-only content-size callback may be followed by a display-configuration event. The latter can replace the pending content size or trigger a second resize after it is consumed. App-only content bounds need not equal physical screen bounds.
- Root cause: thread safety serializes writes but does not preserve dimension authority. Latest wall-clock arrival is not necessarily the correct source.
- Proposed bounded correction: once a valid PROJECTION_CONTENT observation exists in this mailbox/session, reject DISPLAY_CONFIGURATION fallback until clear/new session. Preserve fallback for older Android and before first authoritative observation. Preserve coalescing of subsequent valid content sizes. Invalid callbacks must not suppress fallback. Keep synchronized ownership.
- Regression risk: a platform that stops content callbacks after initially supplying one must not silently substitute unrelated display bounds; such capture stalls still need honest diagnostics/legitimate recovery. This change alone does not prove pixel dimensions or fix all resize lifecycle defects.
- Verification: baseline failing pure regression, current unit tests including concurrency/lifecycle/invalid bounds, unchanged pending-buffer drain contracts, exact-source Android tests/lint/build/native rotation execution.

## Toolchain audit (initial)

No Gradle wrapper scripts/JAR/properties are tracked. CI installs **Gradle 8.13**, Temurin **JDK 17**, Ubuntu latest. AGP **8.13.2**, Kotlin/Compose plugin **2.2.20**, protobuf plugin **0.9.5**, protoc **4.31.1**. App compile/target SDK **36**, minimum **29**, version **0.5.77 / 88**. RTMP module minimum 21. Java/Kotlin bytecode target 17. App Robolectric **4.17**, scene Robolectric **4.14.1**; RootEncoder common/library **2.8.1**, locally included RTMP and scene modules. No NDK/CMake configuration observed in module builds; do not invent native compiler versions. Build Tools version is not explicitly pinned and must be recorded from exact CI runner rather than guessed. SDK/Gradle absent locally; Maven/Google hosts are unavailable under sandbox network policy. Use existing artifact-only candidate CI for Android execution. No unrelated upgrades planned.

Debug signing is existing repository development key. Release variant also uses it; **not production Play signing**, so release approval is blocked regardless of debug compilation.

## Mandatory gate register at baseline

| Gate | Status | Missing evidence/work |
|---|---|---|
| Capture | PARTIALLY VERIFIED | Native arrival/acquisition rotations exist; actual acquired dimensions/pixels reaching encoder, continuous stall/recovery and revocation/recreation matrix incomplete |
| GPU ownership | PARTIALLY VERIFIED | Bounded slots/fences; device completion measurement/context-loss/native hang matrix incomplete |
| Rendering / encoder | BLOCKED (physical) | Sustained delivered FPS/frame age/throughput under BGMI |
| Thermal | NOT VERIFIED | Existing policies limit preview/speculation, not encoded workload; no validated actual workload governor or physical tiers |
| Dual-output | PARTIALLY VERIFIED | Separate transport generations/workers; full asymmetric composition/failure/receiver tests incomplete |
| Network / AV | PARTIALLY VERIFIED | Existing policies/tests not full failure injection or receiver synchronization proof |
| Cleanup | PARTIALLY VERIFIED | Safe retirement present, permanently blocked native owners remain a limitation |
| Diagnostics | PARTIALLY VERIFIED | Bounded probe exists; glFinish/fence timing and full independent freshness health missing |
| Automated | PARTIALLY VERIFIED | Historical CI green; broad script stale watchdog literal assertion known failing, must repair by stronger behavioral wiring checks, not remove coverage |
| Physical / endurance | BLOCKED | S25 Ultra BGMI + receivers, controlled 30/60/120-minute staged profiles |
| APK / exact CI | VERIFIED (historical only) | Fresh exact-source candidate required after new changes |

## Stage order and stop conditions

A: continue complete source/runtime audit and inventory; this report is an initial checkpoint, not completion of the entire audit.
B: reproduce/fix capture-size authority first; complete stronger timestamp/pixel/encoded-frame readiness, continuous state/recovery coverage before marking capture gate passed.
C–G: GPU timing/ownership optimization, real encoded-workload thermal governor, asymmetric output recovery, transport/AV, lifecycle/diagnostics remain **NOT VERIFIED / NOT COMPLETED**. Do not infer them from Stage B tests.
H: exact-source automated CI and fresh APK can proceed for a bounded Stage B candidate; production/physical/endurance approval cannot.
