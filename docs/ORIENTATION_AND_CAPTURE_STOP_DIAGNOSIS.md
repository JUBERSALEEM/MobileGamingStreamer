# Mixed orientation + silent capture stop: findings, fixes, verification

Branch: `arena/5d8f3871-mobilegamingstreamer`
Verified code SHA: `c81fdb0ea6b3d1e7c99662427e545bea1a39d870`
Screenshot analysed: `Screenshot_20261225_215405_BGMI.jpg`

## 1. Selected one landscape + one portrait, but both came out landscape

### What the code already does correctly
- `OrientationAssignment`, `DestinationProfile.dimensionsOf`, `DestinationPlanCodec` (v3, 18 fields, per-destination `orientation`, `sceneId`, bitrate, scaling), `DestinationRouting` / `EncoderGroupPlan.groups` (group key includes orientation, scene, quality, fps, codec, bitrate) all carry per-destination orientation independently.
- `MainActivity` builds the independent per-destination session (v2 plan) and bypasses the legacy shared-encoder route; `DualOutputEngine.bringUp` creates each encoder with `MediaFormat.createVideoFormat(..., profile.dimensions())`, and `DestinationSceneGlRenderer` owns a separate `ProgrammeRenderer`/Surface per target.
- There is **no** unconditional "force every output to landscape" path in the source.

### Confirmed defect fixed
`DualOutputEngine` derived one boolean for the entire session:

```kotlin
val portrait = inputs.firstOrNull()?.profile?.orientation == OutputOrientation.PORTRAIT
val evidence = cache.evidence(portrait)                 // once per sweep
val controller = EncoderRecoveryController(leader, portrait, 3, 10_000L) // every group
```

In a mixed landscape + portrait session, the portrait encoder group was evaluated with the **first input's (landscape)** capability evidence and recovery controller profile. Recovery/downgrade decisions for the portrait canvas therefore used landscape capability evidence, which can push or retain the wrong canvas shape instead of recovering the selected portrait output.

Fix: resolve orientation **per encode-group leader** via `portraitFor(groupId)` in both `sweepEncoderHealth` and `bringUp` (`capture/DualOutputEngine.kt`).

### Silent settings refusals made visible
`MainActivity.saveDestinationProfile` can refuse an orientation edit when:
- a broadcast is active/starting/provisioning (running encoders cannot change canvas size live),
- `YouTubeDualVerticalSettings` is enabled (it locks YouTube to landscape + YouTube vertical to portrait),
- `DestinationProfileRules.validate` rejects the profile.

Previously only `status` text changed; the orientation lanes gave no sign that the edit had been rejected. Now `AppShell` renders `Orientation change not applied: <reason>` directly beside the lanes (`orientationSaveError` in `MainActivity` / `AppShell`).

### Live per-output canvas evidence
`RtmpBroadcastService.outputOrientationsLine()` publishes each output's requested canvas and, once the codec reports its output format, the verified canvas (`W x H verified`) via `EXTRA_STATUS_OUTPUT_ORIENTATIONS` / `KEY_OUTPUT_ORIENTATIONS`, rendered in the floating HUD. This distinguishes:
- both requested landscape (selection/handoff/settings refusal), from
- mixed requested but one verified landscape (encoder/scene/codec mismatch).

A shared/blank `sceneId` still collapses `ReferenceScenes.beginProgrammes` to one reviewed scene snapshot, so both outputs can show the same *visual content*, but canvas width/height come from each profile's `dimensions()` and `MediaFormat`, not the scene snapshot. Physical-device evidence is still required to close this fully; emulator instrumentation has not passed in this repository.

## 2. Why capture stopped while the stream stayed LIVE, with no popup

### Reading the screenshot
- `LIVE` chip + `Screen capture ended. Reconnect screen capture to resume video; check destination status for the broadcast.`
- Two `YouTube` rows: `degraded (Screen capture interrupted; reconnect capture. RTMP may still be connected.)`
- `YouTube API LIVE ... confirmed by API`, `Stats read 211s ago`, `133 kbps`, `PREPARED —`, `CODEC FPS —`, `RECHECK YOUTUBE LIVE`, no modal.

