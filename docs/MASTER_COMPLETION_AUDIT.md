# Master Completion Audit (historical snapshot)

> **Historical record:** this audit was performed on an earlier branch at
> starting HEAD `43cd011`. Its baseline, gaps, and verdict are not current
> release status. See the current-candidate evidence in
> [`PHASE10_ANDROID_INTEGRATION.md`](PHASE10_ANDROID_INTEGRATION.md) and the
> **Current release verification** addendum in
> [`PHASE_COMPLETION_LEDGER.md`](PHASE_COMPLETION_LEDGER.md). Historical notes
> below are retained for provenance and must not be read as current claims.

Historical branch: `arena/42b54d32-mobilegamingstreamer` (protected `arena/6bf9f13d-mobilegamingstreamer` untouched).
Scope at that time: source audit against the master completion directive, plus the real-time
delivery and capture-ownership corrections made in that pass.

## 0. Baseline (verified at the start of this pass)

| Item | Value |
|---|---|
| Starting HEAD | `43cd011` (remote HEAD identical, clean tree) |
| Previous pre-release tag | `v0.5.27-release.602` → `25b65c7` |
| Previous release | GitHub pre-release, asset `MobileGamingStreamer-0.5.27-release.apk` (58,622,738 bytes). Preserved, not modified. |
| Publish workflow | `.github/workflows/android-prerelease-publish.yml` |
| Latest successful CI on `43cd011` | Development CI `45657006787` (success), Emulator Smoke `45657006640` (success) |
| Commits after `25b65c7` before this pass | 8 (`51c9b39`, `a20fc8f`, `7919cb1`, `66c2117`, `6c4d72e`, `66416c1`, `3dd8395`, `43cd011`) |
| Earlier CI failures fixed | `3dd8395` (`maxSupportedInstances` on `VideoCapabilities`, API error), `43cd011` (`setStreamingMode` JVM clash) |

The previous release APK was built from `25b65c7`. It contains the
faster-than-realtime defects described in §2.1 and must not be treated as the
current implementation.

## 1. Environment and verification limits

| Tool | Available | Consequence |
|---|---|---|
| Gradle / Android SDK / Compose | No. `services.gradle.org`, `dl.google.com`, `maven.google.com` and Maven Central fail the TLS handshake from the sandbox. | Gradle tasks cannot run locally. CI is the only build signal. |
| Kotlin 2.2.20 compiler (npm) and JDK 25 (pip `jdk4py`) | Yes | Pure, Android-free Kotlin compiles and runs locally with minimal JUnit 4 stubs. |
| RootEncoder 2.8.1 source (codeload) | Yes | Library behaviour was read from source, not assumed. |
| Device / receiver | No | No physical or receiver-side evidence exists from this environment. |

Local test results in this pass use the stubs for `org.junit`. They are
not the real JUnit runner. CI runs the real suites.

## 2. Status legend

- **COMPLETE**: implemented in source and covered by a test. Still not proof of device or receiver behaviour.
- **PARTIAL**: part of the requirement exists; a named gap remains.
- **MISSING**: no source found.
- **INCORRECT**: source exists and contradicts the requirement.
- **BLOCKED**: cannot be verified or completed from this environment.

## 3. Findings and corrections in this pass

### 3.1 Real-time delivery (commit `cd307bf`)

Two independent causes of "encoder is sending data faster than realtime", both
confirmed by reading the code:

1. **Unpaced presentation.** `DualOutputEngine.renderLoop` presented every
   latched capture frame to every output. A 120 Hz panel therefore fed a
   60 FPS output at twice its frame rate and its bitrate.
   *Fix:* `capture/OutputFramePacing.kt`. Each output is presented at its own
   configured FPS, with a minimum gap of 4/5 of the period to absorb jitter.
   The 10 FPS repeat floor for static screens is kept.
2. **Unbounded backlog flushed in bursts.** RootEncoder 2.8.1
   `BaseSender` writes frames as fast as the socket accepts, with no pacing.
   Its `StreamBlockingQueue(400)` tail-drops at 400 items. After a stall, the
   backlog flushes in a burst.
   *Fix:* `capture/VideoBacklogPolicy.kt`. Video is withheld above a
   one-second high-water mark, a keyframe is requested, and sending resumes
   only at a keyframe below the low-water mark. Audio is never dropped. The
   library queue is resized to two seconds of media (`OutputPipeline.connect`).

**Residual limitation:** after a stall, up to about one second of
already-captured media can still flush at socket speed. Removing that
completely requires an app-side real-time release queue. It is not yet
implemented and is listed in §7.

Tests: `OutputFramePacingTest` (10), `VideoBacklogPolicyTest` (8, including a
4-second stall simulation), `FramePacingTest` (7, existing). Mutation check:
restoring the always-present rule fails 4 pacing tests.

