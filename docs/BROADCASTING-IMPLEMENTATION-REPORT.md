# Broadcasting implementation and verification report

## Candidate identity and decision

- Branch: `arena/335c0c6e-mobilegamingstreamer`.
- Original and final HEAD: `a051ead604224dd9ab011d28a726c04d57753033`.
- Candidate is the **uncommitted working tree**, including preserved inherited modifications and new files. HEAD alone does not identify its bytes. No commit or push was made. No candidate APK was generated; no candidate APK hash, signature, installation lineage or download can be supplied honestly.
- Audit was created before new implementation: `BROADCASTING-ENGINEERING-AUDIT.md`. That ledger contains classifications, source evidence, safety constraints and proving tests for B01–B15.
- **Not production-ready.** This is partial implementation with software-only verification, not completed broadcasting restoration.

| Acceptance gate | Result | Reason |
|---|---|---|
| A — Architecture integrity | PARTIAL | Existing Scene plan/provider semantics retained; GPU-native common foundation and EGL destination isolation not implemented. |
| B — Implementation | PARTIAL | Cache/scheduling/diagnostic corrections preserved; ownership/completion fixes implemented in source, Android integration unverified. |
| C — Software verification | PARTIAL | 117 Python and 171 focused JVM tests pass; narrow recorder API compile passes; no full Android/native test execution. |
| D — APK delivery | BLOCKED | No Android SDK/build tools/Gradle executable or wrapper; Google/Maven dependency access unavailable. Candidate cannot be remotely built without publishing dirty source, which is not authorized. |
| E — Physical acceptance | NOT TESTED | No device/receiver sessions, thermal, delivered FPS, A/V drift or soak evidence. |

## Architecture before and after

The active shared route remains consent → service-owned projection → VirtualDisplay/RGBA ImageReader → copied Bitmap → ProgrammeRenderer/Canvas Surface → library GL/encoder → RTMP sender → receiver. Independent outputs additionally compose output-sized bitmaps and upload them to a shared EGL rendering domain before independent codec/transport pipelines. Shared fan-out is not three independent profiles.

**Unchanged critical bottlenecks:** full-screen CPU materialization and changing-content composition/upload; serial shared-context encoder swaps can block siblings. No texture-lease/fence architecture or context-loss parity implementation was substituted. Doing that safely requires provider/SceneRenderPlan parity and native testing, not moving existing context-bound calls onto executors. This is an incomplete mission requirement, not a claimed performance fix.

**Changes:** prepared immutable-picture snapshots/revision caching reduce unchanged work; time-based source and transition scheduling are retained. Encoder output leases return through finally. Teardown requests now have shared completion objects, drain exit precedes codec destruction, retired-output cleanup is tracked, partial audio resources become owned before init/prepare, capture/Scene completion is propagated to the service capture-owner barrier. Cleanup failures are exceptional, not reported as successful completion.

Queues, PCM reservoirs/sample clocks, nominal quality settings and the independent two-encoder ceiling are unchanged. The pure three-clock test is not evidence of three hardware encoder capacity. Configured FPS, capture acquisition, composition, encoder-input, encoded frames and receiver playback remain distinct; unavailable measurements are NOT MEASURED, not zero. No receiver-rate or wire-delivery inference is made from enqueue counts.

## Per-problem implementation record

Paths below are relative to the repository. Capture app files are under `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/`; Scene renderer files under `scene-engine/src/main/java/com/jubersaleem/mobilegamingstreamer/sceneengine/` unless otherwise stated.

