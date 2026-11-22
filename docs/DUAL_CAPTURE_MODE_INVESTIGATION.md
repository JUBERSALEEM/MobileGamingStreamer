# Dual Capture Modes + Stream Continuity — Investigation (P0-C)

Status: INVESTIGATION → IMPLEMENTED (see `docs/P0_DUAL_CAPTURE_CONTINUITY.md`).
HEAD context: written on top of `ee2ca84`; c1ab8c4 is audited below from its
shipped diff, not from memory.

## 1. Audit of c1ab8c4 (what shipped, read from the diff)

`c1ab8c4` ("P0: entire-screen capture consent so BGMI restarts survive")
changed exactly one behavior: `MainActivity.launchProjectionConsent()` on
API 34+ now calls

```kotlin
manager.createScreenCaptureIntent(
    MediaProjectionConfig.createConfigForDefaultDisplay()
)
```

pre-34 keeps the plain `createScreenCaptureIntent()`. `StreamContinuityTest`
pins `createConfigForDefaultDisplay()` + `UPSIDE_DOWN_CAKE` + honest
entire-screen copy; `StudioPages` transport explains entire-screen scope.

Effect: on Android 14+ the system picker no longer offers single-app
capture at all. BGMI restarts cannot end the session (there is no
single-app session to end), so the stream survives — but the user's
choice is silently removed. That is the behavior this workstream
reverses: both modes must be supported, and capture loss must interrupt
video without destroying the RTMP broadcast.

## 2. Supported consent APIs by Android version (verified contracts)

Project: `compileSdk = 36`, `minSdk = 29`, `targetSdk = 36`
(`app/build.gradle.kts`). All symbols below exist in compile SDK 36; the
config overload requires a runtime API-34 guard (`minSdk 29` devices use
the legacy path).

| Device | Call | System behavior |
|---|---|---|
| API 34+ | `createScreenCaptureIntent()` (no-arg) | User-choice dialog: Share One App or Share Entire Screen. Officially "identical to calling `createScreenCaptureIntent(MediaProjectionConfig)` with `createConfigForUserChoice()`" |
| API 34+ | `createScreenCaptureIntent(createConfigForUserChoice())` | Same user-choice dialog, explicit. Preferred when the app wants to state the choice explicitly |
| API 34+ | `createScreenCaptureIntent(createConfigForDefaultDisplay())` | Restricted dialog: entire display only, no single-app option |
| Pre-34 | `createScreenCaptureIntent()` | Entire-display capture (single-app capture does not exist below 14) |

Source: `MediaProjectionManager` API reference (createScreenCaptureIntent
overloads). Pre-34 behavior follows from single-app sharing being an
Android 14 feature; the legacy intent path is unchanged across versions.

P0-C uses row 2 on API 34+ (explicit user choice) and the legacy row on
pre-34. The config overload does not exist below API 34, so the call
site keeps the `Build.VERSION_CODES.UPSIDE_DOWN_CAKE` guard.

## 3. Why forcing entire-screen was not acceptable as final design

1. It removes a user choice the platform deliberately offers (privacy:
   single-app share excludes notifications and other apps).
2. Android itself treats forced entire-screen as misuse: the platform
   documents `OVERRIDE_DISABLE_MEDIA_PROJECTION_SINGLE_APP_OPTION` as an
   override "implemented when apps misuse the
   `createConfigForDefaultDisplay()` API to force full-screen capture",
   and directs apps to allow the default user-choice behavior or pass
   `createConfigForUserChoice()`. Source: Android "Device compatibility
   mode" documentation.
3. Product requirement: BGMI streamers legitimately want single-app
   capture (clean feed, no notification leaks). The correct fix is a
   capture lifecycle that survives app closure, not removing the mode.

## 4. No mode-query API (verified absence)

Nothing in the `MediaProjection` / `MediaProjectionManager` API surface
reports which scope the user picked after consent: no getter, no extra
on the result intent, no reason/mode on `MediaProjection.Callback`.
The Android 14 additions (`onCapturedContentResize`,
`onCapturedContentVisibilityChanged`) report size/visibility events,
not the selected scope, and are heuristics at best (visibility events
also fire in multi-window entire-screen capture).

Consequences, all honored by the implementation:

- The app never claims to know whether the user picked One App or
  Entire Screen, and never claims which package was picked.
- Pre-start copy explains both options exist and that the Android
  picker owns the choice.
- Interruption copy covers both cases ("screen capture ended") without
  attributing a cause.

## 5. Projection lifecycle constraints (platform, non-negotiable)

- `MediaProjection.Callback.onStop()` is terminal for that session.
  After it: `createVirtualDisplay` fails, the token is unusable, the
  session can never resume. Verified in the `MediaProjection.Callback`
  reference and relied upon by the existing service design.
- No reason code: closing the captured app, "Stop sharing" in system
  UI, and genuine revocation all surface as the same bare `onStop()`.
  The implementation therefore treats every `onStop()` as
  undifferentiated session termination — never as proof the user wants
  the broadcast to stop.
- Per-session consent on 14+: a new `MediaProjection` requires a fresh
  consent result. Tokens cannot be cached or re-minted silently. Every
  reauthorization launches the normal system consent flow and waits for
  `RESULT_OK`.
