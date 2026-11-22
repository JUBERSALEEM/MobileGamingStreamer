# Scene Studio file architecture (R1–R10)

Authoritative decomposition plan for the Scene Studio redesign.
Baseline: the UX audit (`docs/SCENE_STUDIO_UX_AUDIT.md`, commit
`631a837`). This document is written BEFORE implementation, as
mandated; files are created only when their responsibility is
actually implemented.

## 1. Baseline facts (verified, not assumed)

- `SceneEditorPage.kt`: 3,119 lines, one 69-parameter composable +
  19 private composables/helpers. It is the ONLY scene screen.
- K6/K7/K8 do not exist in the tree: no per-orientation placements
  (only the single-layout `scene.orientation` flag), no template/
  theme model, no draft/pending/live-apply model (`pendingLive` is
  only a GO LIVE permission flag). R4/R7-source/R9 implement them;
  R1–R3 must not pretend otherwise.
- Toolchain: AGP 8.13.2, Kotlin 2.2.20, Compose BOM 2025.10.01,
  Gradle 8.13, CI JDK 17, compileSdk/minSdk/target 36/29/36.
- CI reality: while PR #2 is open, dev-ci's `validate` job SKIPS
  and `android-build.yml` (`release-build`, PR event) runs the
  real gates: `testDebugUnitTest`, `lintDebug`, release APK,
  attestation. Any new CI step (screenshots) MUST live in
  `android-build.yml` to execute. `testDebugUnitTest` compiles and
  runs EVERYTHING under `app/src/test`, so Compose-on-JVM tests
  need no new test task — only dependencies.
- Screenshot decision (sandbox has no SDK; JDK 21 + Kotlin 2.3
  coupling rules out Paparazzi 2; Paparazzi 1.3.5 predates AGP
  8.13): **Robolectric + Roborazzi** on pinned `sdk=35` under the
  existing JDK 17 CI. One stack gives interaction tests AND
  genuine rendered PNGs (no emulator). CI runs in record mode and
  uploads PNGs as PR artifacts (human review) plus sha256/
  dimensions as check-run annotations (agent verification).
  Golden-verify arrives at R10 at the earliest.
- Harness convention (patched `/tmp` scripts, documented here):
  the kotlinc gates compile pure-JVM code only — the `uitest/`
  directory (Robolectric/Roborazzi/Compose-state tests, which need
  the Android SDK) is excluded from the harness exactly like
  android-importing mains already are. Those tests run under
  Gradle CI instead. Both gates stay green; nothing runs in zero
  places. Pure `studio/` tests (nav, structure) run in BOTH.

## 2. Existing files: decompose / modify / retain

### Decompose (deleted by end of R3)

`SceneEditorPage.kt` (lines at `631a837`) splits as follows. Moved
code keeps behavior byte-for-byte except where the new IA requires
rewiring (noted). Interim carries are marked with the milestone
that redesigns them — they are NOT permanent:

| Lines | Code | New home | Milestone |
|---|---|---|---|
| 163–395 | `SceneEditorPage` mega-page | REPLACED by `studio/home/` + `studio/editor/` screens (below); nothing of the stacking survives | R1–R3 |
| 397–597 | `SourcesCard`/`SourceRow` | `studio/sources/SourcesPanel.kt` (INTERIM carry, redesigned R7) | R1–R3 move |
| 599–681 | `CollectionCard`/`CollectionRow` | `studio/home/CollectionSelector.kt` (trimmed to chips+overflow) | R2 |
| 683–731 | `AddScenesCard` | Public `CollectionMemberPicker` inside `CollectionSelector.kt` | R2 |
| 732–939 | `SceneCard` mega-card | REPLACED by `SceneHomeCard` (home) + `SceneEditorScreen` (editor); the inline expand model is deleted | R1–R3 |
| 940–1093 | `LayerListEditor` | `studio/layers/LayerListPanel.kt` (INTERIM carry, redesigned R6) | R1–R3 move |
| 1094–1447 | `LayerRow` | `studio/layers/LayerRowPanel.kt` (INTERIM carry, redesigned R6) | R1–R3 move |
| 1448–1580 | `VideoLayerCard` + helpers | `studio/layers/LayerPropertyControls.kt` | R1–R3 move |
| 1581–1607 | `demoBoxFor` | `studio/live/LiveTransitionSection.kt` | R1–R3 move |
| 1609–1900 | `TransitionCard`/`TransitionDemoCanvas` | `studio/live/LiveTransitionSection.kt` (INTERIM in editor, relocated R9) | R1–R3 move |
| 1901–2160 | `AnimationSection`, `ScaleModeRow`, `ImageLayerThumbnail`, `assetLineFor`, `formatBytes`, `StyleSwatchRow`, `LayerSlider` | `studio/layers/LayerPropertyControls.kt` | R1–R3 move |
| 2195–2419 | `Modifier.canvasGestures` | `studio/canvas/SceneCanvasGestures.kt` (handle split at R5) | R1–R3 move |
| 2421–2614 | `LayerInspector` | `studio/inspector/LayerInspectorPanel.kt` (INTERIM carry, redesigned R8) | R1–R3 move |
| 2615–3119 | `ScenePreviewCanvas` | `studio/canvas/SceneCanvas.kt` (selection hoisted to holder) | R1–R3 move |

