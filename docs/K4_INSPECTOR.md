# K4 — Transform and Property Inspector

Status: SHIPPED (875 unit tests green both gates at push time).

## 1. Goal

Turn the K3 canvas into a coherent mobile editing experience: tapping
a layer selects it AND opens its inspector (numeric X/Y/W/H + scale /
rotation + reset), corner handles resize, a rotation handle rotates,
and the layer's detail row expands — every write flowing through the
same K3 transform model and absolute-write funnel as drags, with
preview/GL parity by construction and all chrome editor-local.

## 2. Model — `scene/SceneInspector.kt` (NEW, pure)

No new layer fields, no codec bump (still v8 — inspector writes
persist through the existing transform token; pinned).

- Frame numerics over the STATIC home (animation-free by design —
  motion plays around the home and composes outer at resolve):
  `homeQuad` (core resolve, null anim), `homeSizePx` (edge lengths),
  `transformForCenter` (offset = delta from ANCHOR center — exact
  under any scale/rotation, so drag writes round-trip bit-for-bit),
  `transformForSize` (aspect-locked one-DOF: whichever of W/H changed
  wins, width wins ties, unchanged is an identical no-op),
  `transformForFrame` (size-then-center one-shot),
  `transformForScale` / `transformForRotation` (clamped/normalized).
- `parseInt` (garbage/blank/overflow → fallback, else clamped —
  never throws), `resolveSelection` (id survives only while its
  layer exists — delete-safe).
- Handles: `SceneInspectorHandle` (4 corners + ROTATE),
  `handleLayout` (corners ride the quad; rotate floats above the
  frame top edge along quad-up, half-height-scaled gap + 48px base;
  degenerate → zero layout), `hitHandle` (ROTATE wins ties — with
  corners-first it would be unhittable at low zoom), absolute
  snapshot drag math `scaleForCornerDrag` (pointer/center distance
  ratio × start scale) and `rotationForRotateDrag` (pointer-angle
  delta + start rot, normalized; positive = visually clockwise,
  matching K3 and `Canvas.rotate`).

## 3. Wiring (all editor-local)

- `LayerInspector` (new, in `ScenePreviewCanvas` below the canvas):
  identity (kind + id + source line), reference-canvas units line,
  X/Y/W/H drafts + APPLY GEOMETRY (one absolute write), scale
  (1–400%) and rotation (0–359°) sliders (immediate), RESET
  (identity). Drafts key on `(layer.id, transform, applyCount)` —
  drag writes flow back into the fields, commits re-sync (no stale
  text, no mid-typing jumps). Anchor rect via the same pure
  `placeRect` the preview uses; null rect shows an honest invalid
  line instead of editors.
- Canvas gestures: handle snapshot at down for the SELECTED layer
  only, armed only when the down ALSO hit it (a front layer above
  the handles steals the gesture); radius = 28 screen px mapped
  through base × zoom (tappable at any zoom); corner/rotate drags
  write absolute transforms from the gesture-start snapshot (modes
  4/5, same clamped funnel). Tap still selects + now expands the
  row (additive page expand, never collapses).
- Handles drawn in the canvas draw loop in absolute canvas space
  (after rotate-restore — corners are already rotated positions),
  zoom-aware radius, connector line to the rotate handle. Selection
  ring unchanged. GL/service/preview-boxes/activity never reference
  handles (structurally pinned).

## 4. Aspect, animation, transitions

- Aspect per kind: the K3 model scales uniformly, so TEXT/IMAGE/
  VIDEO/CLOCK/TIMER all preserve aspect under every inspector,
  handle, and drag write (ratio-invariance pinned).
- Animation: inspector writes static only; animation composes outer
  through the untouched K3 path (inspector output + anim resolves
  sanely; resting anim reproduces the home exactly — tested).
- Transitions are scene-level and untouched.

## 5. Tests — `SceneInspectorTest.kt` (NEW, 34 tests)

Parse (valid/garbage/clamp), selection (survive/clear), center
(known-answer, scale/rot preserved, round-trip, non-finite),
size (width/height/tie/no-op/degenerate), frame (known-answer,
no-op), scale/rot (clamp/normalize), aspect invariance, handle
layout (axis known-answer, rotation-following, degenerate), hit
(corners+rotate, rotate-wins-tie, miss/guards), corner drag
(double-distance, clamp/degenerate), rotate drag (quarter-turn,
wrap/degrade), anim composition, v8-no-bump pin, 3 structural
pins (editor owns inspector, same-model writes, chrome isolation).

## 6. Verification record

- 875/875 both local gates (kotlinc 2.1.20 + 2.2.20) at every K4 push.
- Negative control: sabotaging `transformForCenter` tripped exactly
  the 5 center-dependent tests (restored identical; gates re-greened).
- Exact-HEAD dual CI SUCCESS on `0aefefb`: Development CI
  `44984331352` + Android CI and APK Release `44984335758` (unit
  tests + lint + assemble + packaging attestation). PR #2 CLEAN /
  MERGEABLE. No test weakened at any point.
- CI caught one import-only break (`710d985`: SceneCanvas /
  SceneOverlaySpec / SceneOverlayStack imports missing — the
  inspector is their first editor user); fixed in `0aefefb`.
- Packaging attestation on the K4 release run (`44984335758`):
  SHA-256 `07003f0a34c217db98d7300c468f69b36e32a43691210abef97a4f3841d4262c`,
  apksigner exit=0 (same cert), zipalign `-c 4` exit=0, upload-copy
  byte equality True, DEX verified (3 files, max 65,273/dex —
  under the 65,536 hard limit; informational).
- Still TODO: emulator/device behavior (no local SDK). Device
  validation PENDING per standing restriction.
