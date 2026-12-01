# ARCSTREAM scene port: source audit and phased plan

## Reference and scope

Reference repository: https://github.com/JUBERSALEEM/ARCSTREAM/tree/arena/b0736c01-arcstream
Pinned source commit: `5f170da02755319a848cdb6b920be0b6b58ea770`.

Fetched read-only without switching the working branch. Source was extracted outside the repository for inspection. This is a core-path source audit, not exhaustive execution or proof of every feature. No production code was ported, Android build run, CI dispatched, or device evidence collected for this audit. Existing uncommitted UI work remains intact.

## Executive decision

Port the reference's scene editing and normalized composition architecture, but do not copy its entire broadcasting stack. Its capture-to-encoder architecture differs materially from MGS. First prove an adapter from the shared scene contract into our GL renderer. Full renderer replacement requires a separate, measured feasibility gate. An editor-only replacement is insufficient: screen placement must affect encoded output, not merely a preview box.

## Source findings

Paths below are relative to `app/src/main/java/com/arcstream/studio/` in the reference.

1. `ui/model/StudioModels.kt`: `SceneLayer` stores normalized x/y/w/h, rotation, visibility, lock, media URI/aspect, placement intent, source crop, camera facing/zoom and timer epoch. Source kinds include SCREEN, CAMERA, IMAGE, VIDEO, TEXT, CHAT, ALERT and TIMER. `SceneState` owns sources, background, aspect and transition. This is not a drop-in match to MGS's anchor/pixel-offset/percentage-scale overlay model.
2. `ui/model/SceneGeometry.kt`, `ScenePointerCoordinates.kt`, `SourceCrop.kt`, `SceneRenderPlan.kt`: explicit canvas/content distinction; pointer deltas become scene fractions; crop is separate from box and fit. Render plan resolves visible layers in list order into output pixels. `FitMath` is shared rendering arithmetic. Normalized placement and explicit crop are the most valuable port targets.
3. `ui/components/SceneCanvas.kt` (~1,497 lines), `SceneEditorScreen.kt` (~2,004): selection, manipulation handles, zoom, source inspector, framing controls and background controls. These depend on ARCSTREAM UI/model/capture providers, so copying the two composables alone will not produce a working editor. Extract reusable behavior, use MGS theme components, and split rather than import another large coupled screen.
4. `engine/BroadcastSceneHolder.kt`: separates editor scene from programme scene; take-to-air transitions; reconciles visible camera/video/animated-image sources across editor, programme and transitions. Useful semantics, but its global singleton and separate volatile fields should not simply become another state authority alongside MGS's existing apply/controller paths.
5. `engine/SceneCompositor.kt` (~475 lines): Android Canvas renderer with bitmap source provider; no EGL/OES pipeline. Renderer consumes plan and fit math, handles backgrounds and layer transforms. Its comments describing GPU acceleration/performance are not measured evidence.
6. `engine/BroadcastPipeline.kt`, `composeFrame`: actual implementation uses `surface.lockCanvas(null)`, then `unlockCanvasAndPost`, NOT `lockHardwareCanvas`. Therefore a claim that this path is automatically hardware accelerated or guaranteed fast is unsupported. Codec-surface Canvas compatibility and sustained performance need device validation before any adoption.
7. `capture/ScreenCaptureService.kt`: ImageReader capture capped at 1440px long edge; explicit RGBA row/pixel-stride packing into bitmap frames, frame sequence/time, content-resize callback. This incurs CPU copy/bitmap work unlike MGS's SurfaceTexture/OES route. A 2K output would upscale screen pixels when capture exceeds this cap. Do not silently adopt the cap or replace our capture service.
8. `engine/BroadcastSceneHolder.kt`, `cardFor`: TEXT/CHAT/ALERT/TIMER route through widget cards; timer has generated clock content, but CHAT/ALERT are not evidence of real event integrations. Preserve MGS CLOCK/VIEWERS/STATUS functionality rather than downgrading to labelled cards.
9. `ui/model/SceneStore.kt`: atomic JSON writes to `arc_scenes.json`, schema field 1, stable IDs and defaults. Load uses plain file read wrapped in `runCatching` and returns null on failure. A schema field is not a complete migration strategy or recovery UX. Do not replace MGS storage with this file format directly.
10. Tests exist for geometry, framing defaults, pointer conversion, ordering, store transforms and transitions. `androidTest/.../SceneCanvasInteractionTest.kt` includes overlapping-layer selection, interior drag, 2x zoom, portrait movement, resize and lock. None were executed in this audit; existence is not passing or playback evidence.

## Current MGS integration boundaries

- `scene/SceneConfig.kt`: versioned codec, anchor-based overlay data, existing CLOCK/TIMER/VIEWERS/STATUS kinds.
- `scene/SceneTransform.kt`: pixel translation/percent scale/rotation, shared resolved quads. Normalized rectangles cannot be substituted field-for-field.
- `studio/canvas/SceneCanvas.kt`, `SceneCanvasGestures.kt`, `ScenePreviewMeasure.kt`: current editor/preview integration.
- `scene/SceneSource.kt`, `SceneCompositorGL.kt`: capture and GL owner lifecycle; capture is currently composed separately from overlay slots, not simply another arbitrary source kind in the model.
- `ScenePrefsStore.kt`, `scene/SceneCollectionStore.kt`, `SceneLiveApply.kt`: persistence and live delivery boundaries to reconcile, not bypass.
- Preserve saved destination FIT/FILL/crop, producer matrix composition, bitmap UV orientation fixes, service-owned stream lifecycle, real widgets and existing audio/auth/network paths.

