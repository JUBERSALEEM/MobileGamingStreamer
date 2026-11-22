# P0 — BGMI stream continuity investigation

> SUPERSEDED by P0-C (`docs/DUAL_CAPTURE_MODE_INVESTIGATION.md`,
`docs/P0_DUAL_CAPTURE_CONTINUITY.md`): the root-cause analysis below
still stands, but the c1ab8c4 forced-entire-screen fix it recommended
was reversed — both capture modes are supported and capture loss now
interrupts video without stopping the broadcast. Kept as history.

Status: ROOT CAUSE IDENTIFIED (code-verified + platform-docs-verified).
Fix: constrain consent to entire-screen capture on API 34+ (this doc §8).

## 1. Observed behaviour

1. GO LIVE starts an RTMP stream.
2. The user picks BGMI in the Android screen-share dialog.
3. The stream shows BGMI.
4. The user closes BGMI (e.g. to restart the game).
5. The whole streaming session stops (RTMP disconnects; GO LIVE
   must be tapped again with fresh consent).

## 2. Lifecycle sequence (actual code path)

GO LIVE tap
→ `MainActivity.requestProjection()` → `launchProjectionConsent()`
→ `MediaProjectionManager.createScreenCaptureIntent()` with NO
`MediaProjectionConfig` (`MainActivity.kt:1260-1264`)
→ system consent dialog. On Android 14+ (S25 Ultra) this dialog
offers **"A single app" (listed first, pre-selected)** and
"Entire screen" (developer.android.com/media/grow/media-projection;
verified by three independent sources, §7).
→ user picks BGMI → `RESULT_OK` + `resultData`
→ `RtmpBroadcastService.startBroadcast()`:
`getMediaProjection(resultCode, resultData)`, registers
`MediaProjection.Callback` (`RtmpBroadcastService.kt:545-554`),
builds RootEncoder `ScreenSource(this, mediaProjection)` (whole
code path defaults to direct passthrough), prepares hardware H.264,
`startStream(url)`.
→ user closes BGMI → **Android terminates the single-app
MediaProjection session** (platform restriction, §7)
→ `MediaProjection.Callback.onStop()`
→ `handler.post { if (callbackRouter.onProjectionStop(sessionToken,
display != null)) stopBroadcast(PROJECTION_ENDED_MESSAGE) }`
→ `stopBroadcast("Screen capture permission ended")`:
RTMP `release()`, encoder/audio/projection release,
`stopForeground`, `stopSelf()` (`RtmpBroadcastService.kt:761-793`).

## 3. Root cause

**Our code never observes BGMI at all — Android ends a single-app
projection session when the captured app closes, and our
revocation handler (correct for genuine revocation) then stops
the whole RTMP session.**

Two halves, both verified:

(a) The trigger is the platform, not our code. Exhaustive search
proves no game/task lifecycle input exists anywhere in the app:
- `RtmpBroadcastService` has NO `onTaskRemoved` override (default
  keep-running applies; pinned by
  `StreamingLifecycleStructureTest.noTaskRemovedOverride...`).
- No `UsageStatsManager`, `getRunningTasks`, `getAppTasks`,
  `ActivityLifecycleCallbacks`, or `ProcessLifecycleOwner`
  anywhere in `app/src/main`.
- `MgsMicAccessibilityService.onAccessibilityEvent` is `= Unit`
  (mic concurrency only; ignores window events).
- `MainActivity.onStop()` only unregisters the status receiver
  (pinned: no `ACTION_STOP`/`stopBroadcast`/`stopService`).
- `requestStop` is reachable only from explicit user actions:
  the STOP LIVE button (`MainActivity.kt:378`) and the floating
  controls stop (`FloatingControlService.kt:312,317`).
- `FloatingControlService.onTaskRemoved` is an explicit no-op
  ("must not stop an active broadcast").
- Watchdog/stall logic keys off RTMP bitrate/encoder cadence,
  never off game or window state; with whole-display capture a
  BGMI close produces no bitrate gap (launcher frames continue),
  so no stall trip is involved.

(b) The stop itself is our terminal revocation path working as
designed for genuine revocation: `onProjectionStop` returns true
for the current session holding a display (unit-tested both
directions in `StreamCallbackRouterTest`), and `stopBroadcast`
tears everything down. The path cannot distinguish "user closed
the single captured app" from "user revoked sharing via the
status-bar chip / screen lock / another session" — Android
delivers the same `onStop()` for all of them, and after `onStop`
the session is invalid (`createVirtualDisplay` fails), so
continuing the same capture session is impossible by platform
design.

## 4. Whole-display vs single-app capture

- **Whole-display capture**: closing BGMI changes nothing. Frames
  continue (launcher → relaunched game), bitrate continues, no
  callback fires, no watchdog trips. This mode ALREADY provides
  the requested continuity — it is the existing supported path.
- **Single-app capture** (API 34+ only): closing/killing the
  captured app ends the MediaProjection session (`onStop`), which
  ends the stream as traced above. There is no API to keep the
  session alive, resume it, or even query which mode the user
  picked (confirmed: no post-consent mode query exists).