### Exact event chain
1. Android ended the `MediaProjection` session and invoked `MediaProjection.Callback.onStop()`.
2. `RtmpBroadcastService.interruptCaptureFrom("android_projection_onStop")` retired the adaptive workload store, moved capture phase `ACTIVE/RECOVERING` → `TEMPORARILY_UNAVAILABLE`, called `activeDualEngine?.suspendCapture()`, released the projection, stopped the shared capture source, logged `CAPTURE_INTERRUPTED` and `CAPTURE_STAGE` (`component=shared_capture stage=projection_terminated source=android_onStop affected=all_outputs`), and posted the inline message above.
3. **RTMP sockets, encoders, audio and destinations were deliberately retained** so the broadcast can recover without re-provisioning. That is why YouTube still reports API `LIVE`, and why `133 kbps` is not proof of fresh video — audio/RTMP keepalive can continue while video is paused (`PREPARED —`, `CODEC FPS —`, stale stats `211s ago`).
4. `CaptureOutputHealth.present` marks outputs `DEGRADED` while capture is interrupted.

### Why no popup / no reason was shown
- `CaptureInterruptionBanner` is an **inline** banner inside the Activity's Stream/Studio UI (`StreamControlCentre`, `StudioPages`), not a modal dialog, and the user was in BGMI with the floating overlay.
- The floating overlay (`FloatingControlService`) rendered `ArcDestinationListView` + `RECHECK YOUTUBE LIVE`, **ignored `EXTRA_STATUS_CAPTURE_STATE`**, and `FloatingStatus` treated an active broadcast as `LIVE` unless the message started with `DEGRADED_PREFIX`. The capture-ended message does not, so the chip stayed `LIVE` while destination rows showed `degraded`.
- `RECHECK YOUTUBE LIVE` re-checks YouTube's API live status; it does not check capture or stats freshness.
- **Android's `MediaProjection.Callback.onStop()` supplies no reason code.** Revocation, "Stop sharing" in the system banner, another capture app taking over, or a locked/closed game are indistinguishable to the app. There is deliberately no `PERMISSION_REVOKED` phase; asserting thermal or a specific OS cause would be fabrication.

### Fixes applied to the live HUD
- `CaptureSessionPolicy.captureInterruptionExplanation(phase, source)`: honest text — Android ended screen sharing, OS supplies no reason code, lists common *possibilities* (not proven causes), states video paused while RTMP/encoders/audio retained, plus bounded diagnostic source (`android_projection_onStop`).
- `RtmpBroadcastService`: records bounded `lastCaptureInterruptionSource`, publishes `EXTRA_STATUS_CAPTURE_SOURCE` and `EXTRA_STATUS_CAPTURE_STATE` (also persisted as `KEY_CAPTURE_SOURCE`), plus `EXTRA_STATUS_OUTPUT_ORIENTATIONS`.
- `FloatingStatus.floatingStatusFor(..., capturePhase)`: interrupted capture now shows `DEGRADED` (or `RECONNECTING`), not a bare `LIVE` chip, even though RTMP is alive.
- `FloatingControlService`: explicit `⚠ SCREEN CAPTURE ENDED` card on the HUD with the explanation and a one-tap `RECONNECT CAPTURE` button. That button launches `MainActivity` with `FloatingControlService.EXTRA_AUTO_RECONNECT_CAPTURE`, which calls `reconnectCapture()` → fresh Android consent prompt → `ACTION_REAUTHORIZE_CAPTURE` to attach a new projection to the still-live broadcast.
- `FloatingControlService` also shows the per-output requested/verified orientation line under `DESTINATIONS / OUTPUTS`.

## 3. Verification

| Check | Result |
|---|---|
| Local Python static suite (439 existing + 7 new wiring tests) | 446 OK, 0 failures |
| `scripts/check_duplicate_imports.py` | 998 Kotlin files, 0 duplicate imports |
| CI `verify_only=true, skip_emulator=true` run `51818971803` (`c81fdb0`) | **SUCCESS** — compile, all Gradle JVM tests (including `CaptureInterruptionExplanationTest`, `FloatingCaptureInterruptionStatusTest`), UI render, lint |
| CI `release_verification_only=true` run `51820743161` (`c81fdb0`) | **SUCCESS** — release build, lint, dev signer, zipalign/apksigner, DEX, 16 KB native page check; artifact `release-verification-c81fdb0ea6b3d1e7c99662427e545bea1a39d870` |
| Emulator instrumentation | **NOT PASSED** (historically skipped; `skip_emulator=true`) |
| Physical S25 Ultra mixed-orientation + capture-stop qualification | **DEVICE PENDING** |

Failed intermediate CI runs on this branch were fixed forward: `51817482162` (Kotlin symbol/companion/import errors), `51817956063` (private companion access), `51818460996` (transient Robolectric `android-all-instrumented` Maven fetch failure; no failing JUnit cases; re-dispatched cleanly as `51818971803`).