## Port / adapt / retain / reject manifest

| Reference module | Decision | Required integration |
| --- | --- | --- |
| SceneGeometry, ScenePointerCoordinates, SourceCrop, FitMath | Adapt/port pure logic + tests | Package names, bounds, legacy units and rotated/zoomed hit testing |
| SceneLayer/SceneState/SceneRenderPlan | Adapt into canonical scene contract | First-class screen source, MGS source kinds, immutable snapshot, stable IDs |
| SceneCanvas + SceneEditorScreen | Port behavior in smaller components | MGS actions/routes/themes, keyboard/accessibility, editor gesture ownership |
| SceneBackground + controls | Adapt | Shared preview/GL background semantics and texture budget |
| SceneStore | Retain MGS store; adapt atomic/recovery ideas | Versioned reversible migration, permission/missing-file handling |
| BroadcastSceneHolder | Adapt semantics only | One session/controller authority; atomic scene+transition snapshot |
| SceneCompositor (Canvas) | Reference/oracle, production adoption deferred | Codec surface feasibility, performance/quality gate, no competing permanent renderer |
| ScreenCaptureService and frame registry | Retain MGS production capture | Port useful freshness diagnostics; no second MediaProjection/poller |
| Video/camera/image providers | Evaluate per feature | Visibility/session lifetimes, URI grants, memory bounds; no duplicate decoders |
| BroadcastPipeline/Service, RTMP/audio/encoder/auth | Do not port as part of scene work | Keep existing MGS behavior and constraints |
| CHAT/ALERT labelled cards | Do not present as live integration | Disable unsupported functions or clearly label their actual behavior |

## Phases and gates

### 0 — Reproduce and preserve
- Preserve current uncommitted work and pin both source SHAs; inventory persisted scene/version formats.
- Record current failure separately for editor, preview, raw capture and encoded output in portrait/landscape.
- Fixtures: asymmetric corner-labelled capture, upright text, transparent PNG, rotated rectangle and short video.
- Gate: reproducible symptom and a baseline; no claim that the reference already fixes the device failure.

### 1 — Canonical contract and migration design
- Specify normalized box, rotation pivot, crop/fit order, alpha, lock/visibility, z order, source dimensions and background.
- Define output canvas independent of capture orientation and editor viewport zoom.
- Add first-class screen placement semantics; explicitly define legacy full-frame capture conversion.
- Design conversion from anchored pixel/scale transforms; preserve legacy widgets, IDs and collections. Export/backup before migration, keep old data until verified, and report unsupported conversions.
- Gate: fixture round trips and proportional placement across output resolutions; no silent scene loss.

### 2 — Pure geometry and renderer bridge spike
- Port/adapt geometry/crop/pointer tests and produce resolved render snapshots.
- Bridge one SCREEN, TEXT and IMAGE layer into existing GL output using the same resolved geometry as preview.
- Validate bitmap vs OES UVs independently; do not apply producer flip/crop twice.
- Gate: measured pixel positions and orientation match reference fixtures in preview and encoded output. If GL integration is blocked, evaluate Canvas separately before choosing a renderer, not after a wholesale rewrite.

### 3 — Editor behavior port
- Port selection/hit order, interior drag, independent resize, rotation, zoom, lock/hide/reorder and framing inspector.
- Keep MGS theming and navigation; gesture ownership excludes main-tab navigation during editing. No long-swipe-dismiss parent may steal canvas gestures.
- Gate: portrait/landscape/zoom interaction tests; slider, text input and accessibility checks; editing does not unintentionally change programme.

### 4 — Full source and composition parity
- Extend background, video and existing dynamic widgets through the canonical plan. Camera is an explicit feature decision, not a hidden dependency forced by copying UI.
- Implement per-layer screen box/crop, including multiple references to the same capture without multiple projections.
- Scope decode/upload work to visible editor/programme/transition sources with bounded caches.
- Gate: supported-feature matrix, missing URI/decode failure handling, correct source aspect on rotation and bounded resource use.

### 5 — Programme switching and lifecycle
- Integrate draft/take semantics into the existing live apply path. One immutable snapshot should bind programme, transition and revision; avoid independent mutable authorities.
- Validate rapid take, edits during transitions, deleted live scenes, projection revoke, process recreation and teardown races.
- Gate: switching never restarts RTMP or stops audio; resources release exactly once and no stale callback mutates a new session.

### 6 — Validation and rollout (only when authorised)
- Compile and run unit/instrumentation checks when permitted; no automatic CI/APK dispatch in this planning stage.
- Device playback matrix: portrait/landscape, rotate while sharing, FIT/FILL/crop, supported 720p/1080p/2K30 modes, external app/game capture, image/video/widget composition.
- Record preview vs decoded stream screenshots, frame pacing, CPU/GPU/memory/thermal behavior, reconnect continuity and repeated cleanup evidence. Tests or a successful CI build are not substitutes.
- Gate: actual acceptance evidence and explicit unsupported cases before release; retain a safe rollback/migration route.

## Priority

First implementation batch should be phases 0–2 only: establish the failure, define the normalized contract, then prove SCREEN+TEXT+IMAGE end-to-end. A polished editor over an unproven compositor would repeat the current failure mode. No effort estimate is reliable until the renderer bridge and legacy conversion are proven.

## Remaining uncertainties

No reference build/device run was performed. Reference comments are not performance evidence. Full camera/provider concurrency, transition correctness, preview/encoder styling parity, complete migration coverage and codec-surface compatibility remain to be validated. No top-level license file was observed; confirm reuse rights if third-party contributions are involved before copying source.
