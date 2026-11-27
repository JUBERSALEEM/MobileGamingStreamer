# Professional Live Studio — research, gap analysis, phase plan

*Status: living document for the autonomous master prompt (phases 1–9). Research
conclusions below were gathered from official/credible sources in this cycle;
implementation status is updated per phase.*

## Phase 1 — Research conclusions (with sources)

**OBS Studio (desktop reference):** source editing centres on (a) quick canvas
actions — Fit to Screen, Stretch to Screen, Center to Screen, Rotate — and (b)
an exact numeric **Edit Transform** dialog: Position X/Y, Rotation in degrees,
Size (W/H), Scale multiplier, Crop, **Bounding-box type** (fit / stretch / inner
bounds) and **Positional Alignment** (which anchor point the X/Y refer to).
Professional guidance: rotation is most predictable about the centre; numeric
entry is for pixel-perfect placement, canvas gestures for visual placement.
Sources: OBS "How To Crop, Resize, Stretch & Rotate Sources" guides
(macmyths.com/obs-studio-how-to-crop-resize-stretch-rotate-sources/;
umatechnology.org same title), consistent with OBS's own Transform menu.

**Streamlabs Mobile (mobile reference):** an **Editor** mode with a **Layers**
panel (top-right) that adds camera, widgets (chat box, donation ticker, sponsor
banner), images, custom text/URL embeds, screen share and stream labels; layers
are placed by **pinch to resize and move**; **Themes** apply ready-made scene
layouts; saving updates the live stream directly. Sources:
support.streamlabs.com "Streamlabs Desktop For Mobile" (4413184057371),
"Editor Mode" (4413183964955), streamlabs.com mobile streaming guide.

**Interaction patterns appropriate on a phone** (synthesis): one-finger drag =
move / pan empty space; two-finger pinch = workspace zoom AND element resize
depending on target; explicit selection state with handles; numeric fields as
the precision fallback; layer list = draw order; undo as a safety net; no
hover-dependent UI.

## What MGS already supports (verified by source inspection, this cycle)

- **Model:** `StreamScene` = ordered layers (`zOrder` 1..N, normalized after
  structural edits); layer kinds TEXT, IMAGE, CLOCK, TIMER, VIDEO, VIEWERS,
  STATUS (widgets render live values, never store them — honesty by design).
- **Transforms:** `SceneLayerTransform` (offsets, integer percent scale,
  integer degree rotation, pivot) — K3 free-transform home per layer.
- **Canvas gestures** (`studio/canvas/SceneCanvasGestures.kt`): modes
  move / pan / pinch-zoom (focal-point zoom + centroid travel) / corner scale /
  rotate; locked layers reject geometry; touch-size hit testing at any zoom.
- **Precision:** snapping engine (`SceneSnap`: move snap to canvas centre/edges
  + peers, clamp-to-safe-bounds, transformForFit / Fill / FullCanvas); numeric
  X/Y (centre px), scale %, rotation °, opacity via the inspector
  (`SceneInspector.transformForScale/Rotation`, `parseInt` bounds).
- **Handles:** handle layout + hit-testing + corner-scale + rotation-drag math
  (`SceneInspector.handleLayout/hitHandle/scaleForCornerDrag/rotationForRotateDrag`).
- **Layer management:** drag-reorder (front-first display), duplicate, jump to
  front/back, lock, enable/disable (eye), seven add actions
  (`SceneLayerManager`, `SceneLayerOrg`, `studio/layers/LayerManagerSheet.kt`).
- **Shared sources:** registry with explicit layer-level overrides (K2/K3) —
  source content shared, placement private.
- **Templates:** 3 built-ins (title card, lower third, stream timer) built as
  REAL scenes through the normal codec path.
- **Persistence:** versioned TSV codec (v8, 24 fields incl. `locked`),
  scene collections store, restore-last-edited.
- **Live:** H8 in-place scene switch that never touches capture/encoder/RTMP.

## Gaps (verified missing, in priority order)

1. **Undo/redo** — no history anywhere in the editor (OBS/Streamlabs both
   treat it as a basic safety net). → *Phase 2, implemented this cycle.*
2. **Professional gaming layout presets** — only 3 text-oriented templates;
   no gameplay-first / facecam-ready starting layouts. → *Phase 3.*
3. **One-tap centre/original-size quick actions** — the math exists
   (`transformForCenter`, fit/fill/full-canvas) but the inspector exposes only
   some; add the missing one-tap buttons. → *Phase 3.*
4. Studio Mode (preview/program with explicit Take-Live), stinger transitions,
   widget packs (donation/alert feeds) — roadmap S3–S7; larger surface, kept
   OUT of this cycle's scope (see docs/SCENE_LAYOUT_PLAN.md roadmap); no fake
   donation/alert data per the honesty rules.

## Phase plan (implementation)

- **P2-A Undo/redo:** pure bounded engine (`SceneUndoRedo`, cap 25, forward
  stack cleared on new commit) + unit tests; wired into the editor screen
  (AGP-only) with toolbar buttons; every committed scene mutation pushes the
  pre-edit state.
- **P3-A Gaming layout presets:** `GAMEPLAY_FIRST`, `FACECAM_READY`,
  `FULL_STACK` — built as REAL layers (text/timer/image slots) through the
  SceneTemplates conventions (1080p canvas, disjoint frames, codec round-trip,
  unknown id → null); no fake viewer counts/donations; empty image slots are
  honest placeholders the user replaces.
- **P3-B Quick actions:** expose Centre + Original-size + Fit + Fill + Full
  canvas as one-tap inspector actions using the existing pure transforms.
- **P4/P5 performance, P6 security, P7 policy docs, P8/P9 verification:** see
  the phase tracker in the engineering report.

## Preview/output consistency (verified)

The canvas preview (`studio/canvas/SceneCanvas.kt`) renders the SAME
`StreamSceneLayer` model through the SAME validation (`toOverlaySpec`) the GL
compositor consumes; transforms are pivot-based affine in both paths
(`SceneTransform` home quad → draw quad). No parallel decorative model exists.
Empty image slots render nothing (syntactic gate) — never placeholder art.
