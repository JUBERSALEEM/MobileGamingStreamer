# R4/K6 — Per-Orientation Placements

Status: IMPLEMENTED on `arena/239daa25-mobilegamingstreamer` (design input:
`docs/SCENE_STUDIO_R4_ORIENTATION_AUDIT.md`). Flipping a scene's design
orientation no longer re-interprets one layout on the other canvas — each
orientation keeps its own geometry, sources stay shared, and delivery
bakes the GO LIVE output orientation's placements.

## 1. Model: live list + per-layer stash (swap, not two lists)

The audit sketched two placement lists per scene. The implementation
realizes the same behavior with a swap model instead, because the scene
owns a single ordered list that `normalizedZ`, K2 bind/resolve, K5
locks, H8 switching, and all 57 `.layers` readers are built on — a
second list would fork every reader/writer (canvas, inspector, layers,
lock, reorder, add/delete, geometry, previews, codec, prefs, delivery)
for no user-visible gain. The audit's verification goals
(switch-preservation, shared sources, migration-then-diverge,
corrupt-side recovery, delivery selection, one writer) all hold under
the swap; the one deliberate deviation is that membership/stacking are
shared (there is one list to normalize), while geometry is independent —
which is exactly the K6 criterion ("placements survive switches;
sources shared").

- `StreamScene` keeps ONE live layer list plus its `orientation` flag,
  which now identifies which orientation's placements the live fields
  hold. Every existing reader keeps reading the live list unchanged.
- Each `StreamSceneLayer` gains `altPlacement: SceneLayerPlacement?` —
  the OTHER orientation's geometry (anchor, marginPx, maxWidthPx,
  transform). Null = never laid out (the v1–v9 legacy state).
- `StreamScene.switchDesignOrientation(target)` is the single switch:
  same-target is a no-op (identical instance); otherwise each layer
  adopts-or-swaps — a null stash copies live into the stash (both sides
  equal, diverge on first edit), a present stash swaps with live.
- Shared across orientations: membership, stacking order, content,
  style, scale mode, animation, source refs/overrides, enabled, lock,
  alpha. Duplicating a scene/layer copies the stash by value (shared
  snapshot, diverges on edit); deleting a layer removes it from both
  sides — one list, visible and predictable.

## 2. Codec v10 (unconditional, per the v1–v9 convention)

- `VERSION` is `v10`; layer lines carry a 25th tab field: the stash as
  `ANCHOR,margin,maxWidth,dx,dy,pct,rot`, or empty when null. No free
  text, so no escaping; stash bounds mirror the live-field gates, so a
  stash can never hold values the live side could not.
- v1–v9 decode unchanged and yield null stashes (legacy adopts both
  sides on first switch — no silent data loss, then diverges on edit).
- A corrupt v10 stash degrades to null; the layer survives (K3/K5
  degrade rule). A v10 line with ≠25 fields drops the layer (existing
  structural rule, unchanged).
- `SceneConfigCodec.activeSceneEncoding` gains `outputOrientation:
  SceneDesignOrientation? = null`: null (AUTO/unknown — the pre-R4 call
  shape) bakes the design-orientation list; a concrete output
  materializes that side (`stash ?: live` per layer) and STRIPS stashes
  — the wire carries exactly what the service renders, like K5 locks.
  The streamable gate runs on the materialized scene (equivalent: spec
  validation is canvas-independent and stashes are bounds-valid).

## 3. Call sites (all in `MainActivity`; service untouched)

- `onSceneOrientation` → `updateScene(id) {
  it.switchDesignOrientation(canvas) }`: still exactly one orientation
  write path; no bare `copy(orientation = …)` may exist (structurally
  pinned).
- GO LIVE and the H8 live-switch both pass
  `designOrientationForOutputToken(orientation)` (`PORTRAIT`/`LANDSCAPE`
  map through; `AUTO`/unknown/blank → null = ambiguous → design list).
  Every delivery call must thread it (structurally pinned: delivery-call
  count == threading count).
- Prefs round-trip both sides opaquely through the v10 codec (zero
  `ScenePrefsStore` changes); the service decodes the baked encoding
  through the shared codec and ignores stashes (zero service changes);
  the renderer resolves the same orientation-agnostic specs (zero GL
  changes).

## 4. Honest canvas hint

The old "layers are capped to fit" note is now false when the alternate
side is designed, so the canvas shows it only when the stream output is
a concrete orientation that differs from the design canvas AND some
layer has no layout for the output side (those layers reuse the visible
placements — the pre-R4 behavior). Fully-designed alternates need no
warning: the output shows that side's own layout. Copy + matrix live in
the pure `orientationMismatchHint` helper (JVM-pinned); the composable
only wires `layers.any { it.altPlacement == null }`.

