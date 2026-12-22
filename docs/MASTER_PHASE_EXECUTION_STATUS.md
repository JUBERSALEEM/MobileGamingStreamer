# Master Phase Execution Status (historical Phase 0–6 record)

This file preserves the original Phase 0–6 execution history; its branch name,
commit references, and CI run IDs below are historical, not the active branch's
current status. The current candidate's hosted Android build/package evidence
and open physical-device/receiver gates are recorded in
[`PHASE10_ANDROID_INTEGRATION.md`](PHASE10_ANDROID_INTEGRATION.md) and the
**Current release verification** addendum in
[`PHASE_COMPLETION_LEDGER.md`](PHASE_COMPLETION_LEDGER.md). Phase 07–09 plans
and results remain in their phase-specific documents.

Original branch for the historical record: `arena/6bf9f13d-mobilegamingstreamer`.
Current work branch: `arena/5d8f3871-mobilegamingstreamer`.
Labels used: **CODE VERIFIED · UNIT TESTED · INTEGRATION TESTED · CI
VERIFIED · EMULATOR VERIFIED · PHYSICAL DEVICE VERIFIED · NOT VERIFIED ·
BLOCKED**. Emulator evidence is never physical-device or receiver evidence.

---

## Phase summary

| Phase | Scope | Status | Commit | CI | Emulator |
|---|---|---|---|---|---|
| 0 | Destination model, profiles, plan | CODE VERIFIED | `aa0bcff` | success | success |
| 1 | `OutputTransform` geometry core | CODE VERIFIED | `8f5dad4`…`084ad3e` | success | success |
| 2 | Independent dual-output engine | CODE VERIFIED, not wired at the time | `25ab82e` | `45464625494` | `45464625799` |
| 3 | Assignment, endpoints, service integration | CODE VERIFIED, integrated | `acdfe88` | `45468795830` | `45468795702` |
| 4 | Settings, platform management, dashboard | CODE VERIFIED · INTEGRATION TESTED (emulator) | `84cdd5d` | success `45488434053` | success `45488434041` |
| 5 | Regression and reliability | CODE VERIFIED | `eadb0fa` | success `45531515668` | success `45531515689` |
| 6 | Device acceptance and release readiness | AUTOMATED CHECKS COMPLETE · DEVICE NOT VERIFIED | `7ed54c7` | success `45534138152` | success `45534138155` |

---

## Phase 3 — destination assignment and integration

### Implemented
- `capture/DestinationRouting.kt` — binds each destination to its
  endpoint and route, decides shared-encoder vs independent pipeline,
  and reports degradation instead of silently dropping an output.
- `destinations/DestinationPlanCodec.kt` — plan `v2` carrying endpoint,
  route and framing per destination.
- `DualOutputEngine` now owns the session's single `VirtualDisplay`.
- `RtmpBroadcastService.startDualIfPlanned()` — the one integration
  seam; returns false for every not-applicable case so the proven path
  is untouched.
- `MainActivity` emits `v2` beside `v1` from identical inputs.

### Tests
- 32 new unit tests (17 routing, 15 codec).
- Full suite green: `Run unit tests` + `Verify unit tests executed`.

### CI evidence
- Development CI `45468795830` — success (unit tests, lint, release and
  debug APKs).
- Emulator `45468795702` — success (APKs built, app installed and
  launched, instrumented tests passed).

### Known limitations
- Independence is all-or-nothing by design (two capture owners cannot
  co-exist).
- Dual sessions do not participate in the shared path's re-authorization
  recovery; a revoked projection interrupts and releases the engine.
- Scenes/compositor remain on the shared path only.

### Outstanding device tests
Opening two hardware encoders, both `eglCreateWindowSurface` calls
succeeding, each server receiving its own resolution, sustained fps and
thermal behaviour, A/V sync.

---

## Standing honesty rules for this project

- A green build is not a working stream.
- Never claim independent outputs when one encode is fanned out.
- Never mark a physical-device test passed without device evidence.
- Never print a stream key, URL or credential in a log, report or commit.
- Never weaken a test to make CI pass; diagnose code vs test vs
  environment first.


---

## Phase 4 — progress

### Verified at `60ad9c3` (CI `45478848201`, emulator `45478848097`)

| Piece | What it does | Tests |
|---|---|---|
| `overlay/OverlayPosition` | one left/top geometry frame for the floating pill, with clamping, persistence and rotation recovery | 18 |
| `FloatingControlService` | all three windows moved to `TOP\|START`; drag, clamp and persistence share the core | — |
| `destinations/DestinationReadiness` | single tested truth for connected vs enabled vs selected | 21 |
| `product/MgsPillToggle` | iOS-style pill toggle; a disabled control cannot look armed | — |
| `product/DestinationSettingsPage` | platform list wired to real account state | — |
| `destinations/OrientationAssignment` | two independent lanes, either platform in either | 18 |

