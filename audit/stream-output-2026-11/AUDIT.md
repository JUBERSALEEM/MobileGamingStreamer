# Landscape + portrait stream-output audit

**Audit date:** 2026-11-25 (workspace date). Screenshot filenames contain later dates; their filenames are not treated as an execution timeline.

**Baseline:** `53d27e9`, app v0.5.56/code 67; previously built application source `b8a402e7b4938f6d1d047218a1058ad43dd03a6b`. **Scope:** static, end-to-end code review of landscape, portrait and simultaneous outputs; capture, geometry, composition, codec/transport boundaries, switching, recovery and verification. No application or workflow changes made for this audit. No new build, emulator capture, physical reproduction or soak test performed.

## Investigation status — OPEN

The tiny-gameplay incident is **not root-cause closed**. This report is an evolving investigation, not a completed diagnosis. Follow-up executed production Kotlin geometry/teardown probes and numerical analysis of the actual supplied screenshot; see [DEEP-DEBUG.md](DEEP-DEBUG.md) and `debug/`. No application/workflow changes or physical stream reproduction have been made. V09 below has been withdrawn after examining Android EGL implementation evidence.

**Repair follow-up:** v0.5.57 now has an implemented bitmap correction, capture buffer/resize-order repair and passing actual Android graphics/MediaProjection tests. The earlier no-Android-execution statements describe the original audit baseline. See [REPAIR-VALIDATION.md](REPAIR-VALIDATION.md) for the tested commit and precise remaining limitations. The physical tiny-gameplay incident is not automatically closed by these results.

## Executive verdict

**The output engine is not visually accepted.** User playback evidence shows a tiny gameplay patch in a black landscape frame and upside-down “MGS • LIVE”. Passing CI, a running application, connected RTMP, correct encoder dimensions and a compiled shader do not contradict that evidence: none proves rendered content coverage.

The problem is broader than swapping width and height. There are two materially different graphics engines, several geometry authorities, a supposedly direct fallback that uses the same compositor, unsafe capture replacement assumptions, and no pixel-level acceptance boundary. Recommend a **complete video-engine replacement behind stable application/audio/transport interfaces**, delivered in gated phases—not another set of local orientation patches and not a one-shot unverified rewrite.

### What is and is not established

* **Established code defect:** bitmap UV orientation is inconsistent with the bottom-first overlay quad. This explains inverted bitmap text; it does **not** explain a tiny game image.
* **Established architectural defects:** shared and independent outputs have different rendering/feature paths; “direct” fallback is compositor-dependent; live source replacement creates a new VirtualDisplay on the retained projection; resize notification can be dropped during scene startup.
* **Established verification gap:** current gates can pass while pixels are wrongly scaled, cropped, flipped or black.
* **Not established:** the exact causal chain that produced the tiny gameplay patch on the user's device. Candidate boundaries are identified below. Do not market the replacement as fixing that symptom until decoded receiver frames pass.

## 1. Current execution paths

Source locations below are relative to `app/src/main/java/com/jubersaleem/mobilegamingstreamer/` unless otherwise stated; line numbers refer to the baseline.

### A. One output / identical rendering profiles

`MainActivity` builds destination plans → `DestinationRouting`/`DualOutputPlan.sameRendering` choose shared mode → `RtmpBroadcastService` prepares `MultiRtmpStream`/RootEncoder → `SceneSource` (also underneath `ScreenSource`) → projection VirtualDisplay → capture OES texture → `SceneCompositorGL` applies crop/viewport and overlays → EGL window backed by RootEncoder SurfaceTexture → RootEncoder camera/filter/screen render stages → codec surface → encoder → RTMP destinations.

This graph applies capture-to-output placement before passing through a second GL engine. Source dimensions, compositor layout, consumer buffer dimensions, RootEncoder encoder dimensions and its portrait viewport state must all agree. `setStreamIsPortrait` is not proof that the earlier compositor drew correct pixels.

### B. Distinct rendering profiles / landscape + portrait together

