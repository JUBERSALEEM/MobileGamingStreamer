# Floating audio controls follow-up

## Scope and findings

User reported frame acquisition stopping when opening floating custom-sound options. The existing floating Setup shortcut opened `AudioStudioActivity` as a new task. That can move the game out of the foreground, especially relevant to app-only capture; it is a plausible trigger, **not a reproduced/proven physical-device root cause**. The expanded window also removed `FLAG_NOT_FOCUSABLE` on every tab.

Repository search found Audio Studio processing/presets, not an imported-clip soundboard. This change exposes those existing effects; it does not invent or claim imported-sound playback support.

## Implementation

Runtime source: `b32b214b01c7c7c985fe33016cf5ce469360acfc`.

- Floating tabs: STREAM / CHAT / AUDIO / SETUP. AUDIO contains speaker/stream/mic routing switches plus inline microphone presets, game presets, processing switches, noise blend, gains, bass, clarity, dynamics and master peak ceiling.
- Removed the floating Audio Studio Activity shortcut. The separate Activity remains available elsewhere in the app.
- Effect edits use the existing validated immutable `AudioStudioStore` snapshot consumed by PCM processing. The editor has no Activity navigation, service command, audio-source creation, projection or encoder ownership.
- Presets modify only their own effect fields; unrelated gains/effects remain intact. Reset resets live effects but preserves `voiceFocus`, which is session-owned native input configuration.
- All tabs except CHAT retain `FLAG_NOT_FOCUSABLE`. CHAT retains keyboard support. In merged layout, select CHAT when typing, AUDIO for non-focusable audio adjustments.
- No new timer/poll/thread; refresh on tab selection reflects edits from other UI. No capture lifecycle, consent, destination, quality, DSP algorithm or thermal-policy changes.
- Native noise suppression ownership is not reconfigured mid-session; controls disclose that native NS may own the session. Unsupported playback capture remains unsupported.

## Validation and limitations

- Local audio source contracts: **16 passed**, zero failures (`python -B -m unittest discover -s scripts -p 'test_*audio*.py'`). These are source contracts, not Android execution.
- Broad Python discovery: **123 passed / 1 failed** (124 tests). The failure is the pre-existing literal source assertion in `test_youtube_ingest_reservation.ReservationWiring.test_no_synthetic_precapture_video`, expecting `CaptureFrameGate.timedOut(` after the prior repair replaced it with `freshness.timedOut(...)`. Confirmed the old literal is absent at baseline `dadf77f` and `DualOutputEngine.kt` is byte-unchanged by this patch. This assertion was not removed/weakened; broad discovery is **not** reported green. The discovery also ran the focused JVM performance harness: **110 passed / 0 failed**.
- Existing baseline `dadf77f` fails the new inline-tab surface assertion: one assertion failure, zero test errors. The new surface passes. Initial incomplete temporary-fixture attempts were discarded; they are not counted as regression evidence.
- Expanded the real overlay rendering test from three to four tabs, checking exactly three hidden sections and correct focus flags for each tab. Added real View/Robolectric tests for presets, independent field preservation, switches/reset, unchanged native route, no Activity/service navigation, external edit refresh and ignoring programmatic slider updates.
- Exact-source Android build, full tests/lint and emulator verification: **SUCCESS**, workflow https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47159102107 . App **2785**, scene-engine **231**, RTMP **67** tests: zero failures/errors/skips. This includes the two new Android View tests and expanded four-tab rendering test. Chat repeats: **80 tests across 20 iterations**, zero failures/skips. Build/lint and package/signature verification passed. Emulator installation/launch passed; native instrumentation **7 passed / 0 failed / 3 hardware-capacity skips**. Skips are not passes or phone hardware support proof. An unnecessary duplicate dispatch was canceled, not counted as a failure or pass.
- Source evidence: `evidence/floating-audio/android-annotations.json` and `emulator-annotations.json`, retrieved from the exact workflow check-run annotations. Full verification artifacts remain in that workflow. Direct log retrieval from runner blob storage was unavailable in the sandbox; no inferred log results were substituted.

## Exact installable candidate

[Download candidate artifact](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47159102107/artifacts/15752652565)

Extract `candidate-evidence/MobileGamingStreamer-0.5.77-debug-b32b214b01c7-debug.apk` (not the androidTest APK). Version **0.5.77-debug**, package `com.jubersaleem.mobilegamingstreamer.debug`.

- APK SHA256: `a539d2aa39f961d702640e88e93643105bc1236e5906cda836c7beb80459ee07`
- Unchanged v2 signing certificate SHA256: `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b`
- Same-signed debug update; no uninstall/data clearing is requested. Prior preview/thermal APK does not contain this change.

## Physical acceptance remains pending
- Actual game focus, uninterrupted acquisition, receiver video/audio and live slider operation on the user's phone remain **pending physical evidence**. No claim that every game continues rendering while an overlay is touched, or that this proves the original frame-stop cause.

Phone acceptance: keep a moving scene streaming; open floating AUDIO, switch microphone/game presets and adjust gains; confirm game stays foreground, receiver video continues and intended stream audio changes without consent prompt, new session or destination reconnect. Use CHAT explicitly for typing. Record redacted pipeline diagnostics if acquisition still stops. No PC/ADB burden is assumed.