## 5. Changed-test ledger (every weakened/updated assertion)

- `startsWith("v9\n")` → `startsWith("v10\n")` (12 sites:
  SceneAnimationTest, SceneConfigTest ×4, SceneScaleModeTest,
  SceneSourceRegistryTest, SceneTransformTest, SceneTransitionTest,
  SceneVideoPlaybackTest, SceneLayerOrgTest): the writer bumped; decode
  coverage for v1–v9 is untouched.
- `SceneInspectorTest.codecWritesV9` → `codecWritesV10` (+ comment):
  VERSION pin follows the bump.
- `SceneConfigTest.decodeNeverThrowsOnGarbage`: `"v10\nscene:a\tb"`
  (unknown-future-version probe) → `"v11\n…"`; ADDED `"v10"` /
  `"v10\nbogus"` corrupt-shape entries (v9 entries kept).
- `SceneConfigTest.repeatedOrientationTogglesPreserveScene`: rewritten
  from bare-`copy` toggles (path removed from production) to the real
  `switchDesignOrientation` path — adopts on first flip, live home
  after even flips, exact codec round-trip.
- `endsWith("…\tfalse")` → `endsWith("…\tfalse\t")` (6 sites:
  SceneAnimationTest ×2, SceneScaleModeTest ×2, SceneTransformTest ×2):
  v10's trailing empty stash field.
- `SceneLayerOrgTest.v9GarbageLockDegradesToUnlocked`: now downgrades
  the current encoding to a genuine v9 shape before last-field surgery
  (name stays truthful; doubles as a v9 lock-migration pin).
- Current-encoding test names track the bump (K5 precedent):
  `v9RoundTripsLock` / `v9RoundTripPreservesTransform` /
  `v9IdentityEncodesCompactly` / `v9RoundTripsRefsAndOverrides` →
  `v10…` (bodies unchanged). Feature-version names (`codecV6…`,
  `encodeWritesV6…`, `videoRoundTripsOnV5`, all decode-migration names)
  are untouched by convention.
- `StreamingLifecycleStructureTest.useWhileStreamingPushesSceneUpdate`:
  exact 3-arg call pin → 4-arg threading pin (`activeSceneEncoding(` +
  `designOrientationForOutputToken(orientation)`).
- Kept as legacy-input coverage (NOT updated): `streamableSpecs(
  "v9\nnope")`, the `SceneSwitchPlannerTest` v9-shaped input, the v9
  corrupt entries, all v1–v8 decode fixtures.

## 6. New coverage (18 tests)

- `scene/SceneLayerPlacementTest` (15): stash round-trip + field shape
  (25-field pin), 12-variant corrupt-stash degrade (layer + siblings
  survive), v9/v1 migration to null stash, v10 field-count drops,
  double-switch round-trip (adopted-shape exact), diverge-on-first-edit,
  same-target identity, shared-state preservation (reset-5-fields full
  equality), `other()` involution, delivery bake + strip matrix,
  end-to-end `activeSceneEncoding` threading + gate, token-mapping
  leniency, hint copy + matrix.
- `SceneLayerOrgTest.v10GarbageLockDegradesToUnlocked`: second-to-last
  lock position on the current shape.
- `SceneStudioStructureTest.orientationWritePathIsTheSwap` (exactly one
  swap call, zero bare flips) and
  `deliveryThreadsOutputOrientationEverywhere` (every delivery call
  threads output).
- Robolectric (Gradle CI): `canvasWarnsWhenOutputReusesUndesignedLayout`
  / `canvasSilentWhenAlternateLayoutDesigned` interaction tests;
  `sceneEditorDualLayoutPortrait` / `…Landscape` Roborazzi captures of
  the same scene's differing sides (PNG pair for human review).

## 7. Verification

- kotlinc harnesses 2.1.20 + 2.2.20: 977/977 each (+18, zero weakened).
- `check_duplicate_imports.py`: 0/141. `verify_release_readiness.py`:
  passed.
- Negative controls: write-site sabotage (bare `copy`) tripped exactly
  `orientationWritePathIsTheSwap`; GO LIVE threading sabotage (`null`)
  tripped exactly `deliveryThreadsOutputOrientationEverywhere`; both
  restored byte-identical (`diff -q`) and re-greened.
- Exact-HEAD dual CI (Dev + Android: JVM, Robolectric, Roborazzi,
  debug/release/Compose compile, lint) + PR check: required before
  merge; run IDs recorded at commit time.
- Device testing on the S25 Ultra: PENDING (needs explicit after-7PM
  permission; never claimed from automation).