| ID | Applied work / exact principal files | Execution and final status |
|---|---|---|
| B01 | No GPU capture rewrite. `scene-engine/src/main/java/com/arcstream/studio/capture/ScreenCaptureService.kt` still copies RGBA to Bitmap. | NOT FIXED; physical saturation not measured. |
| B02 | Preserved revision caching in `app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/DestinationSceneGlRenderer.kt`. Moving frames retain CPU composition/upload. | PARTIALLY FIXED, native performance NOT VERIFIED. |
| B03 | Prepared snapshot/cache work in `ProgrammeRenderer.kt` and DestinationSceneGlRenderer. `ProgrammePreparedFrameTest.kt` retained. | NOT VERIFIED natively; source checks pass. |
| B04 | Preserved fade-through-black outgoing/incoming scheduling correction in `ProgrammeRenderer.kt`. | Source checks pass; native pixels NOT VERIFIED. |
| B05 | Preserved animated/time-dependent invalidation and capture cadence; no reduced configured FPS. | Pure/source checks pass; delivered FPS NOT VERIFIED. |
| B06 | No per-output EGL/fenced shared-texture isolation rewrite. Existing timing probes retained. | NOT FIXED. Independent transport state is not render isolation. |
| B07 | `OutputPipeline.kt`, new `ResourceCompletion.kt`: finally-return dequeued buffer lease; null buffer failure and suppressed release fault handling. | Pure lease exception regressions pass. PARTIALLY FIXED; Android drain uncompiled. |
| B08 | Same files: single-flight release completion, wait for drain worker exit before codec destruction, all-step cleanup. | Concurrent/rejected submission/interrupted-wait tests pass. PARTIALLY FIXED; native hang/shutdown untested. |
| B09 | `DualOutputEngine.kt`: shared async release result, retired pipeline completions awaited, error aggregation; `OutputPipeline.kt` transport-close errors surfaced for final shutdown. | Helper tests/source guards pass. PARTIALLY FIXED; native retirement/inflight EGL untested. |
| B10 | `DualOutputEngine.kt`: ownership before source init/codec prepare, cleanup attempts source/encoder steps even after faults. PCM mixer unchanged. | Cleanup helper regressions pass, not hardware prepare injection. PARTIALLY FIXED. |
| B11 | `ScreenCaptureService.kt`: single-flight producer close acknowledgement; `ProgrammeRenderer.kt`: ProgrammeCapture future and deferred registry ended, restart guard; `app/.../scene/ReferenceSceneSource.kt`: combined capture/renderer completion; `RtmpBroadcastService.kt`: shared/dual completion gates capture ticket; `ResourceCompletion.kt`: release-after-success. Upstream adaptation manifest updated. | Pure ownership tests + source guards pass. PARTIALLY FIXED; Android rotation/revocation/repeated-stop races NOT VERIFIED. |
| B12 | No speculative PCM mixer/sample-clock change. Existing pure PCM/frame/audio clock regressions retained. | Pure tests pass, sustained receiver A/V NOT VERIFIED. |
| B13 | Preserved actual output bitrate/reconnect field wiring and explicit two-independent-output cap in engine/service. | Pure/source checks pass. PARTIALLY FIXED; measured resource capacity absent. |
| B14 | `app/.../diagnostics/PipelineRecording.kt`, new `PipelineEventHistory.kt`, `app/.../PipelineDiagnosticsCard.kt`, `DiagnosticsPage.kt`, FileProvider manifest/XML: phone bounded recording/export, NOT MEASURED, enum-only lifecycle/state/cleanup events and time-to-LIVE duration. | Four event-history tests pass (bound/drop, categories, concurrency, no free-form strings). Recorder/event/probe narrow API compile passes. PARTIALLY FIXED; native UI/privacy/share/overhead not verified. |
| B15 | Phone protocol below; no fabricated data. | NOT VERIFIED / physical tests NOT TESTED. |

Additional preserved files/tests are listed by `git status --short`; inherited work was not discarded. The earlier `BROADCAST-RESTORATION-WORKING-REPORT.md` describes that work in more detail. This report supersedes earlier test totals, not historical APK identities.

## Executed verification

