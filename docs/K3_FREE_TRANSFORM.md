# K3 — Free-Transform Scene Studio Layer

Status: SHIPPED (840→841 unit tests green both gates at push time).
Follow-up in same commit: packaging per-dex warning fix + evidence docs.

## 1. Goal

Give every scene layer a free-transform HOME (pixel offset, % scale,
degree rotation) that the editor preview, the GL live renderer, and
tap/drag picking all derive from ONE pure core — keeping all legacy
(J3/H4) behavior bit-identical for untransformed layers, adding an
editor-local zoom/pan viewport, and persisting the transform in the v8
scene codec without ever dropping a layer on corrupt data.

## 2. Model — `scene/SceneTransform.kt` (NEW, pure)

- `SceneLayerTransform(dxPx, dyPx, scalePct, rotDeg)` — integer model,
  default `IDENTITY` = legacy anchor placement. Bounds: offsets
  ±16384px, scale 1–400%, any rotation int (normalized 0..359).
- Validity is render-gated, never fatal: `validated()` (null on
  out-of-range offset/scale), `sanitized()` (identity fallback —
  corrupt transforms degrade, never drop), `clamped()` (per-field
  boundary stops for gestures/inspector writes), `encode()/parse()`
  (`"dx,dy,pct,rot"`, strict — null on any garbage).
- `SceneTransformResolve` — the single composition core. Corner order
  BL/BR/TL/TR everywhere (triangle-strip order).
  - `applyStaticPx` (scale→rotate→translate about a pivot),
    `applyAnimPx` (exact J3 `putCorner` math, no NDC),
    `cornersToNdc` (exact `ndcQuad` mapping, zeros on invalid
    canvas, in-place safe).
  - `resolveComposedPx` — STATIC INNER about the rect center,
    ANIMATION OUTER about the placed-quad center (skipped when null/
    identity; static-identity keeps the legacy rect-center anim
    pivot, so J3 reproduces EXACTLY). Explicit-pivot overload lets
    sub-rects (video content) ride the style frame while animation
    still evaluates about its own placed center.
  - `drawFrameFromQuad` (center + half extents + edge-angle rotation
    → `SceneDrawFrame`; degenerate/non-finite → zero frame) +
    `frameCornersPx` inverse (parity-testable round trip).
  - `quadContainsPx` (same-side convex test, boundary-inclusive,
    non-finite-safe) + `pickTopmost` (front-first, null on miss).
- `SceneEditorViewport(zoom, centerX, centerY)` — pure editor-only
  math: `default` (identity mapping), `toScreen/toCanvas` X/Y,
  `zoomAt` (focus-anchored, zoom clamped 0.5–4.0, zero-zoom safe).
  State lives in editor `remember` only — never persisted, encoded,
  or referenced by GL/service code (structurally pinned).

## 3. Wiring

- `StreamSceneLayer.transform` (default identity; placement-local —
  sources still own content only) → `toOverlaySpec` sanitizes →
  `SceneOverlaySpec.transform` (default identity) → `SceneOverlayStack.resolve`
  emits `quadPx` per draw entry: identity takes the EXACT legacy NDC
  path (H4/J3 pins hold trivially), transformed layers go through
  the shared core.
- GL (`SceneCompositorGL`): animated-sample path composes via
  `resolveComposedPx` with the explicit static pivot (style-rect
  center from `animRectPx` for video) + `cornersToNdc`, in-place on
  existing scratch (zero new allocs); identity keeps the legacy
  `writeTransformedNdc` call. Video-content build path pivots static
  on the anchor center with UNCHANGED UVs.
- Preview (`ScenePreviewBoxes.layout`, +`animElapsedMs` param, default
  0): enabled boxes = resolve + same pure phase→ease→preset sampling
  as GL, composed through the core, normalized quads +
  `drawAlpha`; disabled ghosts = static-only. The Canvas maps quads
  → pixels → shared `drawFrameFromQuad` — never recalculates.
