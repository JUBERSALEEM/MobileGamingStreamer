# P0-D — Reauthorization isolation: the RTMP broadcast survives capture restart

## Problem

When Android revokes the screen-capture session mid-broadcast (user taps
"Stop sharing" on the system dialog, switches the shared app, or the OS kills
the projection), `RtmpBroadcastService` interrupts video, keeps the RTMP
socket/encoder/audio alive, and offers reauthorization ("Fix sharing" banner →
consent activity → `attachCapture()`).

The attach sequence, both projection-death callbacks, and the status-notification
publish were **not** total: an unexpected throw — including an `Error` from
device-specific framework or library behaviour — at any of these points would
crash the process, killing the live RTMP broadcast the whole path exists to
protect:

- `attachCapture()`: `getMediaProjection`, `buildVideoSource`,
  `registerCallback`, `changeVideoSource`, `buildAudioSource` /
  `changeAudioSource` each had narrow `catch (Exception)` funnels or none;
  `buildVideoSource` (encoder + surface construction) had no isolation at
  all, and an `Error` anywhere bypassed every handler.
- Both `MediaProjection.Callback.onStop` sites (initial start and reauth
  attach): `callbackRouter.onProjectionStop` → `interruptCapture()` runs on
  the service handler — an unexpected throw there killed the process too.
- `update()`: every interruption/attach/denial/timeout line publishes
  through it, and `notifications.notify` (a Binder call that can fault under
  memory pressure or a dead system service) was unguarded.

## Fix (P0-D)

The reauthorization path is now Throwable-total. Success paths are unchanged:
the same RTMP session, encoder, and audio pipeline survive interruption and
reauthorization on both capture modes.

1. **`attachCapture()` is total.** Tracked `builtProjection` / `builtVideo` /
   `builtCallback` locals are assigned at the commit point that creates each
   just-built resource; an outer `catch (Throwable)` funnels every throw —
   including `Error`s — through `failAttach(tracked...)`, which releases
   ONLY the just-built resources (callback unregister, projection stop,
   video release), retreats the phase to `REAUTHORIZATION_REQUIRED`, and
   leaves the previous sources and the live broadcast untouched. A nested
   last-resort net around the `failAttach` call itself guarantees an attach
   can never crash the broadcast.
2. **Both `onStop` sites are crash-isolated.** The start and attach
   projection callbacks wrap routing + `interruptCapture()` in
   `catch (Throwable)` that logs `capture stop handling failed; broadcast
   retained` — capture-death handling degrades to a log line.
3. **Status publishing survives notification faults.** `update()` wraps
   `notifications.notify` in `catch (Exception)` logging `status
   notification update failed`, so every path that publishes state
   (interruption, attach, denial, timeout) degrades instead of throwing.

Supporting invariants (already present, now pinned by tests): `failAttach`
touches no live state (no `stopBroadcast`/`stopSelf`/`beginSession`, no
display release); `interruptCapture` releases capture resources only; the
25 s reauth timeout retreats the phase without stopping anything; both
capture modes share the single `CaptureConsent.consentIntent` site; the
consent result is passed through, never read back for scope (Android
exposes no mode-query API); service destruction during an interruption
still invalidates routing, resets the capture phase, releases the session,
and publishes the terminal state.

## Regression tests

`app/src/test/java/.../capture/StreamReauthIsolationTest.kt` (12 tests):

- `tortureWalkAcrossEpisodesStaysCoherent` — policy walk across three
  failure episodes (attach-throw retreat, consent denial, re-interruption
  mid-recovery) lands on the honest phase at every step and ends ACTIVE.
- `routerRoutesBothProjectionCallbacksOnRetainedToken` — start and attach
  callbacks share the retained token (no `beginSession` between); a stale
  token or a missing display routes nowhere.
- `attachSequenceIsThrowableTotal` — outer `Throwable` boundary, loud
  log line, `failAttach` funnel, last-resort net.
- `attachTracksJustBuiltResourcesForCleanup` — each just-built resource
  is tracked at its commit point and passed to the boundary cleanup.
- `failAttachReleasesOnlyJustBuiltResourcesTotal` — cleanup touches only
  just-built resources; no stop, no session teardown, no new session.
- `projectionStopCallbacksAreCrashIsolated` — exactly two crash-isolation
  sites (start + attach).
- `statusPublishIsolatesNotificationFaults` — notify guarded, failures loud.
- `interruptReleasesCaptureOnlyTotal` — interruption releases capture
  resources only; no stop, no session teardown, no source release.
- `reauthTimeoutRetreatsNeverStops` — the 25 s bound retreats the phase
  and never stops the broadcast, service, or session.
- `consentResultModeIsNeverReadBack` — the consent result passes
  through; no scope read-back exists.
- `bothModesShareOneConsentSite` — One-App and Entire-Screen share the
  single consent site for start and every reauthorization.
- `serviceDestructionDuringInterruptionResetsCapture` — destruction
  during interruption resets routing/phase/session and publishes
  terminally.

## Verification

- JVM harness: **989/989** (977 baseline + 12 new), no existing test
  weakened. Negative control: with the fix reverted, exactly the 4
  fix-pinning tests fail — the tests track the fix, not the file.
- Static gates: duplicate-import scan 0/142; release-readiness audit pass.
- Still required (cannot run in this sandbox): Gradle compile,
  `:app:testDebugUnitTest`, lint, release APK build, emulator
  install/launch/lifecycle, and the on-device RTMP regression matrix
  (see `docs/MANUAL_BUILD_AND_INSTALL.md` and the Phase 6 checklist).

## Boundaries

What these tests do NOT prove (needs a device): that `changeVideoSource`
actually swaps the live feed on hardware, that the consent activity
returns a usable session, that frames resume after attach, and that the
broadcast survives a system-initiated process kill (that path is OS-owned
and out of scope for P0-D).