The S25 Ultra runs Android 14+, where the plain consent intent
defaults to offering single-app — so the reported behaviour is
the expected outcome of picking BGMI in the system dialog.

## 5. Test evidence

- `StreamCallbackRouterTest.staleProjectionStopCannotStopNewerSession`
  + surrounding guards: current-session `onStop` with a live
  display routes to stop; stale tokens and torn-down sessions do
  not (harness-green, both kotlinc versions).
- `StreamingLifecycleStructureTest`: no `onTaskRemoved` in the
  service; activity `onStop` cannot stop the stream; scene-source
  `onStop` only flips a guard (no teardown).
- `grep` evidence for §3(a) above is reproducible from HEAD
  `4ad91f6` (`app/src/main`, `*.kt`).
- No device logs are claimed: device validation is PENDING per
  standing constraints. The platform half of the diagnosis rests
  on official Android documentation (§7), not on-device
  observation.

## 6. Proposed minimal safe fix (implemented as P0)

Constrain the consent request to entire-screen capture on
API 34+, where the single-app choice exists:

```kotlin
projectionPermission.launch(
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        manager.createScreenCaptureIntent(
            MediaProjectionConfig.createConfigForDefaultDisplay()
        )
    } else {
        manager.createScreenCaptureIntent()
    }
)
```

- Still shows the system consent dialog every GO LIVE (no
  consent bypass; each start re-consents, so the fix applies
  from the next GO LIVE with no migration).
- No second pipeline, no token reuse, no hidden APIs, no
  accessibility use, no game-process interference.
- Pre-34 behaviour is byte-identical (entire screen is the only
  mode there).
- Transparency (no silent privacy change): the pre-consent
  status line and the capture explainer state plainly that the
  entire screen is captured and why (the stream survives game
  restarts; everything visible is streamed).
- Genuine revocation (status-bar-chip stop, screen lock on
  15 QPR1+, another session) still ends the stream honestly via
  the unchanged `onStop` → `stopBroadcast` path with
  "Screen capture permission ended".

Deliberately NOT done: holding RTMP open with a dead projection
(no frames exist; the encoder has no surface; the 20s stall rule
would stop it anyway), silently recreating consent (impossible
without user action), or adding a game-state machine (there is no
game input to model — the fix removes the coupling structurally
instead of tracking it).

## 7. Android API limitations (verified)

- Single-app sessions end when the captured app closes; the app
  receives the same `onStop()` as any other session end
  ([MediaProjection docs][1], [Callback reference][2], XDA
  field report [3](https://xdaforums.com/t/question-is-their-any-way-to-set-the-media-projection-permission-to-entire-screen-option-by-default-in-android-14-beta-3-1.4654921/)).
- `createScreenCaptureIntent()` without config offers the choice
  with single-app default on 14+
  ([SO][4](https://stackoverflow.com/questions/77925540/is-there-any-way-to-set-the-media-projection-permission-to-entire-screen-option),
  [PR evidence][5](https://github.com/januscaler/flutter-webrtc/pull/1)).
- Opt-out API is `createConfigForDefaultDisplay()` on API 34+
  ([medium API notes][6](https://rene-tsai.medium.com/notes-for-whats-new-in-android-14-1fbb73fd082e),
  [AOSP dialog code][7](https://android.googlesource.com/platform/frameworks/base.git/+/cd0649084237ff9f8e04738b9b43ad0457d7e6dd%5E!/)).
- No API reports which mode the user selected.
- After `onStop`, `createVirtualDisplay` fails — the session
  cannot be revived; only fresh user consent creates a new one.

[1]: https://developer.android.com/media/grow/media-projection
[2]: https://developer.android.com/reference/kotlin/android/media/projection/MediaProjection.Callback

## 8. State separation

The directive's state vocabulary maps onto existing models; no
new state system is added:

- STREAM_ACTIVE / STREAM_STOPPED: `display != null` +
  `streamingConfirmed` + published status (existing).
- CAPTURE_ACTIVE / CAPTURE_TEMPORARILY_UNAVAILABLE: projection
  valid + encoder fps/bitrate cadence (existing health monitor).
- PROJECTION_REVOKED: `onStop` → `stopBroadcast` (existing,
  still terminal — correctly so).
- STREAM_STOP_REQUESTED: explicit user stop only (existing).
- GAME_* states: intentionally UNMODELLED — the app holds no
  game handle, and after the fix no game event can reach any
  stop path. Game closure is not stream termination, enforced
  structurally (regression pins, §9) rather than by tracking.

## 9. Regression protection

- Structure pins (harness JVM tests): consent uses
  `createConfigForDefaultDisplay` on 34+; service has no task/
  game observers; projection `onStop` still routes to
  `stopBroadcast` with the ended message (genuine revocation
  stays terminal).
- Behavioural pins (existing, kept green): router stale/current/
  no-display projection-stop matrix; recovery-driver stop rules;
  streaming-isolation tests; resource-budget tests.
- New `StreamContinuityTest` maps each directive scenario
  (§7.1–13 of the directive) to its executable assertion or its
  structural absence pin — see the P0 commit.
