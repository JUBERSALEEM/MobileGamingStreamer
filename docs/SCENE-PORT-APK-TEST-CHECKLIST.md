# 0.5.63 scene regression APK: what to test

This APK contains compatibility groundwork, gesture safety changes and asynchronous preview media loading. It is NOT the completed ARCSTREAM engine port. Arbitrary normalized screen editing, a new background/camera editor and saved-data migration are not included. Legacy scenes/streaming paths remain in use.

## Before testing

- Update over 0.5.62 without clearing app data. Preserve/export important scenes through existing supported controls first. Do not uninstall if you need existing settings/scenes.
- Use non-sensitive test capture content and a private RTMP endpoint/receiver. Never share keys or login tokens in reports.
- Record phone/model, Android version, app version, capture mode (whole screen/app), output dimensions, scene orientation, scaling and crop pan/tilt.

## Priority 1 — existing data and scene editing

1. Open previously saved scenes: names, image/text, layer order, locks, source links and portrait/landscape placements should remain unchanged.
2. Tap overlapping layers, drag from the middle, resize and rotate. Repeat at 1x and 2x zoom. Check finger tracking, no snapping to the finger and no accidental main-tab navigation.
3. Pan empty canvas and pinch zoom. Rotate the phone during a drag, then start a new gesture. Snap guides must not remain stuck.
4. Lock/hide/delete a selected layer and attempt further editing. Locked layers should not move; hidden layers should not appear on air.
5. Save, leave the editor, reopen and restart the app. Verify placements survive.

## Priority 2 — image/video preview regression

1. Add a large image and a short video. Preview may initially be blank while loading; it must then display the image/poster without freezing controls.
2. Move/rotate the same media repeatedly. No repeated loading flashes or obvious decode-related stutter should occur on each drag update.
3. Rapidly replace media or switch scenes while loading. No previous scene's image may appear as the new source, and no crash should occur.
4. Revoke access/remove a file and reopen. Report the visible failure behavior; no success or live-content claim should be fabricated.
5. Video editor preview is still a poster, not proof of smooth broadcast video playback. Test actual receiver playback separately.

## Priority 3 — actual stream output (essential)

Use a capture fixture with different colours/labels in all four corners and upright centre text, plus an upright text layer and transparent PNG.

| Source → output | Scaling | Expected |
| --- | --- | --- |
| Landscape → portrait | FIT | Whole capture visible with bars, no stretch/tiny-centre defect |
| Landscape → portrait | FILL | Intentional crop fills output, overlays remain upright |
| Portrait → landscape | FIT/FILL | Corresponding fit/crop, no unintended inversion |
| Either → other | CROP with pan/tilt | Saved crop steering retained, not applied twice |

- Compare editor/preview with decoded receiver output; capture both and identify whether a defect exists only in the editor or on air.
- Rotate the captured app/device while streaming. Verify sizing updates, no frozen picture and upright text/PNG.
- Test your usual supported output resolution/frame rate; 2K30 only where the existing encoder gate permits it.
- Edit without Push Live: programme should retain its last confirmed scene. Push explicitly, then verify receiver output and apply status.
- Switch scenes repeatedly while streaming; microphone/game audio and stream connection should continue. Test existing transitions and missing media handling.
- Stop stream/capture and start again with fresh consent as required. Check no stale preview, stuck overlay or crash.

## Report template

- Device/Android/app version:
- Scene/capture/output orientation and dimensions:
- Scaling + pan/tilt:
- Exact numbered reproduction steps:
- Expected vs observed:
- Editor only / preview / actual receiver:
- Before/after screenshots or short recording (private content removed):
- Redacted built-in logs, if applicable:

CI/emulator success does not certify phone MediaProjection behavior, thermal/frame-pacing performance or actual receiver playback. A clean checklist is required before calling the scene incident resolved.