Routing selects independent mode → `RtmpBroadcastService.startDual…` constructs `DualOutputEngine` → one capture VirtualDisplay/OES texture → per-output `OutputTransform` → `OutputGlProgram` draws directly into each codec EGL surface → `OutputPipeline` drains to its transport.

`DualOutputEngine.drawPipeline` (937–968) samples capture directly. It does not call the scene compositor or shared-mode quality filter. A different profile can therefore change not only geometry/encoder count but the picture feature set.

### C. Preserve these working boundaries

Per-destination orientation, crop, bitrate and transport identity must remain independent. `sameRendering` considers more than dimensions; do not replace it with dimension-only grouping. Keep the maximum-two independent-output policy until measured hardware evidence permits more. Preserve separate SPS/PPS and reconnect keyframe gates per encoded rendition. Preserve the existing sample-clock/audio-mixer work; a video replacement is not authorization to rebase audio timestamps or change speaker/accessibility policy.

## 2. Evidence-ranked findings

Severity: **P0** release-blocking correctness; **P1** high lifecycle/reliability or feature impact; **P2** hardening/contract weakness. “Confirmed” describes the code behavior, not a physical reproduction.

| ID | Severity / certainty | Finding and evidence | Consequence / required disposition |
|---|---|---|---|
| V01 | P0 / confirmed mapping defect | `scene/SceneTextLayer.kt:107+` emits bottom-first NDC vertices. `SceneCompositorGL.kt:2403–2428,2510–2514` uses bottom-first `(0,0)` texture coordinates for uploaded Android bitmaps, without an overlay-specific vertical transform. | Bitmap top row is mapped to bottom. Define distinct bitmap, OES and FBO orientation contracts; assert readable asymmetric text in GPU and decoded-output tests. Explains inverted overlay, not tiny gameplay. |
| V02 | P0 / confirmed architecture gap | Shared graph uses scene composition and RootEncoder filters; `capture/DualOutputEngine.kt:937–968` directly invokes `OutputGlProgram`, whose fragment shader only samples OES (`OutputGlProgram.kt:55–62`). | Mixed landscape/portrait does not inherit scene/grade semantics. Replace both graphs with one render graph. Do not silently drop scene/quality features when adding a destination. |
| V03 | P1 / confirmed fallback dependency | `capture/ScreenSource.kt:18–29` delegates to `SceneSource`. Service fallback (`RtmpBroadcastService.kt:278–305`) swaps SceneSource to ScreenSource and describes it as direct capture. | Compositor/context/geometry failures are not isolated by this fallback. Remove this false recovery promise; implement explicit graph degradation on the same capture session or truthful terminal failure. |
| V04 | P1 / confirmed path; platform-dependent failure | Service scene/screen swaps (`RtmpBroadcastService.kt:1252–1298`) retain projection. `SceneSource.start:198` creates a display each time. RootEncoder `StreamBase.changeVideoSource` stops old source and starts replacement; rollback can start old again. | Android 14+ session rules prohibit calling createVirtualDisplay twice on the same MediaProjection. Releasing old display does not make the projection a reusable capture-session token. Own one display per projection grant; scene changes must not replace capture. Explicit new consent after revoked/consumed session. Verify targeted OS/device behavior. |
| V05 | P1 / confirmed race window, occurrence unmeasured | `SceneSource.kt:168–174` discards resize when `virtualDisplay` is null; callback registration occurs at 190 and display assignment only at 204. Startup uses full-display metrics at 191–202. | An early app-window/rotation resize can be lost and never replayed. Source can retain full-display aspect while captured content differs. Retain latest size/version before attachment; apply atomically after creation and before next valid frame. |
| V06 | P1 / confirmed verification gap | `OutputOrientationContract.kt:5–12` checks dimensions/rotation only. `OutputPipeline.kt:530–539` invokes it; service calls these canvases “codec output format verified” at 2568–2580. Existing install script only installs/launches/screenshots application UI and checks process liveness. | Correct SPS dimensions permit tiny content and inverted overlays. Add GPU readback and decoded stream frame assertions; keep these distinct from connection/format readiness in UI/reports. |
| V07 | P1 / confirmed unsafe timeout semantics | `SceneCompositorGL.kt:451–475` posts and blocks without a same-looper fast path; timeout does not cancel work. Lifecycle/init/teardown use bounded waits; service source swaps can run on main handler. | Same-owner invocation waits on itself; slow GPU/asset work can block service/UI and execute after caller assumes failure. Move lifecycle commands off main, use serial ownership + generation checks + completion acknowledgments. A timeout means unresolved ownership, not completed cleanup. |
| V08 | P1 / confirmed race possibility | `OutputPipeline.kt:588–613` waits only one second for drain thread, clears its reference and stops/releases codec without proving thread exit. | Delayed drain/send work can still access codec during release. Drain owner must acknowledge quiescence before codec destruction; timeout quarantines session rather than reporting clean closure. Inject stalled-drain tests. |
| V09 | WITHDRAWN as a fault diagnosis | Follow-up examined Android EGL display implementation: `initialize()` increments `refs`; `terminate()` returns early while another reference exists. See DEEP-DEBUG.md for immutable source reference. | Two balanced Android EGL owners using the default display are not, by themselves, evidence that stopping one destroys the other's context. Do not use this as an explanation for the screenshot. Unbalanced initialization/termination or late cleanup would need separate evidence. |
| V10 | P2 / confirmed fail-open wire handling | `destinations/DestinationPlanCodec.kt:174–213` skips malformed rows and maps every non-PORTRAIT orientation string to LANDSCAPE at 203. | Corrupt plans can lose destinations or become landscape rather than fail as a whole. Versioned typed plan must reject invalid enum/duplicate IDs/partial decode before acquiring resources. Keep explicit legacy migration separate. |
| V11 | P1 / confirmed measurement boundary | `EncoderCapabilityProbe.comboAnswer` checks individual advertised size/rate. `DualOutputPlan.MAX_INDEPENDENT_PIPELINES=2` explicitly says this is permission to attempt, not sustained-device proof. | Two individually supported encoders do not establish concurrent throughput/thermal sustainability. Preserve honest UNKNOWN status, add real concurrent prepare/start qualification and sustained frame measurements; no silent profile/orientation copying. |