- Single-app sessions end when the captured app's task is removed
  (the BGMI close/reopen trigger). Entire-screen sessions are
  unaffected by app closure.

## 6. RootEncoder 2.8.1 audit (read from GitHub tag `2.8.1`)

Dependency: `com.github.pedroSG94.RootEncoder:library:2.8.1` (JitPack).
The following is read from the tagged sources, not assumed.

- `StreamBase.changeVideoSource(source)`: inits the replacement at the
  live encoder geometry, stops the old source, clears the GL surface
  texture, starts the replacement (rolling back to the old source if
  the start throws), releases the old source, and re-points the field.
  Encoder, socket, and audio are untouched — the RTMP session survives
  the swap. Already used by the app's live scene switching.
- `StreamBase.changeAudioSource(source)`: same shape for audio —
  init/stop/start-with-rollback/release, encoder and socket untouched.
  This is the supported game-audio restoration path on reauthorization.
- `ScreenSource.stop()` after session death is crash-safe: it releases
  a (possibly system-released) `VirtualDisplay` (idempotent), releases
  its `Surface`, quits its handler thread, and unregisters its
  callback. `release()` is a no-op. `isRunning()` reads the VD field,
  so a dead-but-unstopped source still reports running and the swap
  path starts the replacement.
- `MicrophoneManager` read loop (backing both the mic leg and the
  playback leg of `ProcessedMixAudioSource`, and `InternalAudioSource`):
  `AudioRecord.read` errors only log and yield no frame; the loop
  continues and the `running` flag is untouched. A dead playback leg
  therefore cannot crash audio, and the app's mixer (documented
  mic-always-flows design: the game queue is polled opportunistically
  with a 12 ms timeout, never blocking the mic) keeps emitting
  microphone audio while the game leg is silent.
- `ScreenSource` ctor writes the static `MediaProjectionHandler`
  holder; the app's `SceneSource` deliberately does not (documented in
  its KDoc). Recovery builds the same source kind the session already
  runs, so holder behavior matches the initial-start path exactly.

## 7. State ownership design

- Broadcast/socket state: the existing `StreamPhase`
  (IDLE/STARTING/LIVE/RECONNECTING/STOPPING/STOPPED) owned by
  `StreamRecoveryDriver` is reused unchanged. Socket recovery never
  touched capture (documented on the retry path), so the old
  "never retry without a live projection" gate in
  `decideConnectionFailed` was the coupling point: it is removed, and
  RTMP failures now follow the existing bounded retry/exhaustion policy
  regardless of capture state (mandated behavior change; the old pin is
  replaced, not weakened — see `docs/P0_DUAL_CAPTURE_CONTINUITY.md`).
- Capture state: new `CapturePhase`
  (NOT_STARTED/REQUESTING_PERMISSION/ACTIVE/TEMPORARILY_UNAVAILABLE/
  REAUTHORIZATION_REQUIRED/RECOVERING) owned by the service, decided by
  the pure `CaptureSessionPolicy`, published on every status broadcast
  (`EXTRA_STATUS_CAPTURE_STATE`) and persisted for recreation.
  `PERMISSION_REVOKED` is deliberately NOT a separate detectable state:
  §5 shows Android exposes no reason code, so revocation and app
  closure share the interruption path honestly.
- Watchdog: the 20 s stall rule is exempted while capture is not
  ACTIVE (silence is expected, same rationale as the RECONNECTING
  exemption), via an additive defaulted parameter — existing watchdog
  pins stay green untouched. A 25 s reauthorization bound covers the
  RECOVERING window and returns to REAUTHORIZATION_REQUIRED (broadcast
  still alive), never to a silent stop.
- RTMP session identity: reauthorization performs no `beginSession`,
  no `release`, no `stopSelf`. The `GenericStream`, encoder, socket,
  diagnostics token, and session token all survive; only the capture
  resources (projection, callback, video/audio sources) are replaced.

## 8. Known platform/architecture limitations

1. No silent recovery: every new projection needs fresh user consent;
   the stream waits (audio continuing) until the user taps Reconnect
   and approves. This is a platform requirement, not an app gap.
2. Game-audio-only (GAME) mode loses ALL audio during interruption
   (its only leg is playback-bound); mic-including modes keep the
   microphone. Game audio is restored by the audio-source swap on
   reauthorization.
3. The app cannot distinguish "user closed BGMI" from "user pressed
   Stop sharing": both present as interruption-required. Explicit
   in-app Stop Stream remains the only authoritative broadcast end.
4. Pre-34 devices have entire-screen capture only (platform has no
   single-app mode there); the dual-mode UI is honest about this.
5. Frozen-frame rendering during interruption depends on the
   device/encoder (GL force-render may repeat the last frame or go
   black); the UI never claims live video while interrupted regardless
  of what the encoder emits, because video-health lines are suppressed
   until a post-attach frame signal arrives.
6. Recovery is verified by architecture + JVM/structural tests + CI
   compilation; physical-device validation on the S25 Ultra remains
   PENDING (requires explicit after-7PM-UAE permission).
