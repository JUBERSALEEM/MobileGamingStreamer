# Local pre-broadcast scene designer (superseded candidate)

> Superseded by the reference scene cutover. The service/editor described below have been retired from Android source paths. See `REFERENCE-SCENE-CUTOVER.md` for the active implementation and pending acceptance. This document is retained as historical context, not current behavior.

Implemented on the working branch; Android compilation and runtime acceptance are still pending. No APK build, CI dispatch, release, commit or push was performed for this change.

## User flow

1. Open a scene editor and choose START LOCAL SCREEN PREVIEW.
2. Grant separate Android screen-sharing consent. The selected scene becomes the programme scene and sets its default output orientation.
3. The production SceneSource compositor renders screen input plus scene layers into a local ImageReader through GlStreamInterface. The editable canvas displays that complete frame, retaining selection/gesture geometry but not painting duplicate overlay pixels.
4. Persisted scene/source edits feed a debounced compositor update. Stop is available in the editor and foreground notification. Changing canvas orientation requires restart/fresh consent.
5. GO LIVE first stops local preview, waits up to five seconds for capture release, then continues normal broadcast review and fresh Android consent. Consent tokens are not reused. Preview itself opens no encoder, microphone or network publication.

## Lifecycle / privacy

A mediaProjection foreground service owns the projection and a DESIGNER capture ticket, mutually exclusive with broadcast and diagnostic capture. Resource work is serialized off the UI thread; readback has a separate worker, 5 Hz publication cap, one pending UI publication and generation fencing. Frames remain ephemeral in memory. Teardown releases capture and drops session imagery. Startup has an eight-second no-frame timeout. Process recreation does not silently restart sharing.

The local frame is scene-composition evidence, not decoded receiver/network evidence. Independent destination scaling/quality can differ. Full-display sharing can show recursive designer imagery; choose the game/app where Android supports app sharing. Switching apps may pause the chosen app: static/paused frame age is disclosed.

## Validation performed

- Local pure Kotlin scene harness: 170 production files, 46 test classes, **773 passed, zero failed**. Includes six new ownership/source-wiring guards; these do not execute Android/GL.
- Python script unit tests: **91 passed**.
- Duplicate Kotlin imports audit: clean (rerun before handoff).
- Added LocalSceneDesignerServiceTest instrumentation: real system consent, local rendered portrait frame, top-to-bottom draft update and capture release. **Not compiled or run.** Existing emulator render script now includes this test and expects 20 tests, matching the current four selected classes. Script was not dispatched.

## Pending acceptance — do not label device-verified

Android/Compose compilation; real consent/start/stop/cancel/revoke/background/process-death behavior; local frame orientation/color/aspect for portrait and landscape; overlay edit parity and media/widget refresh; app-only versus whole-display capture; startup timeout and memory-pressure cleanup; preview-to-broadcast fresh-consent path; independent destination FIT/crop; real receiver playback; physical Samsung hardware and soak/performance. The low-resolution monitor does not prove full-resolution encoding or RTMP delivery.