1. `python -m unittest discover -s scripts -p 'test_*.py' -q`: **117 passed**, after latest source changes. Source guards do not prove Kotlin compilation or runtime correctness.
2. `python tools/jvm-harness/run-pipeline.py`: **171 passed, 0 failed, 18 classes**. Compiles actual selected pure production code and tests using the documented local Kotlin/JUnit assertion bridge; does not run Android/Compose/Robolectric/GL glue. Includes nine ResourceCompletion regressions and four PipelineEventHistory regressions, capture ownership/pacing, output clock isolation, audio reservoir/DSP/clock, lifecycle/reconnect and probe tests. Log: `.cache/pipeline-latest.log` (ephemeral ignored cache).
3. Standalone `org.jetbrains.kotlin.cli.jvm.K2JVMCompiler`, classpath API-35 jar + cached Kotlin kernel/stdlib, compiled actual `PipelineRecording.kt`, `PipelineEventHistory.kt`, and `VideoPipelineProbe.kt`: **exit 0**. Log `.cache/recorder-compile-latest.log` (ephemeral). This is an API/type check only, not APK assembly. The full changed capture/service/renderer code is not covered.
4. `python scripts/verify_scene_engine_upstream.py`: **60 exact upstream files + 5 documented adaptations PASS** at pinned upstream `5cff4582bbb5f1eb385cc4ef41e34cccf15e783f`. Source integrity only.
5. `git diff --check`: PASS.

Not executed: full Android compilation, Robolectric/native prepared-frame/recorder tests, device install, real EGL/codec fault injection, physical blocked-swap isolation, foreground-service/rotation/projection-revocation integration, 5/30-minute broadcasts and receiver soak. Earlier successful CI and old narrow compilation do not cover this candidate.

## APK gate and exact blocker

The intended build is `gradle :app:assembleDebug` with the repository's required Android toolchain/dependencies (or the existing authorized build infrastructure consuming the exact candidate). Local `gradlew` is absent, `gradle` is not installed, ANDROID_HOME is unset, and no SDK/build-tools/Maven cache is available. The cached android-35 API jar is not an SDK, dexer, resource packager or signer. Outbound access excludes the Google/Maven distribution hosts required by this project. No full build was attempted merely to reproduce these missing prerequisites. No redundant workflow was created or dispatched. No commit/push was made to enable a remote build without approval.

Therefore package/versionCode/minSDK/signature/installability/SHA256 of a changed APK are **NOT VERIFIED**. There is no changed APK/download. Old A/B/C and v0.5.67 artifacts must not be represented as this candidate. Signing compatibility with the installed app remains unknown; do not silently uninstall/destroy user settings to work around it.

## Phone-only acceptance protocol (prepared, NOT EXECUTED)

Use this only once an exact changed APK has been built, identified and its installation lineage checked. No PC/ADB is required. Back up app configuration using supported app controls; do not share stream keys or unredacted screens. A second receiver screen/viewer is useful for independent playback and sound assessment. Do not run tests on the old comparison APK and label them candidate tests.

For every run: record installed app/version/build identity and exact output profiles; use Diagnostics Start (off by default), reproduce, Stop, Save/Share JSON using phone controls. Save recording segments before the 10-minute/120-sample limit truncates evidence. Lifecycle history is bounded separately to 128 events; inspect dropped counts. Sample interval is 5 seconds. Missing producer/encoder-input/wire/receiver metrics stay NOT MEASURED. Do not export credentials.

| Test | Phone action and evidence to retain |
|---|---|
| A Ordinary | Five-minute moving game/screen stream, intended exact profile; check local and receiver movement/audio, retain diagnostics. |
| B Scene | Same content/profile with full intended Scene; compare capture/composition/encoded rates and receiver playback without inferring one from another. |
| C Camera | Add/remove/toggle camera; check crop, mirror, permissions, source lifetime and audio continuity. |
| D Overlays | Text/image/animated/video/timer/background changes and transition types; no missing or stale sources, correct alpha/order. |
| E Layers | Maximum realistic layered Scene, editor/import and per-output startup Scene; check geometry, cached content refresh and live local composed preview without RTMP. |
| F Orientation | Rotate/resize repeatedly while live; check aspect/crop/output profile, black frames, permission recovery. |
| G Multistream | Shared compatible fan-out separately from two independent landscape/portrait profiles; interrupt one destination and observe sibling playback. Do not claim three-independent capacity. |
| H Lifecycle | Five complete start/stop cycles, including two-tap stop and quick restart attempt; verify clean refusal while releasing rather than overlap; capture failures/cleanup events. |
| I Duration | Thirty-minute moving-content run, save bounded segments; record receiver A/V markers near start/end, thermal state/PSS/resource trends and interruptions. Longer soak is a separate unexecuted requirement. |
| J Recovery | Network loss/reconnect, rejected destination, projection revoke, background/foreground and permissions; preserve clear failures, no hidden retry/downgrade or sibling destruction. |