### 3.2 Capture ownership (commit `bd196a1`)

`ScreenCaptureService` is the Diagnostics "H.264 capture test". It requests its
own `MediaProjection` and creates its own `VirtualDisplay`. START TEST was
disabled only while `broadcastActive`, not while `broadcastStarting`. A consent
prompt requested earlier could also start the test after a broadcast began.
*Fix:* both entry points refuse while a broadcast is active or starting, and
the consent-result branch checks again before starting the service.
Pinned by `RealtimeAndCaptureOwnershipStructureTest` (6 source-tree tests).

## 4. Requirement matrix

| # | Requirement | Status | Source | Evidence | Limitation / required correction |
|---|---|---|---|---|---|
| 2.1 | Single MediaProjection / capture owner | PARTIAL | `DualOutputEngine.createVirtualDisplay` (dual path); `RtmpBroadcastService` → RootEncoder `ScreenSource` / `scene/SceneSource.kt:166` (single path); `ScreenCaptureService` (diagnostic) | Structure pins for the diagnostic guard | Three `VirtualDisplay` creation sites. Mutual exclusion of the dual and single paths per session is not proven by a test. Correction: one owner object plus a test. |
| 2.2 | Shared capture fan-out, per-output GL transform | PARTIAL | `DualOutputEngine.drawPipeline`, `OutputTransform.kt` | Transform geometry tests exist from earlier phases | Device output not verified. |
| 2.3 | Frame timestamps and monotonic time base | COMPLETE (source) | `FramePacing.nextPresentationNs`, `System.nanoTime` in `renderLoop`, `FramePacingTest` | `FramePacingTest` (7) | Device audio/video sync not verified. |
| 2.4 | Frame pacing per output | COMPLETE (source), device pending | `OutputFramePacing.kt`, `DualOutputEngine.renderLoop` | `OutputFramePacingTest` (10) | Receiver-side confirmation pending. |
| 2.5 | Encoder input/output and drain | PARTIAL | `OutputPipeline.kt` (`startEncoder`, `drain`) | Compile-checked by CI only | H.264 I-frame interval is hard-coded to 2 s in the dual path (`KEY_I_FRAME_INTERVAL, 2`). It does not follow the workspace I-frame setting. Correction required. |
| 2.6 | RTMP delivery and queue limits | COMPLETE (source), residual burst | `VideoBacklogPolicy.kt`, `OutputPipeline.connect` | `VideoBacklogPolicyTest` (8) | See §3.1 residual limitation. |
| 2.7 | Audio encode and routing | PARTIAL | `DualOutputEngine.startAudio` / `getAudioData` (one AAC encode fanned out to each output) | Earlier mic-preflight commit `25b65c7` | Per-source failure reporting (microphone vs game audio) not verified. Audio refusal teardown ordering not re-verified. |
| 2.8 | Destination routing and independent outputs | PARTIAL | `DestinationRouting.kt`, `DualOutputPlan.kt` | 17 routing tests (earlier phase) | Dual path's per-output independence is source-level only. |
| 2.9 | DualOutputEngine lifecycle and failure isolation | PARTIAL | `DualOutputEngine.kt` (`FailureReason`, `onPipelineFailed`, `stopPipeline`) | Structure tests | Typed failure per output exists. Stage-by-stage states (capture, encoder, connect, first frame, first packet, LIVE) are not all modelled. |
| 2.10 | PipelineLifecycle and RtmpBroadcastService | PARTIAL | `RtmpBroadcastService.kt` (3,926 lines), `PipelineLifecycle.kt` | Lifecycle commit `6c4d72e` (CI passed) | Not re-audited line by line in this pass. Async-teardown race remains a documented risk. |
| 2.11 | ScreenCaptureService / diagnostic capture | PARTIAL | `ScreenCaptureService.kt`, `MainActivity.kt` | §3.2 | Diagnostic capture is still a second owner when no broadcast runs. Acceptable only with the guard. |
| 2.12 | H.264 diagnostics | PARTIAL | `H264SurfaceEncoder.kt`, `DiagnosticsPage.kt` | Earlier tests | Not verified on device. |
| 3.1 | Single-output 2K60 preserved | PARTIAL | `StreamingProfileSelector.kt` (`ALL_RUNGS`, rung ladder) | `StreamingProfileSelectorTest` (58 across selector and honesty) | Requires device verification on the S25 Ultra. |
| 3.2 | AUTO / HIGH QUALITY / PERFORMANCE / CUSTOM modes | PARTIAL | `StreamingProfileSelector.kt` (`StreamingMode`), `BitratePolicy.kt` | Selector tests | Mode selection UI and requested-vs-selected display not fully verified. |
| 3.3 | HIGH QUALITY uses range maximum; explicit in-range value kept | COMPLETE (selector) | `StreamingProfileSelector.bitrateKbps` | `highQualityUsesTheRungMaximumBitrate` and related tests | Bitrate passed into `OutputPipeline` from the selected profile not re-verified end to end. |
| 3.4 | Concurrent encoder capacity; UNKNOWN when missing | COMPLETE (source) | `EncoderEvidenceReader.kt` (`maxSupportedInstances` on `CodecCapabilities`, API 23, positive values only), `advertisedInstanceCeiling` returns null when any encoder is unknown | `CapabilityHonestyTest` | Android API calls are verified only by CI compile, not on device. |
| 3.5 | Never silent downgrade; explanations | PARTIAL | `StreamingProfileSelector` (`blocked`, `describe`) | Selector tests | Pre-flight result display per destination not fully verified. |
| 4.x | Floating pill: 7 elements, one row, no hidden metrics | PARTIAL | `FloatingControlService.kt`, `overlay/*` (step 1 commit `7919cb1`) | Emulator width matrix from earlier commits | Device verification pending. |
| 4.y | Expanded floating card: fields and actions | PARTIAL | `FloatingControlService.kt` | Not re-verified field by field in this pass | Requires review against §5.3 of the directive. |
| 4.z | Floating STARTING / CONNECTING lifecycle | PARTIAL | `DirectLiveConfirmation.kt`, `RtmpBroadcastService` (`6c4d72e`) | `DirectLiveConfirmationTest` (5) | Device verification pending. |
| 5 | Redesign of 12 screens | MISSING | `studio/*`, `*Page.kt` | None | Theme tokens exist. Screen-level redesign not done. |
| 5.theme | Light / Dark / System appearance | PARTIAL | `ThemePrefs.kt`, `ThemeMode` | Existing | Functional. Deliberate Light and Dark design not verified. |
| 6 | Chat recovery (liveChatNotFound, bounded retries, binding) | PARTIAL | `chat/YouTubeChatApi.kt`, `chat/ChatRecoveryPolicy.kt` (commits `481a7c8`, `eccf6c8`) | Earlier tests | Not re-audited in this pass. Twitch regression not re-verified. |
| 7 | Pre-flight and first-run guidance | PARTIAL | `destinations/DestinationReadiness.kt`, mic preflight `25b65c7` | Readiness tests (earlier) | First-run guidance text not verified. |
| 8 | Test traceability matrix | PARTIAL | This document (§4) | — | Only the rows above have traceability. Other directive areas are not yet covered. |
| 9 | Local build verification | BLOCKED | — | CI only | Gradle unavailable in sandbox. |
| 10 | Physical S25 Ultra acceptance | BLOCKED | — | None | Requires the user to install the APK and test. |
| 11 | New pre-release with direct APK | MISSING | — | — | Not created. Final CI must pass on the exact final commit, and the implementation is not complete (see §6). |

