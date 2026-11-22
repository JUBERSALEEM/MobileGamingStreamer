# R1–R3 — Navigation, Scenes Home, Scene Editor shell

Status: COMPLETE — implemented, tested, compiled, exact-HEAD dual CI green.

Batch report for the first milestone group (R1+R2+R3), which the
master directive gates together before R4.

## R1 — Navigation and screen separation

- `studio/navigation/SceneStudioRoute.kt`: `Home` /
  `Editor(sceneId)` + persistence encode/decode (dangling,
  corrupt, and blank values degrade to Home — pure, JVM-tested).
- `studio/navigation/SceneStudioNavState.kt`: activity-owned
  holder (framework-free; the activity mirrors `current` into
  Compose state). Back order editor → Home → (Studio),
  `onScenesChanged` ghost-guard, blank-id guard.
- `editingSceneId` deleted from activity + shell: the route is
  the single source of editing truth.
- `BackHandler` is nav-aware (legal pages still return to
  SETTINGS). R6–R8 sheets plug into `handleBack` before the
  editor step.
- Persistence: dock page + route + per-scene selections in
  SharedPreferences (`ScenePrefsStore` nav keys), validated on
  restore, written on every nav/scene mutation + `onPause`.
- Deleting the editor target returns Home; creating a scene opens
  it in the editor and jumps to SCENES.
- 11 nav tests (`SceneStudioNavStateTest`, both harnesses).

## R2 — Scenes Home

- `ScenesHomeScreen`: header, shared error banner, collections,
  CREATE NEW SCENE, one `SceneHomeCard` per scene, member picker
  in custom collections, rename dialog, honest empty state.
- `SceneHomeCard`: `MiniScenePreview` (schematic boxes from the
  shared measure helper + `ScenePreviewBoxes` — genuine layout
  data, neutral backdrop when unrenderable), name, counts,
  orientation, ACTIVE pill, OPEN + set-active/rename/duplicate/
  delete (+ remove-from-collection) actions. No geometry, no
  source config, no layer lists.
- `CollectionSelector`: moved + trimmed collections UI;
  `AddScenesCard` folded in as public `CollectionMemberPicker`.
- Cards render K2-BAKED scenes; callbacks target real ids.
- Rename moved from the inline field to `RenameDialog`
  (blank-guarded confirm).

## R3 — Scene Editor shell

- `SceneEditorScreen`: top bar → orientation selector (directly
  above canvas) → large central canvas → toolbar (LAYERS /
  ADD SOURCE + contextual selection actions) → interim carried
  panels (inspector, layers, sources, transition). Canvas-first;
  the carried panels are why NO capability regresses during the
  strangler (each deleted by its redesign milestone — R6/R7/R8/
  R9; see the file-architecture doc).
- `SceneEditorTopBar`: back, name, honest SAVED pill
  (write-through truth; R9 adds unsaved/pending/live), set-active
  (when inactive), rename, delete.
- `SceneEditorToolbar`: panel toggles with honest interim
  behavior (documented in-code as R6/R7 sheet placeholders) +
  working duplicate/lock/visibility/delete/clear for the
  selection. No dead buttons: the Properties sheet entry arrives
  with R8.
- Orientation selector flips the existing single-layout design
  flag (R4/K6 makes layouts independent — NOT claimed here).
- Selection hoisted from per-card `remember` to the
  activity-owned `SceneEditorState` (per-scene map + persistence
  codec); canvas, toolbar, and inspector read one source.
- `studio/canvas/ScenePreviewMeasure.kt`: measuring extracted to
  one shared helper used by canvas, inspector context, and home
  thumbnails — no screen can drift from renderer rules.

## Decomposition (no god files)

