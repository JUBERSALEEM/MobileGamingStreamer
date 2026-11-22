# P0-C: Dual Capture Modes + BGMI Stream Continuity — Implementation Record

Status: IMPLEMENTED + automated gates green; physical-device validation PENDING.
Investigation: `docs/DUAL_CAPTURE_MODE_INVESTIGATION.md` (APIs, contracts,
library audit, limitations). This doc records what was built, why, and what
it proves. It supersedes the c1ab8c4 approach documented in
`docs/BGMI_STREAM_CONTINUITY_INVESTIGATION.md` (that doc is kept as history
with a supersession note; its root-cause analysis stands, its forced-default
fix does not).

## 1. Root cause (recap, still valid)

On Android 14+ the consent dialog offers single-app capture; picking the
game binds the projection session to it, and closing the game ends the
session (`onStop`). The old service mapped every `onStop()` to
`stopBroadcast()`, destroying the RTMP connection on every BGMI restart.

## 2. Why forcing entire-screen was rejected

c1ab8c4 constrained consent to `createConfigForDefaultDisplay()`. That
removed the user's choice to fix a lifecycle bug — wrong layer. Android
documents forced entire-screen as misuse (a dedicated override exists to
re-enable the single-app option against such apps), and single-app
capture is a legitimate streamer need (clean feed, no notification
leak). P0-C keeps both modes and fixes the lifecycle instead.

## 3. What was built

**Consent (both modes, honest).** New focused module
`capture/CaptureConsent.kt`: API 34+ uses
`createScreenCaptureIntent(createConfigForUserChoice())` (the explicit
user-choice dialog — Share One App / Share Entire Screen); pre-34 keeps
the legacy entire-display intent. The activity routes through the module;
pre-start copy names both modes and states the picker owns the choice.
The app never reads back which scope was picked (no platform API).

**State split.** Broadcast/socket state stays on the existing
`StreamPhase` + `StreamRecoveryDriver` (IDLE/STARTING≈CONNECTING/
LIVE/RECONNECTING/STOPPING/STOPPED; FAILED = terminal message + stop
transition — no second broadcast model). New pure
`capture/CaptureSessionPolicy.kt` owns `CapturePhase`
(NOT_STARTED/REQUESTING_PERMISSION/ACTIVE/TEMPORARILY_UNAVAILABLE/
REAUTHORIZATION_REQUIRED/RECOVERING) with total defensive transitions.
No PERMISSION_REVOKED state exists by design: Android reports no reason
code, so revocation and app closure share the interruption path.

**Interruption.** A current-session `onStop()` now calls
`interruptCapture()`: service callback unregistered, dead projection
handle stopped and dropped, phase → TEMPORARILY_UNAVAILABLE, honest
status published. Untouched: GenericStream, encoder, RTMP socket, audio
pipeline, `stopping`, session token, diagnostics session. The video
source is retained (the library releases it on the recovery swap; its
live scene config seeds the rebuild).

**Reauthorization.** New `ACTION_REAUTHORIZE_CAPTURE` (fresh consent
result) → `attachCapture()`: same-session callback registration (the
retained token is reused — never `beginSession`), source rebuild
mirroring the running kind (SceneSource keeps its live config incl.
in-place updates; ScreenSource rebuilds passthrough), then
`changeVideoSource` (encoder/socket untouched, library rollback on
failure), then — only for game-playback audio modes —
`changeAudioSource` best-effort (MIC-only audio never died, never swaps,
never gaps). Success → RECOVERING until the first post-attach frame
signal (bitrate or encoder-fps tick after the swap latch commits);
failure → only the just-built resources are released, phase retreats to
REAUTHORIZATION_REQUIRED, broadcast alive. A 25 s reauth bound retreats
a frame-silent RECOVERING the same way — it never stops anything.

**Denial.** `ACTION_CAPTURE_REAUTH_DENIED` → phase sticks at
REAUTHORIZATION_REQUIRED with the honest denied line; broadcast alive.

**Watchdog.** The 20 s stall rule is exempted while capture is not
ACTIVE (additive defaulted parameter — all pre-existing watchdog pins
pass untouched). RTMP failures follow the existing bounded retry/
exhaustion policy with no capture input (the old "never retry without a
live projection" gate was the coupling point and is removed — mandated
behavior change, see §6).

**Liveness honesty.** While interrupted, the broadcast still reports
live (the RTMP session IS up), but both periodic video-health lines
(bitrate LIVE, fps LIVE) are suppressed, so no false healthy-video
state can display. The capture phase rides every status broadcast
(`EXTRA_STATUS_CAPTURE_STATE`) and prefs (recreation-safe); the UI
shows the interruption banner + explicit RECONNECT CAPTURE action
(disabled while an attach is in flight). The floating bubble mirrors
the status line and keeps its working Stop.

