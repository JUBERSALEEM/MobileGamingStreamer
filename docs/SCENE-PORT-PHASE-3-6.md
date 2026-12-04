# Scene port continuation: phases 3–6 work and open gates

This is a continuation batch, NOT a claim that the port or these phases are complete.
See `ARCSTREAM-SCENE-PORT-PLAN.md` and `SCENE-PORT-PHASE-0-2.md` for pinned baselines and the still-open device reproduction gate.

## Changes in this batch

### Geometry compatibility (prerequisite carried forward)

- Added `LegacyScenePlanAdapter`: converts already-resolved resting TEXT/IMAGE pixel quads into normalized plate geometry, preserving centre, extents, rotation, visibility and lock. Rejects malformed, degenerate, sheared/reflected quads and screen-as-overlay conversion. Returns null for unsupported conversion; never writes or resets the old scene store.
- Normalized NDC generation now calls the same `SceneTransformResolve.cornersToNdc` used by existing overlay rendering, instead of keeping another conversion formula.
- Added round-trip fixtures for rotated text/image quads in portrait and landscape and resolution-scaled placement.
- This adapter is intentionally NOT yet wired to change live overlay slots or saved scenes. It bridges rendered plate geometry, not raw source-image crop/style semantics. Pixel validation is still required before enabling that change.

### Phase 3 — editor safety (partial)

- Existing editor gesture coroutine now refreshes mutation/selection callbacks through `rememberUpdatedState`.
- Canvas dimension/touch-slop changes restart the gesture detector, preventing an old pointer loop from continuing with the previous orientation's coordinate frame.
- Cancellation clears snap guides via `finally`.
- In-flight move/resize/rotate stops if its target is deleted, disabled or locked.
- Existing viewport coordinate policy is retained: unlike ARCSTREAM's zoomed child nodes, MGS transforms its drawing while handling gestures on the outer canvas. Removing MGS's inverse viewport zoom would be incorrect; no blind pointer-formula replacement was made.
- Pending: full normalized-model editor port, independent width/height resizing, first-class screen manipulation, framing/background controls and device interaction/accessibility tests.

### Phase 4 — media preview handling (partial)

- Image/video-poster preview decode moved out of synchronous composition into `produceState` + IO dispatch.
- Requests are keyed by layer ID/kind/URI, not measured geometry: dragging/rotating no longer inherently re-decodes thumbnails when media identity is unchanged.
- Changed requests clear obsolete pictures; coroutine cancellation prevents obsolete results being published into a newer request. This does not promise immediate cancellation of an Android native decode already in progress.
- No bitmap is manually recycled while Compose may still draw it; no duplicate capture session, decoder ticker or broadcast provider introduced.
- Existing real CLOCK/TIMER/VIEWERS/STATUS, video renderers and linked source semantics remain unchanged.
- Pending: normalized source/provider parity, background port, memory/decode benchmarking, URI revoke tests, actual video-preview parity (posters remain posters) and explicit camera scope.

### Phase 5 — live safety regression guards (partial, test additions)

- Added `ScenePortLiveSafetyTest` around existing policy: staged edit → in-flight guard → failed delivery/retry → confirmed apply, in-place switch vs noop, invalid draft refusal, inactive editor refusal, and terminal controller release.
- Added a read-only adapter guard demonstrating no legacy scene serialization mutation and preserving the existing widget-kind set.
- No second `BroadcastSceneHolder`, transition clock or programme controller was introduced. Existing ack-confirmed apply and source-owned lifecycle remain the authorities.
- Pending: atomic normalized scene/revision/transition integration, stale callback and concurrent switching proof, actual decoder/GL cleanup tests during rapid takes. Pure policy tests are not equivalent to these integration checks.

## Phase 6 — validation status and matrix

Executed here: 91 Python source tests passed, duplicate-import audit clean, `git diff --check` clean.
NOT executed: new Kotlin tests or Android compilation, instrumentation, APK/CI, receiver playback or physical-device gesture/performance checks. This workspace has no `java` or `gradle` executable available; no build workflow was dispatched. APK/version/release are unchanged.

| Gate | Required evidence | Status |
| --- | --- | --- |
| Compile + JVM suite | Existing unit suite plus NormalizedScenePlanTest, SceneCapturePlanBridgeTest, LegacyScenePlanAdapterTest, ScenePortLiveSafetyTest | Pending |
| Editor gestures | Tap overlap, drag interior, rotate, resize, lock/delete mid-drag, rotate device mid-drag, 1x/2x zoom, empty-space pan, pinch | Pending device/instrumentation |
| Preview media | Large PNG/video poster; dragging without repeated decode; rapid URI replacement; navigation during decode; permission revoke | Pending |
| Geometry parity | Asymmetric screen + upright text + transparent image, measured corner locations in preview and decoded output | Pending |
| Source parity | Supported background/video/widget combinations, missing files, linked sources and alternate orientation | Pending |
| Programme safety | Edit without take; failed apply/retry; rapid take; transition interruption; deleted live scene; projection revoke | Pending integration/device |
| Lifecycle/performance | Repeated open/edit/switch/stop, bounded memory, frame pacing, thermal behavior; no stale callback or leaked surface/player | Pending measurement |
| Receiver acceptance | Actual private RTMP receiver output in portrait/landscape at supported resolutions/scaling/crop | Pending |

## Next implementation gate

Do not declare phases 3–6 finished or publish this as a repaired scene engine. First compile/run the new Kotlin suite and reproduce the device failure. Then wire the normalized adapter into preview and GL together behind a reversible compatibility boundary, prove pixel parity, and only then expand the model/editor/storage migration. No destructive migration or full renderer replacement should bypass this gate.