A/V checks need actual receiver observations (e.g. visible tap with audible click) at beginning and end, not just local sample-clock correctness. Report observed drift, not an invented threshold pass. Include local/receiver timestamps and buffering changes. Phone heat and diagnostic thermal readings do not alone establish causality for stutter.

## Remaining risks / limitations

- Core GPU-native Scene and truly isolated encoder-surface scheduling remain unfinished; the main architectural mission is not satisfied.
- Waiting for actual drain/native exit deliberately avoids freeing resources after an unsafe timeout. A hung driver may leave completion pending indefinitely; the capture ticket is retained rather than overlap. A failed close can require process restart. This needs explicit device/UX verification.
- Cleanup now aggregates more faults, but not every library/native internal release is observable. No claim that all external teardown failures are detected or retriable is made.
- Completion can acknowledge resource close before a HandlerThread's final thread exit; thread-exit/resource accounting still needs device checks. Callback/monitor interactions and partial-start paths require full Android verification.
- The negative-time SceneTransition reverse-position edge case remains pending; no transition-wide pixel parity claim.
- Diagnostics CPU/PSS/GC sampling overhead and sharing/installed-identity behavior need physical validation. Receiver FPS and sustained A/V cannot be supplied by local diagnostics alone.

No recommendation here changes the independent encoder cap, quality, PCM clock, source feature set or signing/install data policy. The next acceptance prerequisite is a full compilation of the exact working-tree candidate, followed by native/physical verification; passing the listed pure tests is not a substitute.

## Authorized continuation — 0.5.68 (79)

The earlier no-push/build blocker is superseded: user explicitly authorized committing/pushing all preserved work and completed changes. Preservation commit 9fc39eb is on the existing branch. Existing Android CI inspected: JDK17, Gradle8.13, AGP8.13.2, Kotlin2.2.20, compile/target SDK36, minSDK29. No dependency upgrade. Existing workflow already names APK `MobileGamingStreamer-<version>-debug.apk`, runs app+scene unit suites/lint and verifies pinned signer.

B16/B17/B18 audit additions describe source-proven mechanisms, applied corrections and remaining incident uncertainty. Changed files: overlay/FloatingControlService.kt, OverlayChatCardsController.kt, new OverlayWindowOwner.kt/test; scene/ReferenceSceneSource.kt; scene-engine ProgrammeRenderer.kt, capture/ScreenCaptureService.kt, VideoPipelineProbe.kt and ProgrammePreparedFrameTest.kt; adaptation manifest; app/build.gradle.kts version79/0.5.68; CHANGELOG; focused harness/source guard. All app paths are under app/src/main/java/com/jubersaleem/mobilegamingstreamer unless build/test paths are explicit.

Status at submission to CI: INVESTIGATED=yes; ROOT CAUSE PROVEN=overlay process-fatal and frame-age fatal-policy mechanisms, but no device timestamp correlation; FIX IMPLEMENTED=yes for B16–B18 source; UNIT TESTED=179 focused JVM+117 Python exit0 (native new renderer test pending); ANDROID COMPILED=pending; APK BUILT=pending; APK VERIFIED=pending; PHYSICALLY TESTED=no. No new claim of GPU-native rendering/EGL isolation.

### CI attempt and diagnostic refinement

Run 46832029897 (candidate 88d043cc149d2bf5eaccb1fbda7fdcd38018db3a) failed at Verify configured signing identity before production compilation. GitHub log redirects are inaccessible from this sandbox; checks annotations only reported step exit1. Existing workflow now emits signing-report failure excerpts as check annotations and checks alias case-insensitively (keystore aliases are case-insensitive); pinned store and final APK certificate verification remain mandatory. No signing bypass was added. In-app version constant corrected to 0.5.68 as required by readiness verifier.