### Modify (narrow, reviewed diffs)

- `MainActivity.kt`: add `sceneRoute` state (persisted); replace
  `editingSceneId` with the route-derived editor target (single
  source of truth); instantiate nav/editor holders; nav-aware
  `BackHandler`. No engine/handler logic changes in R1–R3.
- `AppShell.kt`: `StudioUiState.sceneRoute`; SCENES branch renders
  home-or-editor; `StudioActions` gains open-editor/navigate
  actions; dialogs unchanged.

### Retain (untouched by the redesign)

- All of `scene/` (engine: registry, transform, geometry, boxes,
  compositor, codecs, animation, transition, sources, inspector
  core, org core) — reused, never forked.
- `capture/`, `overlay/`, `ScenePrefsStore.kt` (new NAV keys only),
  `ClayComponents.kt`, `AppTheme.kt`, `StudioPages.kt`,
  `ProductPages.kt`, `StudioStatus.kt` — reused as-is.

## 3. New files and responsibilities

New UI lives in `com.jubersaleem.mobilegamingstreamer.studio`
(engine stays in `scene/`). R1–R3 creates ONLY these (each when
its responsibility is implemented; no empty placeholders):

```
studio/navigation/SceneStudioRoute.kt       R1  sealed routes: Home, Editor(sceneId). Pure.
studio/navigation/SceneStudioNavState.kt    R1  route stack + back order + encode/decode. Pure logic, JVM-tested.
studio/home/ScenesHomeScreen.kt             R2  grid/list, header, create, empty state, error banner slot.
studio/home/SceneHomeCard.kt                R2  card: MiniScenePreview, name, ACTIVE pill, counts, overflow.
studio/home/SceneHomeActions.kt             R2  narrow home callback bundle (kills 69-param fan-out).
studio/home/CollectionSelector.kt           R2  moved+trimmed collections UI.
studio/home/MiniScenePreview.kt             R2  schematic thumbnail from ScenePreviewBoxes (genuine derived data).
studio/editor/SceneEditorScreen.kt          R3  shell: topbar, orientation selector, canvas, bottom bar, interim panels.
studio/editor/SceneEditorTopBar.kt          R3  back, name, Saved pill, overflow (rename/delete).
studio/editor/SceneEditorToolbar.kt         R3  LAYERS + ADD SOURCE + contextual quick actions for selection.
studio/editor/SceneEditorState.kt           R3  session holder: sceneId, selection; viewport stays canvas-local.
studio/canvas/SceneCanvas.kt                R3  moved preview canvas (composable keeps the
                                            ScenePreviewCanvas name — no engine
                                            clash), selection hoisted, measuring
                                            extracted, interim inspector moved out.
studio/canvas/ScenePreviewMeasure.kt        R3  shared measure helper (canvas +
                                            inspector context + home thumbnails).
studio/canvas/SceneCanvasGestures.kt        R3  moved gesture modifier (R5 splits handles/controls).
studio/canvas/SceneCanvasOrientationSelector.kt R3 Portrait/Landscape segmented control (single-layout flag; R4/K6 makes layouts independent).
studio/layers/LayerListPanel.kt             R3  INTERIM carry (R6 redesigns into Layer Manager).
studio/layers/LayerRowPanel.kt              R3  INTERIM carry (R6 redesigns).
studio/layers/LayerPropertyControls.kt      R3  moved row controls (re-homed R6/R8 as needed).
studio/sources/SourcesPanel.kt              R3  INTERIM carry (R7 redesigns into Source Picker).
studio/inspector/LayerInspectorPanel.kt     R3  INTERIM carry (R8 redesigns into inspector sheet).
studio/live/LiveTransitionSection.kt        R3  moved transition UI (R9 relocates to live flow).
studio/components/RenameDialog.kt           R2  scene rename dialog (replaces inline rename field).
studio/components/SceneErrorBanner.kt       R2  moved error banner (shared home/editor).
studio/components/StudioEmptyState.kt       R2  neutral empty states (never fake content).
```

Later milestones (NOT created in R1–R3; listed to fix the map):
R4 `studio/canvas/…` orientation-layout integration (engine:
per-orientation placements, codec bump); R5
`SceneSelectionHandles.kt`, `SceneCanvasControls.kt`,
`SceneCanvasFrame.kt` (only if responsibility warrants);
R6 `layers/LayerManagerSheet.kt`, `layers/LayerRow.kt`,
`layers/LayerActions.kt` (delete interim panels);
R7 `sources/SourcePickerSheet.kt`,
`SourceCategoryCard.kt`, `SourceAvailability.kt`,
`SourceConfigurationScreen.kt` (delete interim panel);
R8 `inspector/LayerInspectorSheet.kt`,
`GeometryInspector.kt`, `SourcePropertiesInspector.kt`
(delete interim panel); R9 save/live holders + Apply flow;
R10 golden verify (maybe) + final audit.