### Defects found in this phase

1. Every overlay window used a gravity that measures x from somewhere
   other than the left edge (`TOP|END`, `TOP|CENTER_HORIZONTAL`) while
   drag maths treated x as a left offset. That inverted horizontal
   dragging and made the right edge unreachable — the two reported bugs.
2. `OrientationAssignment` only checked within-lane agreement when both
   lanes were in use, so two platforms disagreeing inside one lane would
   have started and then looked wrong on air.
3. Nested `Readiness` subtypes were referenced unqualified from the
   enclosing object (Kotlin does not import them).
4. `describe()` was declared only on `Conflict` subtypes, not the base.
5. A test aliased an enum class to a `val`, which Kotlin forbids.

### Also verified at `379ec57` (CI `45483831270`, emulator `45483831274`)

- The dashboard now draws the **real launcher icon** (resolved through
  `PackageManager` so it follows the manifest, including a
  themed/adaptive icon) instead of a literal "M".
- The stream-preview thumbnail is gone. It never rendered a real frame on
  the overlay path, and it made a control surface look like a media
  widget.
- Controls have real minimum sizes and padding, per density, so STOP /
  CHAT / settings are readable and hittable.

### Wired at `47e44a9` (CI `45486381201`, emulator `45486381164`)

`SettingsPage` takes a `destinations` slot and the shell supplies real
state:

- the YouTube connection is `accountLinkStatus()` over `ChatBus` +
  `ChatManagerHolder`, the same pair the accounts page uses, so the two
  pages cannot disagree;
- the RTMP endpoint state comes from the stored destination plus the
  vault-backed key map (blank → MISSING, invalid URL → INVALID, no stored
  key → NO_KEY), so an unvalidated string is never treated as valid;
- toggles drive the existing `LiveSelection` actions, so Settings changes
  what the stream page reads;
- connect/disconnect/edit open the accounts hub instead of duplicating
  OAuth and key entry.

The emulator job built and installed the APK and passed the instrumented
suite, so the Compose changes are running code, not just compiling code.

### Orientation groups on the stream page (`84cdd5d`)

`StreamWorkspacePage` takes an `orientationLanes` slot; the shell supplies
an assignment derived from the destinations actually selected, so a
platform outside this broadcast cannot appear in a group. The card gets
the conflict text and `usesBothOrientations` from the same pure model GO
LIVE will use, so the warning shown and the refusal enforced are one
decision, not two.

### Phase 4 conclusion

Every Phase 4 requirement is implemented and on screen:

| Requirement | Where |
|---|---|
| YouTube connect / status / disconnect / enable | `DestinationSettingsSection` + accounts hub |
| RTMP enable / URL / secure key / validate / status | `DestinationSettingsSection`, key vault-backed |
| Facebook + Twitch "Coming soon", toggles disabled and OFF | `Readiness.ComingSoon`, pinned by tests |
| iOS-style pill toggles | `MgsPillToggle` |
| Platform icon on the left | `MgsPlatformRow` |
| No false connected or enabled states | `DestinationReadiness` (21 tests) |
| Never expose stream keys | `describeSafe()`, vault, tests asserting no key in text |
| Stream page shows only usable destinations | `gateSelection` + derived lanes |
| Two orientation patterns, either platform in either | `OrientationAssignment` (23 tests) |
| Selections drive the real pipeline | `toProfiles()` → `DestinationProfile` |
| Floating dashboard: real icon, no image control, readable, free drag, persisted, rotation-safe | `OverlayPosition` (18 tests) + `LiveDashboardView` |

**Still NOT VERIFIED:** every on-device behaviour (drag feel, dashboard
readability at real densities, rotation, and whether the orientations
actually arrive at two servers). Those need the S25 Ultra.


---

## Known flaky tests (not caused by this work, not modified)

Three chat tests have failed intermittently on this branch and passed on
rerun with no code change. All three are in the chat/auth area, which this
branch has never touched (verified by diffing every commit against the
files listed), and all three depend on timing or on the process-global
`ChatBus` singleton:

| Test | Nature |
|---|---|
| `YouTubeChannelConnectTest.disconnectSuppressesSilentRegrantUntilTheUserLinksAgain` | 5-second poll against a background worker |
| `ChatInteractiveCompletionTest.grantRevivesStoppedEnabledProvider` | shared `ChatBus` state across tests |
| `SceneStudioScreenshotTest` / `SceneStudioInteractionTest` (`classMethod`) | Robolectric screenshot harness; fails during class setup, so no assertion is reached |

