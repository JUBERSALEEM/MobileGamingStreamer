# Scene port phases 0–2: first implementation batch

## Pinned baseline

- MGS pre-port code: `c778d3b27cf5d6b758753f9f317bb616a9ff5324`, released as 0.5.62/code73, tag `v0.5.62-release.758`.
- Reference: JUBERSALEEM/ARCSTREAM `arena/b0736c01-arcstream` at `5f170da02755319a848cdb6b920be0b6b58ea770`.
- Known incident is user-reported broken scenes. Its precise current failure has NOT been reproduced on a phone in this workspace. Prior release CI is baseline evidence only, not proof scenes work.
- Existing saved data and codecs are untouched. No automatic migration or scene reset is performed.

## Implemented in this batch

1. `NormalizedScenePlan.kt`: ARCSTREAM-inspired pure normalized composition contract for the SCREEN/TEXT/IMAGE bridge spike. Explicit source window vs destination box; FIT vs FILL; clockwise rotation; visibility vs lock; stable paint order; output-pixel and NDC geometry; pointer deltas in local canvas coordinates without a second zoom correction. Rejects invalid dimensions/non-finite geometry and duplicate IDs. This is a geometry contract, not a content provider or new persistence format.
2. `SceneCapturePlanBridge.kt`: describes existing destination-profile capture placement in normalized units while retaining the exact legacy integer viewport. Preserves saved FIT/FILL/CROP pan/tilt. Converts top-left source windows to the existing producer-crop convention; does not change producer matrix or bitmap UVs.
3. `SceneCompositorGL.resizeCapture`: uses the compatibility bridge for its live capture viewport/crop; invalid geometry now retains last-good state instead of an unchecked success cast. No second projection, renderer, poller or delivery controller was introduced.
4. JVM tests added for portrait FIT, FILL crop, explicit crop-before-fit, resolution scaling, lock/visibility/order, GL quad orientation/rotation, pointer conversion, invalid inputs and capture parity across orientations/scaling/pan.

## What this batch deliberately does NOT claim

- It does not fix or reproduce the reported device incident yet.
- It does not expose arbitrary screen-layer placement in the existing editor.
- TEXT/IMAGE normalized geometry has test fixtures and NDC output, but is NOT yet wired to existing overlay slots or the preview. Legacy overlays continue using their current proven paths.
- Capture uses the same old placement policy through a compatibility bridge; it is not a new full render-plan-driven compositor.
- No saved-scene migration, schema bump, old-file deletion, UI replacement, camera port, stream restart, or provider swap.
- No Android/JVM execution, APK build, CI dispatch, pixel proof, frame pacing or device acceptance in this batch. Python source checks do not execute the new Kotlin tests.

## Phase 0 device reproduction procedure — pending

Use a private test endpoint and non-sensitive capture content. Record device/Android, app version, destination dimensions/scaling/pan/tilt, scene design orientation and capture selection (whole display vs app).

1. Open the existing scene without modifying it. Export/back up through existing supported scene controls before experimenting.
2. Use an asymmetric capture fixture: TOP LEFT red, TOP RIGHT green, BOTTOM LEFT blue, BOTTOM RIGHT yellow, with upright numbers/text in the centre. Include a transparent PNG and text overlay; do not use orientation-symmetric imagery.
3. Capture editor screenshot, on-device preview and decoded receiver screenshot at matching frames. Separate missing capture, wrong bounds/crop, inverted bitmap, bad gesture mapping and stale programme state.
4. Repeat landscape source→portrait output and portrait source→landscape output with FIT, FILL and steered CROP. Rotate while sharing and note actual capture bounds.
5. Move/resize/rotate image/text at 1x and 2x editor zoom; save/reopen; explicitly Push Live. Record whether preview and programme diverge before/after acknowledgement.
6. Stop/restart capture and stream separately. Verify no frozen old frame presented as fresh, no crash and no audio interruption during scene edits.

Collect only bounded/redacted geometry and lifecycle diagnostics. Never include stream keys, auth data or private screen content. Until this is done, the root cause remains open.

## Migration design — not yet executed

- Retain legacy storage/versioned codec as rollback authority.
- Decode existing anchor, margins, intrinsic content size, scale and rotation into resolved reference-canvas quads first; do NOT treat pixel offset as a fraction directly.
- Resolve a placement's centre/size/angle from that quad, normalize by its explicit design canvas, preserve source IDs/content/style/animation and alternate orientation stash.
- The screen starts as the legacy destination-profile capture placement. Destination crop must not be mistaken for an additional per-source crop and applied twice.
- Real CLOCK/TIMER/VIEWERS/STATUS kinds and linked source overrides need explicit mappings before any complete schema is adopted. These are absent from the three-kind spike contract; unsupported entries must remain legacy, never be silently dropped.
- Convert in memory and compare output fixtures first. A future persisted migration needs a backup, version marker, unknown-field policy, recovery UX and round-trip tests before writing new data.

## Next gates

- Phase 0: device incident reproduction + fixture screenshots remains open.
- Phase 1: foundational geometry added; full model/source contract and migration fixtures remain open.
- Phase 2: capture compatibility bridge added; normalized TEXT/IMAGE to actual GL slots and matching preview, plus synthetic pixel and physical receiver proof remain open.
- Next code batch should build a reversible legacy-quad adapter and shared preview/GL fixture tests, not replace the editor first. Validate this batch with approved JVM/Android compilation before promoting it to a release.