`SceneEditorPage.kt` (3,119 lines, 69 params) DELETED. Its contents
now live in 24 focused files under `studio/` (largest: interim
`LayerPropertyControls` 501 — seven small control composables +
shared tables, re-homed at R6/R8; `SceneCanvas` 484 — shrinks at
R5; `LayerRowPanel` 399 and `LiveTransitionSection` 366 — both
interim carries with dated removal milestones; everything else ≤
254 lines). Engine (`scene/`), capture, prefs, clay, and all other
pages retained untouched. Modified: `MainActivity` (nav holders +
restore + route actions), `AppShell` (route state + home/editor
switch), `ScenePrefsStore` (nav keys), both Gradle files
(Robolectric/Roborazzi), `android-build.yml` (screenshot
artifacts). Added: `scripts/annotate_roborazzi.py`.

## Structural pins

The four test files that pinned the old page now read the
concatenated studio/ tree (same assertions, widened locus).
Two deliberate evolutions, both documented in-test: the
`LayerInspector(` → `LayerInspectorPanel(` rename, and the Canvas
→ Orientation toggle title. New `SceneStudioStructureTest`: engine
and capture never import studio/, thumbnails derive from the
shared core, picking still delegates to `SceneTransformResolve`,
back order lives in the pure holder, the old page is gone.

## Honesty ledger (what R1–R3 do NOT claim)

- Orientation selector = single-layout flag (R4/K6: independent
  layouts). LAYERS/ADD SOURCE = panel toggles (R6/R7: sheets).
- SAVED pill = write-through (R9: unsaved/pending/live + Apply).
- No Properties entry point yet (R8). No camera/screen-as-source/
  graphics/widgets-data/themes (PLANNED matrix unchanged).
- System-back covered by holder unit tests + wiring review, not
  by a launched-activity test (documented gap; R10 instrumented).

## Verification record

- 916/916 both kotlinc gates (2.1.20 + 2.2.20): 899 carried +
  11 nav + 6 structure. Zero tests weakened; zero deleted.
- Negative control: sabotaged `handleBack` tripped exactly the
  back-order test (restored byte-identical; re-greened).
- Duplicate-import gate: 0. Release-readiness audit: pass.
- Gradle CI: full unit suite green (carried JVM tests +
  Robolectric 14 interaction + 7 session-state + 5 Roborazzi
  screenshot tests), lint green, verify-unit-tests green,
  release APK + signing + attestation green.
- Exact-HEAD dual CI on `5898743`: Android CI PR run
  44992917936 SUCCESS + Development CI push run 44992914128
  SUCCESS. PR #2 stays OPEN/MERGEABLE.
- CI fallout fixed along the way (all real bugs, all covered):
  cross-file private visibility, slicer-dropped imports,
  an escaped-equals codec mis-split (test-caught), clay icon
  buttons exposing no content description (a11y fix), and
  off-screen coordinate taps needing scroll-into-view.
- Screenshots (Roborazzi record mode, `w411dp-h1200dp`
  window — the default 320x470 viewport clipped the cards):
  scenes_home_multi 411x1200 sha256=3f80f7dd…3d44a5,
  scenes_home_empty 411x1200 sha256=0069bd8b…36e3a,
  scene_editor_empty 411x1200 sha256=408f0812…2bb,
  scene_editor_portrait_layers 411x1200
  sha256=c3805858…97e27, scene_editor_landscape_layers
  411x1200 sha256=a61d2df1…1131c. PNGs are PR artifacts for
  human review; each capture test also asserts its key nodes.
  Honesty note: the sandbox cannot download CI artifacts, so
  the agent verified generation (dims/hashes all distinct and
  content-sensitive) but did not eyeball pixels.
- Pre-existing trajectory, not a regression: one DEX holds
  65531 method refs (64K warning; was 65345 at K5).
- One transient CI event: Robolectric's runtime android-all
  download failed once (`MavenArtifactFetcher`), green on
  re-run with no code change. If it recurs, pre-seed
  `~/.m2/repository/org/robolectric/android-all-instrumented/15-robolectric-13954326/`
  in CI (resolver checks local repo first — verified in
  Robolectric 4.17 source).