- Threading: `onUpdateLayerTransform(sceneId, layerId, transform)`
  page → card → `ScenePreviewCanvas` via AppShell `StudioActions`
  → MainActivity setter: `clamped()` + `updateLayer` funnel
  (Z-normalized, persisted), NO live push (H8 switch-only; K8 owns
  live-apply).

## 4. Editor canvas (all Canvas-local chrome)

- Tap = pure front-first pick over resolved quads (select/deselect);
  drag on a layer = ABSOLUTE `st.copy(dx, dy)` writes from the
  gesture-start snapshot (no drift, clamped at the setter);
  empty-canvas drag = pan; two-finger = `zoomAt` about the centroid
  + pan-on-travel. Loop keys on scene id, reads via
  `rememberUpdatedState` (anim ticks never break a drag); touch slop
  gates tap/drag; leftover single finger after pinch holds still.
- Viewport applied as pure translate→scale canvas transform (exact
  at zoom 1, term-for-term with the pure math); RESET VIEW restores
  identity; white selection ring on the selected layer.

## 5. Codec v8

One appended `transform` field (23 total): v1–v7 decode with identity
(never dropped), v8 garbage/unknown-future degrades to identity, encode
always v8. The 8 legacy pins bumped mechanically (prefix v7→v8,
identity token `\t0,0,100,0` appended, unknown-future marker v8→v9);
nothing weakened.

## 6. Tests — `SceneTransformTest.kt` (NEW, 54 tests)

Model/codec (validate/parse/encode/clamp/rotation), 12+ composition
known-answers (translate/scale/rotate/combined/pivots/sub-rect),
frame + inverse parity, hit/pick (incl. rotated), viewport
(identity/round-trip/zoom-anchor/clamp/zero-zoom), v8 migration
(v1–v7→identity, malformed→identity), resolve/preview parity
(identity byte-path, composed quad, ghosts static-only), negative
control (sabotage tripped exactly the 12 static-sensitive tests),
3 structural pins (editor owns viewport+picking, GL/service
isolation, shared-core wiring incl. `resolveComposedPx` in GL).

## 7. Verification record

- 841/841 both local gates (kotlinc 2.1.20 + 2.2.20) at every K3 push.
- Exact-HEAD dual CI SUCCESS on `3c3397f`: Development CI
  `44950991305` + Android CI and APK Release `44950997718` (unit
  tests + lint + assemble + packaging attestation). PR #2 CLEAN /
  MERGEABLE. No test weakened at any point.
- CI caught what the kotlinc harness cannot (Compose is
  CI-only here): `683f2d6` failed on three gesture-code errors —
  `awaitPointerEventScope` wrong package (fixed `de5deac`, which
  then proved the symbol is GONE in Compose BOM 2025.10.01, so
  `3c3397f` ported the loop to `awaitEachGesture`), a stranded
  `@Composable` annotation, and `positionChange()` being
  Boolean-shaped in this BOM (replaced with manual dx/dy from the
  stable `position` val). Lesson recorded: on this BOM, write new
  pointer-input code against `awaitEachGesture` + `position` +
  `consume()` only, and expect a first-push CI compile check for
  any Compose-touching change.
- Packaging attestation on the K3 release run (`44950997718`):
  SHA-256 `637be5c2f8edde36b3bb029577b3924b464a005210ed00b159314d33702181a2`,
  apksigner exit=0 (same cert `9d385472…b849246d`), zipalign `-c 4`
  exit=0, upload-copy byte equality True, DEX headers/checksums/
  signatures verified (3 files, 194,931 refs, max 65,177/dex —
  under the 65,536 hard limit; D8 splits further automatically if
  it ever overflows, so the per-dex warning is informational).
- Still TODO: emulator/device behavior (no local SDK; P0 protocol
  applies). Device validation PENDING per standing restriction.