**V12 — P1, reproduced teardown acknowledgment defect:** production `SceneTeardownLedger` reports complete and suppresses retries even when the EGL action returns without freeing anything. The Android wrapper does exactly that on a failed/timed-out GL wait: `releaseEgl()` ignores the Boolean from `runOnGlThread`; `quitThread()` can then remove queued cleanup. The fault-injection probe executes the actual ledger and confirms this mismatch. This is a resource/lifecycle defect, not established as the tiny-image cause.

### Other correctness details to retain in redesign

* `OutputGlProgram.draw:125–130` clears full canvas then uses destination viewport: appropriate for FIT, but GL viewport origin is bottom-left while general placement rectangles are top-left. Current centered FIT geometry usually masks the distinction; any future asymmetric destination placement must use an explicit conversion, as scene capture draw already does at 643–645.
* Producer SurfaceTexture matrix must be applied exactly once. Android may already contain letterboxing in captured pixels; no later FILL calculation can recover pixels absent from that input. Keep capture content size distinct from physical display and output canvas size.
* `DualOutputEngine.applyPendingCaptureSize:907–934` has a better mailbox/render-owner pattern than SceneSource's immediate callback path, but it is not sufficient evidence of correct on-device resize pixels. Size changes must invalidate the old latched frame and carry a geometry epoch through rendering.
* Review premultiplied-alpha bitmap blending and every layer type in pixel tests. The current bitmap blend uses SRC_ALPHA/ONE_MINUS_SRC_ALPHA; do not assume all decoded/generated assets have identical premultiplication. This is a follow-up test requirement, not a proven cause of either reported symptom.

## 3. Tiny-gameplay root-cause investigation—not a guessed diagnosis

### Known observations

The received landscape frame remains landscape; gameplay occupies only a small patch inside black, while a scene overlay is inverted. Therefore “both outputs are portrait” is not an adequate explanation. Overlay appearance implicates a scene-composited frame somewhere in that session, but screenshots alone do not identify every active route, profile or intermediate surface size.

