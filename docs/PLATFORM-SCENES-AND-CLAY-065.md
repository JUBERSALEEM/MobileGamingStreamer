# 0.5.65 — platform scenes, startup chain and reference Clay

## Architectural diagnosis

The previous implementation had independent destination encoder settings but only one composed scene texture. Changing destination orientation could crop/scale that texture; it could not produce a genuinely different scene for each platform. A scene dropdown without changing the producer/render chain would have been a false feature.

The new contract is:

1. Platforms → metadata → output orientation → **scene layouts per platform** → resolution → frame rate → bitrate → picture/audio → verify.
2. Each `DestinationProfile.sceneId` refers to the reference library, not the retired MGS scene schema. The scene step filters choices to the output aspect, creates the appropriate canvas and opens the actual editor within the guide.
3. Preferences preserve the assignment. Legacy records without an assignment remain readable. The actual destination-plan handoff, not just the UI model, carries scene IDs into the service.
4. Consent readback names each scene and includes its content fingerprint. Changing a scene before final confirmation changes the consent summary.
5. Final confirmation freezes reference scene snapshots **before** asynchronous provider/projection work, without activating camera/capture. The service uses those snapshots rather than a newer editor draft. Reconnect retains the programme snapshot.
6. Matching profiles **and scene assignments** can fan out one encoded composition. Different scenes, even at identical dimensions, require independent pipelines. Service-side checks reject a contradictory shared-canvas handoff.
7. Independent pipelines share one `ProgrammeCapture` and one registry of source frames. Each encoder gets a separate `ProgrammeRenderer` composition drawn at that encoder's exact configured dimensions, then uploaded/presented through its EGL context. This is a bitmap-composition/texture-upload path, not a zero-copy claim.
8. Camera/video/animated-image/timer source lifetimes include every frozen on-air scene and transition source. Camera permission/foreground type checks include all selected scenes. Conflicting front/back camera requests are refused rather than silently showing the wrong camera.
9. Compatible Take updates the on-air snapshot of the already assigned scene, without replacing another platform's scene or its encoder size. Independent transitions use the reference timeline. A wholly unassigned scene cannot silently take over another output.

## Validation and failure behavior

- Missing/deleted scenes, wrong-aspect scenes and unconfigured empty canvases produce named blocking messages.
- The editor's save-error and existing capture-ownership guards remain in force.
- Per-platform output/profile edits are blocked during startup/live encoding, as before.
- Frozen programmes and their source-lifetime list are cleared on stream end. Confirmed but unstarted snapshots are replaced on the next final confirmation; they do not activate camera providers.
- The existing audio, metadata/privacy, OAuth, endpoint, RTMP reconnect, encoder-capability and two-tap stop paths are not replaced.

## Reference-port audit

The pinned reference remains ARCSTREAM commit `5cff4582bbb5f1eb385cc4ef41e34cccf15e783f`. Fresh branch access returned HTTP 403 in this session. Therefore this review cannot certify equality to a newer remote branch tip.

- `scripts/verify_scene_engine_upstream.py` verifies 61 exact imported files and four documented host adaptations.
- `scripts/verify_reference_editor_bindings.py` audits **all 39 reference editor callbacks** against the host. No callback is missing.
- The port includes reference source/zone picking, media selection, crop/framing, source geometry/order/visibility/lock, camera settings, backgrounds, aspect, transitions, templates and persistence.
- The new multi-platform source-lifetime adaptation is explicitly recorded in the upstream manifest rather than hidden by overwriting original hashes.
- CHAT/ALERT reference kinds are labelled cards, not operational chat/alert integrations. Their current labels remain explicit. Real connected widgets, arbitrary wipes/slides and zero-copy GPU rendering are not features secretly present in the pinned reference.
- Live Take currently updates an already assigned scene's content; changing an output to an entirely different scene/geometry still needs explicit output reassignment and a fresh start. There is no ambiguous global Take that overwrites all destinations.

## Clay rewrite

The supplied references specify pale lavender ground, milky upper crowns, saturated lower cushion volume, broad violet cast shadows, pastel periwinkle/blush sibling plates and raised violet actions. `ClayReferencePalette.kt` now owns those material roles for Clay independently of Glass/Neu. Alternate colour-family and night-mode choices remain functional instead of being silently replaced with lavender.

`ClayStudioMaterial.kt` uses zero-spread blurred shape shadows and a four-stop opaque body gradient. White crowns and deeper lower bodies provide the screenshot's volume without nested solid corner outlines or blurring text. Explicit card subtones are stronger; palette choices are not tied to scroll position. Mobile Gaming Streamer branding, truthful account state, real telemetry and supported audio channels are retained rather than copying Aethercast demo content.

The references and this app have different navigation, controls, data and device dimensions. Visual review must use native production renders; neither compilation nor this report establishes 100% pixel identity.

## Version and tests

Version: **0.5.65 / code 76**. No illustrative PNGs or supplied reference images are included in commits or APK resources.

New regression coverage includes profile/service-wire assignment round trips, separate routing for distinct scenes at identical dimensions, shared routing for identical scenes, frozen snapshots/reconnect, targeted Take, missing/wrong-aspect scenes, freeze-before-provisioning, and real startup-guide landscape/portrait selection callbacks.

Final remote verification results will be appended after compilation, the complete tests, native renders and lint finish. These checks do not close the previous portrait MediaProjection runtime failure or certify physical-device multi-encoder throughput/receiver output.

## Final verification result

Run https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46663541982 **passed** on source `9c2c6f557bdb82cb60bae3949c71900e048c2913`:

- Production and instrumentation source compilation passed.
- Full app/reference unit-test stage passed; annotations scanned 245 app XML suites and 22 reference XML suites (suite counts, not individual test counts).
- Production Clay/Neu native-render tests passed. Evidence is under `audit/ui-render-review/`, including the new Clay Diagnostics render. `SOURCE.txt` records the exact source/run.
- Both-module Android lint passed.
- Offline release-readiness, provenance and 39-callback binding audits passed; 99 Python tests passed and no duplicate imports were found across 602 Kotlin files.

Manual review compared the actual Clay Stream and Diagnostics renders with the supplied screenshots: opaque lavender ground, milky crowns, violet lower cushion volume, broad soft casts, legible labels and raised action treatment. App navigation, supported controls and data remain MGS-specific; this is not an assertion of exact screenshot pixels.

No APK was assembled, signed or published by this verify-only run. Native device instrumentation was compiled but not executed. The new per-output bitmap-to-GL texture presentation needs runtime pixel/receiver checks, particularly texture orientation, two simultaneous encoder outputs, performance/thermal behavior and stop/reconnect. The prior portrait MediaProjection crash remains an open runtime acceptance item, not a passing result inferred from unit tests.