Phone diagnostics now preserve a measured stage's last event and silent duration even after its five-second ring window has no events (previously it disappeared as unmeasured). Capture generation, projection/display/surface state and last publication age are exported. Actual library sender frame totals are sampled per available destination; delta sender FPS remains distinct from enqueue and receiver playback. Counter resets/reconnects/missing samples establish a new baseline, not negative or fabricated rates. Shared internal encoder-input and receiver playback remain unavailable. Local totals now 182 focused JVM /20 classes PASS and 117 Python PASS, readiness/upstream/import/diff checks PASS; CI pending.

### Capture publication atomicity and phone protocol

A second stale-frame race was corrected: an atomic epoch comparison followed by an unlocked registry mutation allowed an already-admitted old frame/cleanup to overwrite a new session's registry. New pure `scene-engine/.../sceneengine/CaptureEpoch.kt` serializes the ownership check and bounded registry mutation, including begin/end; ProgrammeCapture uses it and does not invoke external callbacks under that epoch lock. Three executable tests cover stale frame/teardown rejection, revoked epoch resurrection, and an inflight old publication racing a new registry reset. External error notification is outside the lifecycle monitor; ReferenceSceneSource also checks its generation before forwarding a capture failure. Replacement reader listener is detached after successful new attachment and before old close, so a failed attach does not unnecessarily detach the still-owned old listener.

Local verification: 185 focused JVM tests /21 classes exit0; 117 Python checks exit0; duplicate imports 642 files/0; upstream manifest and diff checks pass. Phone test steps/expected outcomes/failure evidence/export mapping are in PHONE-CAPTURE-ACCEPTANCE-0.5.68.md. Physical tests remain NOT TESTED. CI 46832548931 passed signing/readiness/import gates and is running the Android unit suite as of this update; it covers 48be50f, not this later capture-atomicity follow-up.

### Android CI results before final rebuild

48be50f run 46832548931: production Android sources and app test sources compiled successfully; app JVM/Robolectric suite executed **2673 tests, 3 failures**. Two source-shape guards still expected the old direct WindowManager update and old capture stop spelling. They now assert the new permission/attachment adapter and capture stop completion join, retaining their original behavioral intent. The actual overlay render test had never granted overlay permission; corrected setup explicitly grants it, and a separate real-service Robolectric regression now asserts denied/revoked permission removes floating UI while the broadcast-active state is retained. No test was removed or disabled. New capture epoch follow-up requires final rebuild. That run also could not push generated UI evidence because the authorized branch had advanced; no source was discarded. Lint/APK/emulator gates were not reached in that failed run.

### APK produced; delivery through existing publisher

Candidate **4d557b7f13beb917efbd1ee0f641d9e121c52aff**, run **46833456144**, release-build job SUCCESS: app+scene unit suites, Android compilation/instrumentation APK compilation, lint and debug assembly passed. Workflow generated UI evidence commit f91f7bf (artwork/attestation only); fetched with fast-forward, no source rewrite. APK `MobileGamingStreamer-0.5.68-debug.apk`: package com.jubersaleem.mobilegamingstreamer.debug, version79/0.5.68-debug, minSDK29/target36, SHA256 fc235b21af596c02e93e4637c2ad2c5cf9b8e928a3693e4d2d8fd478b30ffd72. CI apksigner and zipalign exit0, signer9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b. Native64-bit16KB-page checks pass. Warning: one DEX has65475 method references (near per-DEX limit), not a failed gate.

APK artifact15581257447 exists; sandbox download is blocked by Azure artifact-host egress restrictions. The optional git-blob APK exposure also failed. Rather than rebuild or provide ZIP-only delivery, existing android-prerelease-publish.yml is extended with a debug/release artifact choice; it consumes this exact verified source run, rebuilds nothing, and publishes the same bytes as a direct APK asset. Source run emulator install/native pixel gates are still running at this update; publisher requires the whole source run to succeed.