### Candidate boundaries, in priority order

1. **Capture content vs producer buffer:** full-screen metrics used initially; early app-window resize may be discarded (V05). Android can bake bars/scaling into the source before GL receives it.
2. **Compositor canvas vs actual output EGL window:** compositor uses layout dimensions for viewport; actual producer/consumer surface dimensions need measurement, not assumptions based on `setDefaultBufferSize` calls.
3. **Second GL stage:** shared path can apply another camera/encoder viewport/rotation policy. RootEncoder's encoder viewport calculation depends on orientation state; mismatched state can reduce coverage despite correct codec dimensions. Current code sets orientation deliberately, so a mismatch is a hypothesis, not a demonstrated execution.
4. **Crop/UV/scene state:** persisted scaling/crop placement plus producer matrix can change visible content. Inspect the exact resolved plan/scene and matrices for the failing session; do not reset saved settings to hide the issue.
5. **Receiver:** verify decoded elementary pixels before blaming playback. Browser screenshot scaling is not itself evidence the encoder is correct.

### Required discriminating capture

Use a deterministic asymmetric source with labelled corners, a center cross, nonblack background, moving frame counter and a known crop target. At one session/geometry epoch record: requested + selected plans (redacted); captured content size; VirtualDisplay size; input default/latched buffer facts; producer transform; crop rectangle; destination rectangle; viewport/scissor/FBO; actual EGL window width/height via eglQuerySurface; RootEncoder intermediate dimensions/orientation; codec format/crop; final decoded receiver frame.

Sample **A** captured texture normalized to FBO, **B** composed output before library ingestion, **C** final codec-input rendering where feasible, **D** decoded RTMP frame. First boundary where corner/coverage expectations fail localizes the defect. Readback must use the correct current context and pack alignment and must not run every live frame. Privacy: synthetic source only by default; no game-screen dumps, URLs/keys/tokens or microphone content in ordinary logs.

## 4. Test evidence and limitations

Existing pure transform, lifecycle, routing and source-contract tests are useful but do not execute the full graphics pipeline on the user's GPU. Source-string checks can assert the presence of APIs while missing wrong state/order. Emulator install-and-launch is a packaging gate, not stream acceptance. Prior successful workflow `46459890118` remains evidence of tests/lint/package/install/launch only. No current physical-pixel, receiver-decoding, rotation soak or 100-cycle claim is justified.

Review includes service startup/swap/fallback branches, scene lifecycle/GL/layers, independent render/resize/codec/release paths, routing/profile/plan handoff, transform contracts, capability probing, tests and install workflow. This is not a line-by-line audit of every unrelated audio/UI/OAuth class, driver implementation or all possible device behavior. Static audit cannot honestly certify an exhaustive list of runtime defects.

## 5. Dependency evidence / reproducibility

Pinned dependency: RootEncoder **2.8.1**, declared in `app/build.gradle.kts:111`; upstream tag resolved during audit to commit `cca548ab7942ab50d34dede272d5da90d46c6b67`.

Relevant upstream sources at that immutable commit:

* `library/src/main/java/com/pedro/library/base/StreamBase.kt`: prepareVideo, changeVideoSource, startSources (524+) and stopSources (538+).
* `library/src/main/java/com/pedro/library/view/GlStreamInterface.kt`: orientation config, encoder dimensions and portrait flag.
* `encoder/src/main/java/com/pedro/encoder/input/gl/render/CameraRender.java`, `ScreenRender.java` and `encoder/src/main/java/com/pedro/encoder/utils/gl/SizeCalculator.java`: producer matrix and encoder viewport stages.

Base URL: https://github.com/pedroSG94/RootEncoder/tree/cca548ab7942ab50d34dede272d5da90d46c6b67 . Recheck dependency semantics if version changes. Android 14+ MediaProjection session behavior must also be exercised on target-SDK builds, not inferred from a desktop unit test.

**Next document:** [ENGINE-REPLACEMENT-PLAN.md](ENGINE-REPLACEMENT-PLAN.md). It defines the replacement boundaries, phases, acceptance gates and retirement strategy. No implementation is implied by this report.
