# Integrated screen layout and capture-preview candidate (superseded)

> The user rejected this layout/engine approach. The active replacement is documented in `REFERENCE-SCENE-CUTOVER.md`. The earlier candidate below is historical, not the current Scenes route.

## What changed in this pass

This pass moves beyond geometry scaffolding: screen-region choices are now carried by the scene into the running GL compositor, and the editor can draw actual captured input under its draft overlays.

### Fixed canvas / stream intent

- Portrait is explicitly 9:16; landscape is 16:9.
- Editor canvas is centred and height-bounded without changing its aspect. Scene cards identify the ratio.
- Fixed an existing orientation bug: editor viewport centre/zoom was remembered by scene ID only, retaining landscape reference coordinates after changing to portrait. It now resets with reference dimensions.
- The output-orientation token is displayed separately. Before streaming, USE THIS CANVAS FOR STREAM OUTPUT applies the scene's orientation through the existing output action. It does not silently change destination profiles or an active encoder's dimensions.

### Actual screen placement, not decorative guides

`SceneScreenLayoutResolver` is shared by the editor capture background and `SceneCapturePlanBridge` → production `SceneCompositorGL`.

- Regions: Full, Top third, Middle third, Bottom third. Portrait 1080x1920 yields three 1080x640 regions. Integer boundary derivation leaves no dropped row on other resolutions.
- Fit: entire picture inside selected region, preserving aspect.
- Width / Height: fills that axis, crops overflow inside the region, never bleeds into the neighbouring third.
- Compact: centres a whole picture at 72% of Fit size.
- Cover: fills the selected region, cropping the picture as needed.
- Output profile: restores legacy destination FIT/FILL/CROP/pan/tilt; the legacy editor background is clearly described as approximate Fit, not certified output parity.
- Empty regions remain black; third guide lines and selection chrome are editor-only.
- A screen-only scene is now valid without a dummy text/image overlay. Source-selection, delivery and in-place switch gates recognise it explicitly; overlay counts are not fabricated.

### Persistence and live application

- Existing legacy scenes continue to encode as v10 unchanged.
- Explicit screen layout uses v11 and a strict `capture:slot,sizing;alternate-slot,sizing` record. Layer field shape and old decoders v1–v10 remain supported. Malformed v11 layout cannot be acknowledged as a valid scene.
- Portrait and landscape screen placements can diverge and survive switching, matching the existing alternate overlay-placement concept.
- Delivery strips the unused orientation layout and chooses the output orientation's placement.
- Layout updates and overlay changes apply on the existing GL owner thread. The next capture placement is validated before changing the stack; outgoing transition snapshot occurs before the incoming layout is installed. Existing service delivery acknowledgement remains authoritative.
- Editor changes remain staged until explicit Push Live; selecting another active scene uses the existing live-switch path. No second programme-state singleton was introduced.

### Real capture input in the editor

- `ScenePreviewReadback` samples the existing scene source's OES input, not a mock picture and not another MediaProjection session.
- An offscreen framebuffer bounds readback to 320px longest edge and at most four updates per second, only with a subscribed foreground editor.
- Original capture source dimensions accompany each small bitmap so layout aspect uses the real source, not thumbnail rounding.
- Editor uses the current draft's screen placement under its existing overlay preview. This is an input + draft-composition preview, NOT decoded RTMP playback or proof of exact on-air styling/video timing.
- Frames are ephemeral memory-only; no persistence/network. Leaving/stopping the foreground editor clears the shared frame. Teardown clears publisher state and GL texture/framebuffer resources. Preview errors disable preview rather than start recovery or stop streaming.
- GL framebuffer, viewport, blend and scissor state are restored after sampling; capture/overlay shaders rebind their own textures/attributes.

## Important scope limits (do not hide these)

- Real frames require an active user-approved **SceneSource** capture. The direct/pristine-default ScreenSource path does not publish this preview. Choose an explicit scene screen-sizing mode and make that scene active before starting, or Push Live into the scene path.
- There is no new standalone pre-broadcast screen-sharing/consent workflow in this pass. With no active capture the editor shows a truthful no-frame state and schematic region, not fabricated live footage.
- A still/paused source may stop issuing frame callbacks. Frame age is shown; a stale picture is not labelled continuously live.
- One capture source can be assigned to one selected region. This is not three independently captured apps, nor a camera/browser/remote-source port.
- Existing image/video/text/widget layers remain their legacy content/rendering paths. Arbitrary independent width/height layer-box editing, new backgrounds/camera UI and a wholesale normalized-model renderer replacement are not complete.
- Existing per-destination output settings can differ from the design canvas. Output profiles are not silently overwritten; check the output indicator and profile settings.
- Remote ARCSTREAM source could not be fetched again in this pass (403; public URL 404). Implementation follows the previously recorded source audit and explicit user requirements, not a claimed fresh full-repository read.

## Validation performed

- Installed temporary PyPI-bundled JVM/compiler outside the repository; used the local harness's Android/JUnit stubs to compile 170 pure main files and 45 scene test files.
- Scene suite: **767 passed, 0 failed** (includes seven new screen-layout tests: equal/odd thirds, mode containment, fit semantics, screen-only source/delivery, legacy compatibility and alternate-orientation persistence).
- 91 Python source checks passed; duplicate import audit clean.
- Added Android instrumentation probes for top/middle/bottom placement and preview readback orientation/viewport restoration, using the production compositor and native surfaces. These probes have NOT been executed in this pass.
- Pure/stubbed JVM results do not establish Android/Compose compilation or GLES correctness. No CI, APK build, physical receiver playback, phone gesture, performance, thermal or 100-cycle acceptance run was performed for this change.
- Existing unrelated whitespace warnings in StudioStatusTest/FloatingStatusTest were not changed; targeted changed scene source whitespace is clean.

## One consolidated device pass after an authorised build

1. Preserve existing data; open a saved legacy scene and verify no layout loss.
2. Select Portrait, verify visible 9:16 canvas, select Top/Middle/Bottom and compare equal thirds.
3. Select Fit/Width/Height/Compact/Cover on landscape and portrait inputs; confirm expected crop and black space.
4. Before starting, use the output-orientation button, inspect destination settings, activate the scene, then start user-approved capture/broadcast. Check real capture frames in the foreground editor.
5. Edit sizing while streaming: draft preview changes; receiver remains unchanged until Push Live. Then confirm receiver framing and apply acknowledgement.
6. Flip scene design orientation, change screen sizing, flip back; both placements should survive. Active encoder size does not change mid-session.
7. Check upright asymmetric corner fixture, upright text and transparent image in actual receiver output. Verify no thumbnail/output inversion and no tiny-centre capture.
8. Navigate away/background/stop capture and return; check frame-age/no-frame status, fresh resumption, no stale image presented as live and no leaked capture resources.
9. Switch scenes rapidly and test existing transitions/audio/stop/reconnect, then repeat at supported output resolutions. Record actual stream evidence rather than treating CI or a preview as proof.

The full original port plan's phases 3–6 are therefore NOT all complete. This candidate implements the requested fixed screen regions, sizing, real-input preview and live-delivery integration; remaining renderer/editor parity and physical validation gates are explicitly above.
