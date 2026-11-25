# Master Completion Directive — Completion Ledger

Branch: `arena/42b54d32-mobilegamingstreamer` (protected `arena/6bf9f13d-mobilegamingstreamer` untouched)
Starting HEAD for this run: `1578f93` (checkpoint `8bdca52` + phase ledger)
Code commit for this run: `ceefcc9`
Verdict: **IMPLEMENTATION INCOMPLETE.** Several items are partial, and some are not started.
The numbered Phase 0–6 roadmap is separate and is recorded in `docs/PHASE_COMPLETION_LEDGER.md`.

## Evidence levels

- **Source** — code exists and is wired into the real call path.
- **Unit** — pure Kotlin rule tested. Run locally on the JVM harness, and in CI.
- **Pin** — source-structure test that fails when the wiring is removed. Checked to fail on the pre-change source.
- **CI** — Development CI build and unit suites pass on the commit.
- **Emulator** — Emulator Smoke passes on the commit. An emulator is not a device.
- **Device / Receiver** — physical S25 Ultra or receiving endpoint evidence. **None exists.**

Local note: Gradle and the Android SDK cannot run in this sandbox (`services.gradle.org`,
`maven.google.com` are unreachable). Pure Kotlin tests ran with Kotlin 2.2.20 and JUnit stubs.
Android code was compiled only by CI. A local syntax check of the edited Android files reported
only unresolved Android and RootEncoder types, with no syntax or type errors in the edited lines.

## Directive completion ledger

| # | Item | Status | Source change | Tests | Commit | Evidence | Remaining |
|---|---|---|---|---|---|---|---|
| 1 | **Audio sequencing** | PARTIAL | Refusal names the failed leg (`AudioStartFailure`, `ProcessedMixAudioSource.failedLeg`). Shared encoder stops **before** transports are released (`DualOutputEngine.releaseInternal`). Late buffers and post-release faults dropped. | `AudioSequencingTest` (10 + pins) | `ceefcc9` | Unit, Pin, CI, Emulator | A/V sync between audio and each output's video timeline is **not proven**: the audio clock (`TimeUtils.getCurrentTimeMicro`) and video clock (`System.nanoTime`) are not shown to share a base. Device/Receiver required. Startup-order audit is source-level only. |
| 2 | **Dual-path I-frame interval** | COMPLETE (source) · device honour pending | Dual path hard-coded `KEY_I_FRAME_INTERVAL, 2`. Now `PipelineInput.iframeSeconds` carries the workspace value per output; `OutputPipeline` coerces to 1–4 s and configures its own encoder. Service reads `EXTRA_IFRAME_SECONDS` on the dual path too. Each pipeline holds its own copy, so no output overwrites another. | `IframeIntervalPerOutputTest` (7: 5 run locally, 2 need Android-linked types and run in CI only); `EncoderConfigTest` | `ceefcc9` | Unit, Pin, CI, Emulator | Whether the hardware encoder **honours** the requested interval is not proven (the code logs the configured value only). Device required. The diagnostic `H264SurfaceEncoder` still uses 2 s; it is not a destination encoder. |
| 3 | **Single-owner mutual exclusion** | PARTIAL → substantially complete (source) | `CaptureOwnerGate` / `CaptureOwnership`: one holder, fresh ticket per claim, release only by the current ticket, explicit refusal. Broadcast (dual and shared) claims after projection setup. Diagnostic claims before its `VirtualDisplay`. Duplicate START refused **before** any session state changes, and never stops a live stream. Claim released on `stopBroadcast`, terminal disconnect and `onDestroy`; deliberately kept through projection revocation so reauthorization cannot run unguarded. | `CaptureOwnershipTest` (11: 6 unit incl. 16-thread contention, 5 pins incl. disconnect release and duplicate-START guard) | `ceefcc9` | Unit, Pin, CI, Emulator | Dual-engine `VirtualDisplay` release is asynchronous (`releaseAsync`), so the claim is freed before that thread finishes. A new session needs a new projection, so this is not a shared-display conflict, but it is not proven on device. Stale-session protection for callbacks already exists via `callbackRouter` tokens and was not re-audited line by line. |
| 4 | **Hardware profiles** | PARTIAL | Not changed in this run. Existing: tri-state `CapabilityState`, `EncoderEvidenceReader`, `advertisedInstanceCeiling` null when any encoder unknown (`66416c1`, `3dd8395`). | `CapabilityHonestyTest`, `StreamingProfileSelectorTest`, `VideoCapabilityGateTest` (earlier) | (earlier) | Unit, CI | Not done in this run: requested-versus-selected display per destination; joint (concurrent) encoder capacity check is per-output only; sustained real-time performance is device-only; `AvcEncoderFacts` alignment and surface-input constraints not re-audited. |
| 5 | **Normal floating pill redesign** | PARTIAL | Earlier: seven-element pill, content-sized, compact stats priority (`7919cb1`, `daced0b`, `9f5696f`). | `FloatingCardStructureTest`, `OverlayPositionTest`, emulator width matrix (`20dd99d`) | (earlier) | Unit, Emulator | Not re-verified in this run against the exact approved design (not recoverable from the repo). Device layout, clipping on real screens and state-by-state behaviour (STARTING/LIVE/RECONNECTING/FAILED/STOPPED) are **not verified**. |
| 6 | **Expanded floating card redesign** | PARTIAL | Earlier: Clay metric tiles, Chat and Settings actions (`d76c114`). | Structure tests (earlier) | (earlier) | Unit, CI | Field-by-field verification against the Directive (audit §7.5) **not done in this run**. Stop confirmation and audio/mic action wiring not re-verified. |
| 7 | **All 12 screen redesigns** | MISSING | Earlier Claymorphism work on Stream, Output Layout and others (`7d0b7ff`), not a complete 12-screen pass. | — | — | — | **Not started in this run.** Approximately 12 screens need a consistent pass with Light and Dark themes, reachability and touch targets. Screen visual verification requires screenshots, which were not produced (UI Visual QA not run, per the authorization limits). |
| 8 | **Chat regression** | BLOCKED (spec) · not started | None. | — | — | — | The exact regression text is not in the repository or in this request. The directive describes it only as "recover from the Directive". Root cause cannot be identified without it. The chat recovery commits `481a7c8` and `eccf6c8` and the pill MESSAGES counter `13067e3` are the nearest history. Needs the original regression statement. |
| 9 | **Physical and receiver acceptance preparation** | PARTIAL | None in this run. `docs/PHASE6_MANUAL_DEVICE_TESTS.md` already covers single output, dual output, reversed assignment, independent failure, audio, stop, floating dashboard, refusals. | — | (earlier) | Doc only | The Priority 9 list (2560×1440@60 YouTube, 1080×1920@60 RTMP, A/V sync, I-frame interval, pill/card, chat, restart cleanup) is only partly covered. Receiver-side verification requirements are **not written**. **Device and receiver acceptance: none.** |

