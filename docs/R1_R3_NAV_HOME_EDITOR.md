# R1–R3 — Navigation, Scenes Home, Scene Editor shell

Status: IMPLEMENTED (local gates green; CI pending at push time).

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

## Verification record (pre-push)

- 916/916 both kotlinc gates (2.1.20 + 2.2.20): 899 carried +
  11 nav + 6 structure. Zero tests weakened; zero deleted.
- Negative control: sabotaged `handleBack` tripped exactly the
  back-order test (restored byte-identical; re-greened).
- Duplicate-import gate: 0.
- Read back every new/moved file; import cross-check clean.
- Still TODO at push: Gradle CI (Robolectric 14 interaction +
  7 state + 5 screenshot tests), lint, screenshot PNG artifacts,
  exact-HEAD dual CI.