## 4. State ownership

| State | Owner | Persisted | Notes |
|---|---|---|---|
| `page` (dock) | Activity `mutableStateOf` | NEW key (prefs) | Launch restores; default STUDIO |
| `sceneRoute` | Activity via `SceneStudioNavState` holder | NEW key (route+sceneId) | Unknown sceneId → Home (tested) |
| Sheet/inspector stack | `SceneStudioNavState` (extended R6–R8) | Selection only | Sheets are transient; selection persists |
| Editor session + selection | `SceneEditorState` holder (activity-scoped per-scene map + `=`/`\n`-escaped persistence codec) | Selection per scene | Viewport stays canvas-local (view concern) |
| Scenes/sources/collections/transition/active | Activity (unchanged) | `ScenePrefsStore` (unchanged) | Write-through; R9 adds draft/live distinction |
| Dialogs (delete/rename/key) | Activity (unchanged) | No | Unchanged semantics |
| Orientation layouts | Model (R4) | Codec (R4) | R1–R3: single `scene.orientation` flag only |

No ViewModels (activity-owned-state convention retained — the
audit found no concrete reason to change it, and holders stay
small/pure/testable). No NavHost (routes are two cases + sheets;
documented here as unnecessary).

## 5. Navigation ownership

- `SceneStudioRoute` (pure) + `SceneStudioNavState` (pure
  transitions: openEditor, goHome, handleBack) owned by the
  activity; screens are stateless and navigate only via callbacks.
- Back order (tested): sheet/inspector → editor → Scenes Home →
  Studio. R1–R3 implements editor → home → Studio (sheets arrive
  R6–R8 and plug into the same `handleBack`).
- Persistence: route encoded as `home|editor:<sceneId>` in
  SharedPreferences; corrupt/unknown → Home. Page + route restore
  before first composition.

## 6. Engine components reused (never duplicated)

K1 collections/identity, K2 source registry + refcounts + GC,
K3 transform/viewport/hit-test/gesture cores + shared geometry,
K4 inspector core, K5 org core, codec v1–v9, `ScenePreviewBoxes`
(home thumbnails + canvas), GL compositor, J2 video pipeline,
J3 animation, J4 transitions, H8 live-switch path, H9 widgets,
`ScenePrefsStore`, `MediaProjection`/RTMP/audio stacks.

## 7. Dependencies between UI components

`studio/*` screens → `SceneHomeActions`/callbacks → `StudioActions`
→ activity handlers → pure `scene/*` cores → `ScenePrefsStore`.
Screens may read engine model types + pure cores directly for
rendering (boxes, geometry). Strictly one-way: NOTHING in `scene/`,
`capture/`, or prefs code may import `studio/` (structural pin).
New screens must NOT import the old page (it is deleted).

## 8. How duplicate architecture is avoided

- One registry (`SceneSourceRegistry`), one transform
  (`SceneLayerTransform`), one geometry core, one preview path
  (`ScenePreviewBoxes` → canvas/mini), one GL renderer, one
  capture pipeline — §6 list is exhaustive; any new UI needing
  more gets it by EXTENDING the existing core with tests, never by
  forking.
- Structural tests pin: `scene/` has zero `studio` imports; moved
  canvas/gesture code still delegates hit-test/viewport math to
  the K3 cores; home thumbnails derive from `ScenePreviewBoxes`
  (no second layout).
- Every milestone reports largest files + justifies any growth.

## 9. Streamlabs-pattern mapping (current → target)

Tap-select / drag-move / pinch-zoom / pan / corner+rotate handles:
SHIPPED in engine+canvas (K3/K4) → R3 re-homes, R5 completes
(edge handles, Fit/Fill/Full-Canvas/Reset ops). Scenes Home →
Editor separation: ABSENT → R1/R2/R3. Layers as separate workflow:
inline list → R6 sheet. Add Source flow: 5 inline buttons → R7
picker + per-kind config. Contextual inspector: permanent section
→ R8 sheet. Portrait/Landscape explicit selector: option row →
R3 above-canvas control, R4 independent layouts (our enhancement
over the reference). Save/live feedback: none (write-through) →
R9 states + Apply. Theme browser: absent → R7-shell/K7-model per
roadmap (honest PLANNED until real).

## 10. Interim carries and removal schedule

`LayerListPanel`, `LayerRowPanel`, `SourcesPanel`,
`LayerInspectorPanel` (full-function moves) and
`LiveTransitionSection` ship inside the R3 editor shell so NO
capability regresses during the strangler. Each is deleted by its
redesign milestone (R6/R7/R8/R9). The R3 editor is therefore
honestly documented as "new shell + carried panels", NOT the
final minimal editor — the final shape lands when the sheets do.