## Directive-level checks

| Check | Result |
|---|---|
| Development CI on `ceefcc9` | **success** — run `45675057537` |
| Android Emulator Smoke on `ceefcc9` | **success** — run `45675057521` |
| Local JVM suites (`AudioSequencingTest`, `IframeIntervalPerOutputTest`, `CaptureOwnershipTest`) | **26 / 0** on the new code |
| Mutation check (same suites on pre-change sources) | **13 failures** — the pins detect removed wiring |
| `./gradlew` local compile/test/assemble | Not runnable in this sandbox. CI is the compile evidence. |
| Protected branch `arena/6bf9f13d-mobilegamingstreamer` | Not modified. No force-push, merge, PR, tag or release. |
| `android-ui-screenshots.yml` / UI Visual QA | Not run (not authorized). |
| Pre-release / APK publish | Not performed. The directive forbids publishing while physical acceptance is unverified. |

## Known limitations carried forward

1. Priority 1 A/V sync and Priority 2 hardware honour are **device-only**. No claim is made beyond the source and unit evidence.
2. Priority 3 claim release for the dual engine is asynchronous. A stronger guarantee would need the release completion to free the claim.
3. Priority 4 joint encoder capacity is not checked: two individually supported encoders are not assumed to run together.
4. Priorities 5–7 (pill, card, 12 screens) need the approved design text and screen-level visual evidence. Neither is in this repository.
5. Priority 8 needs the original chat regression statement.

## Device / receiver acceptance (NOT VERIFIED — requires the user's S25 Ultra and receiver)

| Scenario | Evidence required | Status |
|---|---|---|
| Single-output startup and sustained streaming | Device log + receiver shows continuous stream for N minutes | NOT VERIFIED |
| Dual-output startup | Both outputs LIVE on device and both receivers | NOT VERIFIED |
| Landscape YouTube 2560×1440 @ 60 FPS | Receiver ingest stats show 2560×1440, ~60 fps | NOT VERIFIED |
| Portrait Custom RTMP 1080×1920 @ 60 FPS | Receiver ingest stats show 1080×1920, ~60 fps | NOT VERIFIED |
| Audio/video synchronisation | Measured offset at both receivers (clap test) | NOT VERIFIED |
| I-frame interval behaviour | Receiver keyframe spacing matches the workspace setting | NOT VERIFIED |
| Independent destination failure and recovery | Kill one endpoint; other stays LIVE; recovery reported | NOT VERIFIED |
| Floating pill and expanded card | Screen recordings of each state | NOT VERIFIED |
| Chat behaviour | Chat messages appear once, counters correct | NOT VERIFIED |
| Stop, restart and resource cleanup | No orphan VirtualDisplay/notification after stop | NOT VERIFIED |