Policy applied: these were **not** edited to go green. Each was diagnosed
first (no overlap with this branch's files), then re-run to confirm
flakiness. A genuine defect would have been fixed in the code; changing a
chat test to make an unrelated phase pass would destroy the signal it
provides for the area's real owners.


---

## Phase 5 — regression and reliability

### Defects found and fixed

**1. A failed dual start muted the fallback stream.** The audio source
belongs to the service and is shared with the RootEncoder fallback path,
but `startAudio()` runs before `start()` returns and `stopAudio()`
released the source unconditionally. So a failed dual start released the
source, the service fell back to the shared path, and the stream went out
with no audio and no error. Fixed with an explicit ownership rule
(`audioOwned`): the engine releases the source only if it started it.
Two related leaks closed at the same time — `prepareAudioEncoder` failing
after a successful `init()` left the audio input allocated, and a throw
between `encoder.start()` and `source.start()` leaked the encoder.
`start()` now also refuses a video-only dual session so the caller can
fall back.

**2. The dual engine teardown blocked the main looper.** `release()` joined
the render thread for up to 1.5 s and then issued EGL teardown, while both
of its callers (`stopBroadcast` and the failed-start fallback) run on
`Looper.getMainLooper()`. On a slow render-thread exit that is an ANR, and
`onDestroy` made it worse. Fixed by `releaseAsync()`, which stops the
engine synchronously and hands the blocking part to a background thread;
the blocking public method was **removed** so the ANR cannot be
reintroduced. A second, related bug: `recomputeDualAggregate()` could
repaint `LIVE · …` from a late `onAllPipelinesEnded` callback after the
user stopped the session, and now returns while `stopping`.

### New regression tests

| File | Proves |
|---|---|
| `EndToEndOrientationFlowTest` (16 assertions) | the orientation picked in the UI is the orientation the service decodes, through lanes → profiles → routing → plan v2 → decode |
| `PartialFailureReportingTest` (12 tests) | partial failure, reconnect and stop are reported honestly; a half-failed session never describes itself as simply live |

### Scenario coverage matrix

| Scenario | Where | Status |
|---|---|---|
| Single destination | `DualOutputPipelineTest`, `MultiOutputCompatibilityTest`, E2E flow | covered |
| YouTube only | `LiveOutputPlanTest`, E2E flow | covered |
| RTMP only | `LiveOutputPlanTest`, E2E flow | covered |
| YT landscape + RTMP portrait | `OrientationAssignmentTest`, E2E flow | covered |
| Reversed assignment | `OrientationAssignmentTest`, E2E flow | covered |
| Profile persistence | `DestinationProfilePersistenceTest` | covered |
| Endpoint validation | `DestinationReadinessTest`, `DestinationRoutingTest` | covered |
| Connect / disconnect | `AccountLinkStateTest`, `DestinationReadinessTest` | covered |
| Enable / disable | `DestinationReadinessTest` | covered |
| Audio / mic | `MicrophoneAudioSourcePolicyTest`, `MicrophoneAudioDspTest` | covered |
| A/V sync | single timestamp shared by both pipelines (Phase 2 design) | NOT VERIFIED on device |
| Independent failure / recovery | `PartialFailureReportingTest`, `DualOutputPipelineTest` | covered |
| Encoder lifecycle / cleanup | `PartialFailureReportingTest`, engine teardown | covered (device pending) |
| Dashboard drag / persistence / rotation | `OverlayPositionTest` | covered (feel pending) |
| Network interruption | `StreamTelemetryTest`, `StreamSessionDiagnosticsTest` | covered |
| Background / foreground | `StreamContinuityTest`, `StreamingLifecycleStructureTest` | covered |
| Backward compatibility | E2E flow (single destination is always SHARED) | covered |


---

# Phase 6 — release readiness

## What is verified

At `7ed54c7`, Development CI `45534138152` passed every gate that
matters for build integrity:

| Step | Result |
|---|---|
| Run unit tests | success |
| Verify unit tests executed | success |
| Run Android lint | success |
| Build Android release APK | success |
| Build Android debug APK | success |

Emulator `45534138155`: APK built, installed, launched, instrumented
tests passed.

Local source audits: `scripts/verify_release_readiness.py` passed;
`scripts/check_duplicate_imports.py` passed across 334 Kotlin files.

## What is NOT verified — and cannot be from here

**No physical device was available in this environment.** Per the
standing instruction, nothing below is recorded as passed.

| Check | Status |
|---|---|
| Two hardware encoders open and run together | NOT VERIFIED |
| Both `eglCreateWindowSurface` calls succeed | NOT VERIFIED |
| Each server receives its own resolution | NOT VERIFIED |
| A/V sync across two encoders over 30+ minutes | NOT VERIFIED |
| Thermal / frame-rate behaviour on the S25 Ultra | NOT VERIFIED |
| Overlay drag feel, readability at real densities | NOT VERIFIED |
| Encoder/EGL cleanup observed on device | NOT VERIFIED |

`docs/PHASE6_MANUAL_DEVICE_TESTS.md` contains the exact procedure, the
observed-result standard for each section, and a defect-reproduction
table mapping every problem reported against this build to the step that
checks it.

---

## Final completion report

1. **Phase 3 — destination assignment, endpoints, service integration.**
Complete. `DestinationRouting` binds each destination to its endpoint and
route; `DestinationPlanCodec` v2 carries endpoints across the process
boundary; `startDualIfPlanned()` starts the engine and owns the single
`VirtualDisplay`, and returns false for every not-applicable case so the
single-destination path is untouched. CI + emulator green.

2. **Phase 3 — one capture owner.** Complete. The engine creates the
session's only `VirtualDisplay`; for a dual session `display`
(RootEncoder) stays null for the whole session, so the two owners are
structurally exclusive rather than merely sequenced.

3. **Phase 3 — independence is all-or-nothing.** Deliberate, documented,
and driven by the fact that the two paths have different capture owners.
A device that cannot encode every distinct output degrades the whole
session and reports `Degradation.CapabilityFallback` rather than dropping
an output or lying about the resolution.

4. **Phase 4 — Settings, toggles, no false states.** Complete.
`DestinationReadiness` is the single tested truth for connected / enabled
/ selected; Facebook and Twitch are `ComingSoon` with toggles forced off
and inert; no reason string can contain a URL or key. Rendered in the
real Settings page, wired to `ChatBus`/`ChatManagerHolder` so it agrees
with the accounts page.

5. **Phase 4 — two orientation patterns driving the real pipeline.**
Complete. `OrientationAssignment` models two lanes, either platform in
either (both orders tested); moving a platform persists that destination's
real profile, which is what GO LIVE reads.

6. **Phase 4 — floating dashboard.** Complete at the code level: real
launcher icon, preview thumbnail removed, controls given real touch
targets, and drag/persistence/rotation built on one tested geometry core
with every window moved to `TOP|START` so the stored numbers are the
offsets. Feel and readability remain device checks.

7. **Phase 5 — regression and reliability.** Complete. Three genuine
defects were found and fixed (main-looper ANR on teardown; a failed dual
start releasing the shared audio source so the fallback stream went
silent; late callbacks repainting LIVE over a stopped session), plus two
audio-path leaks. 30 new tests cover the end-to-end orientation path and
partial-failure reporting.

8. **Tests were never weakened to pass.** Three failures were diagnosed as
pre-existing flakiness in chat and Robolectric-screenshot tests that this
branch never touched, and were recorded rather than edited. Every
legitimate failure was fixed in the code.

9. **Secret handling.** Plan v2 carries stream keys, so it is the one
payload that must never be logged: `describeSafe()` is the only log-safe
form on every type that could reach a log, `BoundOutput.toString()` is
overridden, and tests assert that no description in the routing, plan,
readiness, lane or lifecycle paths contains a URL or `key=`.

10. **Verification labels applied honestly.** CODE VERIFIED, UNIT TESTED,
INTEGRATION TESTED (emulator) and CI VERIFIED are claimed where they were
earned. PHYSICAL DEVICE VERIFIED is claimed nowhere. Every on-device
behaviour the directive lists is explicitly NOT VERIFIED, with the
procedure to close it written down.

11. **Outstanding work to finish this release.** The S25 Ultra run in
`docs/PHASE6_MANUAL_DEVICE_TESTS.md`, sections 1–9. In priority order:
section 2 (two different resolutions arriving at two servers) is the only
proof that Phase 3 works; section 4 (killing one output leaves the other
live) is the acceptance criterion most likely to hide a defect; section 5
guards the audio-ownership fix; section 7 closes the four dashboard
defects; section 9 is the regression list for everything reported.

---

## Current workstream addendum — Phase 02 RTMP transport hardening (2026-12-15)

This addendum is distinct from the historical Phase 2 dual-output engine row above. The current worktree is on `arena/5d8f3871-mobilegamingstreamer`; its pre-edit HEAD at validation was `0e1d9eee39cdac1c77503bd815e1e8191435c0a5`, with RTMP endpoint/authentication, direct/tunneled TLS, tunnel lifecycle, and JVM-harness corrections. The checkout is shallow, so local ancestry to the branch point named in the session note could not be verified. Local verification passed: RTMP manifest (69 exact + 7 adaptations), focused RTMP JVM assertions, capture contract suite (1,074 passed), audio DSP (55 passed), Python discovery (304 Python + 805 nested Kotlin tests), duplicate-import scan (978 Kotlin files, 0 duplicates), and whitespace check. Android build/CI, device, provider, and receiver proof remain NOT VERIFIED. See [`PHASE02_RTMP_TRANSPORT_HARDENING.md`](PHASE02_RTMP_TRANSPORT_HARDENING.md). Phase 03 has not been started.
