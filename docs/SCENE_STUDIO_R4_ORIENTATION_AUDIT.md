# R4 Orientation Audit — Independent Portrait/Landscape Layouts

Status: IMPLEMENTED — see `docs/R4_PER_ORIENTATION_PLACEMENTS.md`
(implementation notes the one deliberate deviation: a swap model — one
live list plus a per-layer stashed alternate — instead of the sketched
two lists, so membership/stacking stay shared while geometry is
independent; every section-3 verification goal holds under it).
Originally written from code reads on top of `c1ab8c4`.

## 1. Current state (verified in tree)

- `StreamScene` (`scene/SceneConfig.kt`) carries ONE layer list plus ONE
  `orientation: SceneDesignOrientation` flag (v4 codec header, default
  LANDSCAPE). Flipping orientation re-interprets the SAME placements on
  the other reference canvas: per-orientation edits cannot survive a
  switch today. Roadmap K6 ("Per-orientation placements survive
  switches; sources shared") is unchecked — this audit is its design
  input.
- Exactly ONE orientation write site: `MainActivity.kt` (`updateScene(id)
  { it.copy(orientation = canvas) }`), driven by the R3
  `SceneCanvasOrientationSelector`. No other writer exists.
- Orientation readers: `SceneCanvasProfile.referenceCanvas` (single
  mapping home), `ScenePreviewMeasure` (shared by editor canvas, home
  mini preview, live section), `SceneCanvas` mismatch hint (scene vs
  stream orientation), `SceneHomeCard` label, live-section aspect ratio.
- Service path is orientation-agnostic by design: output shape comes from
  `EXTRA_ORIENTATION` (AUTO/PORTRAIT/LANDSCAPE), never from the scene.
  `decodedOrientation` only feeds a profile label
  (`RtmpBroadcastService.kt`, cosmetic, pinned lenient). Anchor geometry
  (`SceneGeometry`) resolves specs on whatever output canvas exists.

## 2. R4/K6 design direction (not yet implemented)

- Model: each orientation carries its own independent placement list;
  sources stay shared (K2 registry untouched). Switching orientation
  switches which placement list the editor edits — never re-interprets.
- Codec: v-next header/blocks with per-orientation placement lists;
  lenient migration: v1–v9 decode with the single legacy list adopted by
  BOTH orientations (no silent data loss), then diverge on first edit.
- Editor: selector switches the active placement list; all canvas,
  inspector, layers, lock, reorder, add/delete operations act on the
  active list; `normalizedZ` applies per-list.
- Persistence: prefs store round-trips both lists via the v-next codec;
  `resolveStoredScenes`/`resolveStoredSave` self-heal rules extend
  per-list (corrupt list drops, other list survives).
- Delivery: `activeSceneEncoding` bakes the placement list matching the
  GO LIVE output orientation (EXTRA_ORIENTATION/AUTO), falling back to
  the scene's design orientation list when output is ambiguous; K2 bake
  and `SceneSwitchPlanner` gate run on the chosen list.
- Renderer: unchanged — it already resolves orientation-agnostic specs.

## 3. R4 verification plan

- JVM tests: switch-preservation (edit portrait, flip, flip back —
  intact), shared sources, migration (v9 → both lists equal, then
  diverge), corrupt-one-list recovery, delivery-list selection,
  no-new-writer-sites (orientation write sites still exactly one path).
- Screenshots: same scene in both orientations showing different
  placements; home card orientation label unchanged.
- Gates: both harnesses, compile, lint, Gradle JVM/Robolectric,
  no weakened tests, read-back, exact-HEAD dual CI.