## 5. Known incorrect or misleading items

- The dual-output H.264 I-frame interval is hard-coded to 2 s (`OutputPipeline`). It ignores the workspace setting. Incorrect against the requirement that settings are honoured.
- The Diagnostics capture test was able to start a second `VirtualDisplay` beside a live broadcast. Fixed in `bd196a1`.
- The previous release `v0.5.27-release.602` was built before the pacing fix. It is stale.
- `DualRtmpStreamClient.kt` wraps two RootEncoder clients. Its use on the current paths has not been confirmed. Dead-path removal requires proof of non-use first.

## 6. Verdict

**IMPLEMENTATION INCOMPLETE.**

The directive's mandatory scope is not finished. Phases 3 (hardware profile UI and
modes), 4 (floating card verification), 5 (twelve-screen redesign), 7 (first-run
guidance), and the traceability matrix remain partial or missing. Physical
acceptance is blocked on the user's device. No new release is published, because a
pre-release for an incomplete implementation would mislead testers.

## 7. Outstanding work

1. App-side real-time release queue so that a stall never flushes more than real-time media.
2. Single capture-owner object with a test for dual-versus-single mutual exclusion.
3. Dual-path I-frame interval follows the workspace setting.
4. Per-source audio failure reporting (microphone vs game audio) and audio refusal teardown ordering.
5. Expanded floating card field-by-field verification against §5.3.
6. Twelve-screen Claymorphism redesign (Stream, Scenes, Scene Designer, Audio, Settings, Accounts, Output Layout, Broadcast Manager, Appearance, Advanced, Diagnostics, expanded dashboard).
7. First-run guidance and pre-flight result presentation per destination.
8. Chat regression audit (§6 of the directive) with evidence.
9. Physical acceptance on Samsung Galaxy S25 Ultra by the user, using a phone-installable APK and phone-only steps.