**Explicit Stop / RTMP failure / destroy.** Unchanged in authority:
`stopBroadcast()` still releases everything (plus capture reset +
reauth-bound cancel); RTMP exhaustion still stops by policy; `onDestroy`
still tears down and publishes terminal. Interruption only ever
retreats the capture phase.

## 4. RTMP continuity proof (structural + behavioral)

- Exactly one `callbackRouter.beginSession()` exists (start head);
  the attach body contains no `beginSession()`, `stopSelf`,
  `diagnostics.startSession`, or `.release()` (pinned).
- Exactly two `getMediaProjection(` acquisitions: start + attach.
- The diagnostics token is assigned once (start); the interruption and
  recovery events record into the same session.
- `changeVideoSource`/`changeAudioSource` are the only swap seams;
  both keep encoder and socket alive by library contract (audited at
  RootEncoder tag 2.8.1).
- Old-source `stop()` after session death is crash-safe for both kinds:
  library `ScreenSource.stop()` releases idempotently; app
  `SceneSource.stop()` runs exception-isolated teardown from any state.
- Mic continuity: the library read loop logs dead-record errors without
  stopping, and the app mixer never blocks the mic on the game leg —
  microphone audio flows through the interruption in every mode except
  GAME-only (whose sole leg is playback-bound; documented limitation).

## 5. Test coverage (all green, both harnesses)

- New `CaptureSessionPolicyTest` (23 tests): every transition incl.
  illegal-source no-ops, full interrupt→reauth→resume cycles,
  deny-retry, repeated fail-retry, banner predicate, copy honesty,
  reauth bound.
- Rewritten `StreamContinuityTest` (20 tests): user-choice consent,
  no-observer, gap/stall bounds, capture-gated stall exemption,
  teardown-site count, explicit-stop completeness, revocation→interrupt
  (both callbacks, no stopBroadcast nearby), capture-independent RTMP
  policy, destroy safety, reauth-to-surviving-session, library-seam
  swaps, failure retention, denial stickiness, reauth delivery,
  live-without-healthy-video, phase publishing, honest UI, game-vocab
  backstop.
- Negative controls: consent revert, revocation revert, and exemption
  removal each tripped exactly its pin; files restored byte-identical.
- Pre-existing suites: all pass; mechanical `hasProjection` arg removal
  (30 sites, always the non-triggering `true`) plus two documented
  updates below. Net: 927 → 959 (+32, zero weakened).

## 6. Pre-existing tests changed (mandated, documented)

1. `StreamConnectionPolicyTest.projectionLossStopsWithoutRetry` →
   `socketFailureSchedulesWithoutCaptureGate`: the directive requires
   socket recovery independent of capture; the old pin encoded the
   removed coupling. Replaced with a same-strength pin on the new
   behavior (failure schedules bounded retry).
2. `StreamContinuityTest.consentConstrainedToEntireScreenOnApi34` →
   `consentOffersUserChoiceOnApi34`, `genuineRevocationStillStops` →
   `revocationInterruptsWithoutStoppingBroadcast`: the directive
   explicitly reverses both behaviors; pins now assert the required
   replacement behavior.
3. `StreamingLifecycleStructureTest` scene-delivery pins: behavior-
   preserving extraction of the shared `buildVideoSource` helper moved
   two verbatim strings; the H5/H2 contract is re-pinned through the
   helper at equal strength.
4. `StudioStatusTest` terminal set: the removed projection-ended line
   replaced by the three capture-policy lines with verified
   classifications; recovering line added to the non-terminal set.

## 7. Limitations (carried from the investigation)

Same six as `DUAL_CAPTURE_MODE_INVESTIGATION.md` §8, most notably: no
silent recovery exists (every reauth needs fresh user consent — the
stream waits with audio continuing); GAME-only mode loses all audio
while interrupted; close-vs-revoke is indistinguishable; device
behavior of frozen-frame rendering varies. None of these is an app
defect; all are platform constraints handled honestly.

## 8. Device-test checklist (PENDING — needs explicit after-7PM permission)

1. Share One App → BGMI → GO LIVE → swipe BGMI away → banner shows,
   audio continues → reopen BGMI → Reconnect → approve → video resumes,
   same RTMP session (server-side single connection).
2. Same flow with Share Entire Screen (control: no interruption).
3. Deny reauth → denied line, stream stays live → Reconnect again →
   approve → resumes.
4. Explicit Stop during interruption → everything released.
5. Airplane-toggle during interruption → bounded socket retry, then
   honest exhaustion stop.
6. Scene-source session recovery keeps overlays; GAME-mode session
   loses then regains game audio; MIC-mode session never gaps mic.
