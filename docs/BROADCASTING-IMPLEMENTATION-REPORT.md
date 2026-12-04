# Broadcasting implementation and verification report

## Final verified delivery status

**Installable candidate delivered:** [MobileGamingStreamer-0.5.68-debug.apk](https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/download/v0.5.68-debug.803/MobileGamingStreamer-0.5.68-debug.apk).

- Repository/branch: JUBERSALEEM/MobileGamingStreamer, `arena/335c0c6e-mobilegamingstreamer`.
- Original HEAD: `a051ead604224dd9ab011d28a726c04d57753033`.
- Exact APK source: **4d557b7f13beb917efbd1ee0f641d9e121c52aff**; source tree `dc561eb045b077c3f9f7038e997e5c90acf302d9`.
- Subsequent branch commits contain CI-rendered artwork, publisher support and reports only. `git diff 4d557b7 HEAD -- app scene-engine` is empty. These do not require rebuilding unchanged production source.
- Build: [46833456144 / 803](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46833456144), **SUCCESS**, including API34 emulator installation/launch and 20 instrumentation tests.
- Publisher: [46835105805](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46835105805), **SUCCESS**; reused the existing publisher, no rebuild. Tag `v0.5.68-debug.803` points exactly to the APK source commit.
- Package `com.jubersaleem.mobilegamingstreamer.debug`; version **0.5.68-debug (79)**; minSDK29, target/compile36; **81,743,643 bytes**.
- SHA256 **fc235b21af596c02e93e4637c2ad2c5cf9b8e928a3693e4d2d8fd478b30ffd72**. CI packaging attestation, publisher checksum and GitHub release-asset digest agree.
- Signer SHA256 **9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b** (repository pinned development key). `apksigner verify` and `zipalign` exit0. Emulator `adb install -r` succeeded and app remained alive after launch.
- User authorized committing/pushing preserved and completed changes; work is pushed on the same branch, with rule recorded in AGENTS.md. No existing changes were discarded.

| Requested status | Result |
|---|---|
| INVESTIGATED | Capture/render/codec/sender ownership and overlay callback paths traced. |
| ROOT CAUSE PROVEN | Source-proven overlay process-fatal path, frame-age fatal stop policy, stale callback/publication races. No device incident timestamp correlation; not proven these explain every observed stoppage. |
| FIX IMPLEMENTED | Scoped lifecycle/overlay/frame-gap/diagnostic fixes applied; no speculative renderer rewrite. |
| UNIT TESTED | 2674 app + 219 scene-engine JVM/Robolectric tests PASS (2893 total, zero failures/errors/skips), plus 185 focused JVM and 117 Python checks. |
| ANDROID COMPILED | Production, unit-test and instrumentation sources PASS; lint PASS. |
| APK BUILT | Exact changed debug candidate PASS. |
| APK VERIFIED | Signature/alignment/package/version/checksum/native packaging and emulator installation PASS. |
| PHYSICALLY TESTED | **NOT TESTED** on user's phone/receiver; no real 5/30-minute/thermal/A/V claim. |

| Acceptance gate | Result | Boundary |
|---|---|---|
| A — Architecture integrity | PARTIAL | Scene capabilities retained; targeted/native/emulator checks pass, not exhaustive feature parity. CPU capture/shared-EGL bottlenecks remain. |
| B — Implementation | PARTIAL | Confirmed scoped defects corrected; indefinite native driver hangs and unknown real producer starvation are not solved/proven absent. |
| C — Software verification | PARTIAL | Listed suites/build/lint/emulator checks PASS; exhaustive native fault injection and hardware destination-blocking isolation not tested. |
| D — APK delivery | PASS | Actual versioned direct APK, verified source/signature/hash and emulator install. |
| E — Physical acceptance | NOT TESTED | User phone/RTMP receiver/soak evidence required. |

**Not a production-readiness claim.** Use [PHONE-CAPTURE-ACCEPTANCE-0.5.68.md](PHONE-CAPTURE-ACCEPTANCE-0.5.68.md). Debug installs alongside the release app; do not uninstall the release app or expect its stored settings in debug. APK is not any old A/B/C artifact.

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
| B02 | Preserved revision caching in `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/DestinationSceneGlRenderer.kt`. Moving frames retain CPU composition/upload. | PARTIALLY FIXED, native performance NOT VERIFIED. |
| B03 | Prepared snapshot/cache work in `ProgrammeRenderer.kt` and DestinationSceneGlRenderer. `ProgrammePreparedFrameTest.kt` retained. | Prepared-frame native Robolectric tests PASS; physical behavior not verified. |
| B04 | Preserved fade-through-black outgoing/incoming scheduling correction in `ProgrammeRenderer.kt`. | Native fade pixel regression PASS in scene-engine suite. |
| B05 | Preserved animated/time-dependent invalidation and capture cadence; no reduced configured FPS. | Pure/source checks pass; delivered FPS NOT VERIFIED. |
| B06 | No per-output EGL/fenced shared-texture isolation rewrite. Existing timing probes retained. | NOT FIXED. Independent transport state is not render isolation. |
| B07 | `OutputPipeline.kt`, new `ResourceCompletion.kt`: finally-return dequeued buffer lease; null buffer failure and suppressed release fault handling. | Pure lease exception regressions pass. PARTIALLY FIXED; Android compiled; native fault injection pending. |
| B08 | Same files: single-flight release completion, wait for drain worker exit before codec destruction, all-step cleanup. | Concurrent/rejected submission/interrupted-wait tests pass. PARTIALLY FIXED; native hang/shutdown untested. |
| B09 | `DualOutputEngine.kt`: shared async release result, retired pipeline completions awaited, error aggregation; `OutputPipeline.kt` transport-close errors surfaced for final shutdown. | Helper tests/source guards pass. PARTIALLY FIXED; native retirement/inflight EGL untested. |
| B10 | `DualOutputEngine.kt`: ownership before source init/codec prepare, cleanup attempts source/encoder steps even after faults. PCM mixer unchanged. | Cleanup helper regressions pass, not hardware prepare injection. PARTIALLY FIXED. |
| B11 | `ScreenCaptureService.kt`: single-flight producer close acknowledgement; `ProgrammeRenderer.kt`: ProgrammeCapture future and deferred registry ended, restart guard; `app/.../scene/ReferenceSceneSource.kt`: combined capture/renderer completion; `RtmpBroadcastService.kt`: shared/dual completion gates capture ticket; `ResourceCompletion.kt`: release-after-success. Upstream adaptation manifest updated. | Pure ownership tests + source guards pass. PARTIALLY FIXED; Android rotation/revocation/repeated-stop races NOT VERIFIED. |
| B12 | No speculative PCM mixer/sample-clock change. Existing pure PCM/frame/audio clock regressions retained. | Pure tests pass, sustained receiver A/V NOT VERIFIED. |
| B13 | Preserved actual output bitrate/reconnect field wiring and explicit two-independent-output cap in engine/service. | Pure/source checks pass. PARTIALLY FIXED; measured resource capacity absent. |
| B14 | `app/.../diagnostics/PipelineRecording.kt`, new `PipelineEventHistory.kt`, `app/.../PipelineDiagnosticsCard.kt`, `DiagnosticsPage.kt`, FileProvider manifest/XML: phone bounded recording/export, NOT MEASURED, enum-only lifecycle/state/cleanup events and time-to-LIVE duration. | Four event-history tests pass (bound/drop, categories, concurrency, no free-form strings). Recorder/event/probe narrow API compile passes. Recorder/schema Robolectric tests PASS; phone save/share/overhead not verified. |
| B15 | Phone protocol below; no fabricated data. | NOT VERIFIED / physical tests NOT TESTED. |

Additional preserved files/tests are listed by `git status --short`; inherited work was not discarded. The earlier `BROADCAST-RESTORATION-WORKING-REPORT.md` describes that work in more detail. This report supersedes earlier test totals, not historical APK identities.

## Executed verification and build provenance

- Local `python -m unittest discover -s scripts -p 'test_*.py' -q`: **117 PASS**, exit0.
- Local `python tools/jvm-harness/run-pipeline.py`: **185 PASS /21 classes**, exit0. Actual selected pure production classes; local assertion bridge is not a substitute for the full Gradle suite.
- `python scripts/check_duplicate_imports.py`: **642 Kotlin files/0 duplicate imports**, exit0.
- `python scripts/verify_scene_engine_upstream.py`: **60 exact +5 documented adaptations PASS**, exit0.
- `python scripts/verify_release_readiness.py` and `git diff --check`: exit0.
- CI `gradle :app:testDebugUnitTest :scene-engine:testDebugUnitTest --no-daemon`: exit0; **2674 app cases /256 files; 219 scene cases /30 files**, no failures/errors/skips. Counts independently emitted by verified-build publisher from source-run logs. Includes actual prepared-frame native Robolectric tests, recorder tests and real overlay-service denied/revoked-permission regression.
- CI `gradle :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon`: exit0; production/test Android compilation and instrumentation APK compilation.
- CI `gradle :app:lintDebug :scene-engine:lintDebug --no-daemon`: exit0.
- CI `gradle :app:assembleDebug --no-daemon`: exit0; exact source 4d557b7. JDK17/Gradle8.13/AGP8.13.2/Kotlin2.2.20/SDK36 unchanged.
- API34 emulator: actual candidate install/launch/alive-after10s PASS; **20 instrumentation tests PASS**. Includes 14 SceneCompositorPixelTest cases (orientations/library-renderer/2K/100 start-stop cycles), 2 real ProjectionCapturePixelTest cases, 1 pre-broadcast reference Scene capture ownership test and 3 incident/privacy tests. These are not sustained live Scene/RTMP phone tests or proof of every active renderer's pixel parity.
- CI `apksigner`, `zipalign`, native64-bit16KB packaging, upload-copy equality and publisher SHA/tag checks: exit0.

The earlier local missing-SDK blocker was resolved using the existing remote workflow after commit/push authorization. One CI attempt stopped at the case-sensitive signing-alias check; the next compiled Android and exposed three test failures (two source-shape expectations and a missing overlay-permission fixture). Those were corrected without removing/disabling tests. Final run and publisher succeeded. Sandbox egress blocks Azure artifact/log hosts, so exact durable evidence is the run/check annotations and direct GitHub prerelease; no old APK substitution or redundant build workflow.

Build commands/source/hash/signature/test counts and emulator result are also recorded in `verification/BROADCASTING-0.5.68-BUILD803.md`. Full CI logs remain in the linked run; selected non-private attestation is retained in that document.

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

## Historical execution notes (superseded by final status above)

### Authorized continuation — 0.5.68 (79)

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

## 0.5.69 FPS / YouTube follow-up (current work; supersedes APK79 only when new build passes)

Baseline385819c preserved and fast-forward reconciled from the equivalent workspace snapshot. Findings F01–F03 in audit precede implementation. New version0.5.69/code80.

Applied: pinned RootEncoder2.8.1 RTMP transport module only (76 upstream files, 74exact/2patched; license and per-file hashes included), same protocol/packetizers and binary API, no dependency/toolchain upgrade. Reader EOF/error now notifies the existing ConnectChecker path; terminal publish rejection/closure/unpublish codes recognized; queued main callbacks checked against connection generation. Actual successful socket-return packet counts/bytes/time tracked separately for audio/video, AVC config/keyframe-written flags, bounded8192-entry5/30second packet rings. No raw server descriptions/URLs/credentials stored. Socket-write success is NOT receiver ACK/playback proof. Existing ping/ACK parsing retained, read timeouts not falsely terminal.

App: recovery precedes old LIVE confirmation in shared/extra status; accepted primary/secondary failure clears confirmation; primary unexpected disconnect no longer tears down a healthy sibling. Independent/shared output presentation exposes DEGRADED for >10s video starvation even if audio continues, without claiming server disconnect or reconnecting forever. Terminal transport callbacks still use existing bounded retry/generation/cleanup policy. Diagnostic JSON carries transport event/failure times, true per-media packet rates/bitrate5/30, last writes and capture/Scene/encoder stage5/30 windows/interval/jitter.

FPS: increased opt-in stage ring to4096, separate ImageReader listener arrival from acquired/copy/published/source frames; successful independent EGL present/submission both identified. Drops remain null where Android/library hides them. Android producer compositor rate, shared-library internal successful EGL/codec-input rate, and receiver playback are still NOT MEASURED (not fabricated as source-post or encoded FPS). No Qualcomm codec policy or quality change without hardware evidence. First physical FPS loss is still UNKNOWN pending a matching phone export.

Executed locally:117Python checks exit0;196focusedJVM/23classes exit0, including actual write-success/failure accounting, terminal-code mapping, EOF/timeout/cancel behavior, stale-generation callback rejection, audio-only starvation/resumption, failed-destination/sibling/retry presentation, and60vs30rate windows. Existing bounded-retry/ownership tests retained. Full Android build pending. Raw socket integration with actual YouTube server and sustained phone60fps remain NOT TESTED.

0.5.69 first CI attempt46842303891 reached patched transport compilation and found that RootEncoder's onMainThread helper is suspending; the generation-gating adapter is corrected to suspend (no API upgrade). Source also now propagates DEGRADED to the actual main screen, floating panel/pill and notification—not merely the diagnostic card—and retains stop controls. Sustained measured video bitrate below200kbps after30s is an observational degraded label, not a claim about YouTube's server warning/closure. Existing socket-pressure health also degrades presentation. Added tests cover low-rate non-disconnect, main/floating classification and inflight old-write isolation. Local198focusedJVM/117Python PASS; final CI pending. Agent-local cache is ignored, not committed.

CI46842898750 exposed a second coroutine-boundary compiler error: reader failure injection helper's callback was not inline, preventing the suspend main-thread dispatcher inside it. Made the small helper inline; cancellation/timeout behavior unchanged. No failed candidate APK was released.

CI46843320304 passed transport Kotlin compilation and reached Scene Robolectric tests; runtime-artifact fetch failed in scene-engine (MavenArtifactFetcher/HttpURLConnection), which lacked the canonical Maven endpoint already configured in app. Apply the identical existing endpoint property to Scene tests, without removing/skipping tests or upgrading dependencies. Extra destination accepted failures now immediately clear their old confirmed flag as well. Diagnostic schema advances to2 for dual rate windows/new transport fields.

### 0.5.69 final build attestation and remaining gates

- Built source: `4f2c134926de4284f6957b53f9b70e61d2d554e6`; tree `d0b7396ef1b17782758989e2c1fa088a955ad336`. Subsequent `fb205cd` is CI-rendered screenshot evidence only; later docs do not change this APK identity.
- Existing CI [46845219020](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46845219020), run808: SUCCESS. App2681/Scene220/RTMP66 executed,0failed/0errors/0skipped; Android lint PASS; real compositor probe APKs built. Emulator identity/install/launch/still-alive checks PASS and20compositor instrumentation tests PASS. This is not a physical broadcast/YouTube test.
- Existing publisher [46847326101](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46847326101): SUCCESS; no rebuild, source APK hash preserved.
- Direct APK: [MobileGamingStreamer-0.5.69-debug.apk](https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/download/v0.5.69-debug.808/MobileGamingStreamer-0.5.69-debug.apk),81842242bytes, package `com.jubersaleem.mobilegamingstreamer.debug`, version `0.5.69-debug`/80,minSDK29,target36.
- SHA256: `072b18550205a1f5bc39c6aae8e79187cd01c7e2803718a49c12df24054e70fe`. CertificateSHA256: `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b` (same pinned development lineage). apksigner/zipalign/native16KB check PASS;28DEX files,max65475methodrefs in one DEX remains a near-limit warning, not a build failure.
- Gate1 source/architecture/privacy: source audits PASS; no quality downgrade, source removal, renderer rewrite, new independent cap, protocol/dependency version upgrade.
- Gate2 deterministic health/FPS/regression: above suites PASS, local198focusedJVM+117Python PASS. These are injected boundary/state tests plus retained protocol/Scene/ownership tests; NOT a real-server end-to-end TCP EOF/publish integration test. No claim every live transport race is proven by the helper tests.
- Gate3 Android compilation/lint/install/pixels: PASS as above. CI46843972021 had passed all unit tests but its screenshot evidence push was rejected because documentation advanced the branch during the build;46845219020 ran at the new tip without advancing it, preserving its evidence normally. No test disabled to bypass this.
- Gate4 phone FPS/failure/isolation/A-V: **PENDING**. First true1440p60cadence loss remains UNKNOWN; no evidence-based FPS optimization claimed. The exact on-device producer/codec-consumption/shared-EGL gaps remain explicit limitations. Need matching moving-source+Scene JSON, actual YouTube end/reject/EOF behaviour and sibling receiver observation.
- Gate5 longer thermal/receiver/cleanup soak: **PENDING**. No fabricated physical60fps,thermal,receiver decode,lip-sync or30minute proof.

Phone-only steps: `docs/PHONE-FPS-RTMP-ACCEPTANCE-0.5.69.md`. Full requested performance/failure acceptance remains OPEN until gates4/5 and hardware-specific first-boundary correction/confirmation are available. This is a tested failure-handling/measurement candidate, not a claim the physical FPS problem is solved.

## 0.5.70 performance / voice / continuous chat follow-up

User reports0.5.69now working. Incremental optimization candidate0.5.70(81), not a renderer/capture rewrite. Complete findings, protocol/dependency justification, quota arithmetic, source/APK/certificate identities, benchmark method, test counts, CI failure/correction history and remaining physical gates: `docs/PERFORMANCE-VOICE-24H-AUDIT.md`. Phone-only instructions/download: `docs/PHONE-PERFORMANCE-VOICE-0.5.70.md`.

Existing build46865156351 and no-rebuild publisher46868179771 SUCCESS. App2687/Scene220/RTMP67unit tests, Android lint/build/signature/package checks, emulator install/launch and20/20compositor instrumentation PASS (only failed emulator job rerun after a system capture-consent timing failure). Local199focusedJVM+117PythonPASS. Official continuous streaming chat replaces paid20second production polling; normal combined stats288automaticunits/day. Voice focus requests supported nativeAEC/NS,120Hzrumble filter and3dBmaxboost with optional acoustic-teammate-preserving mode. Removed per-packet collections/sorting from rate snapshots and unnecessary opt-out probe timestamp calls. No fabricated120Hz→60fps guarantee, phone heat reduction, microphone quality, realGoogle streamList compatibility or24hour soak proof.

## 0.5.71 —0.5.62multistream architecture cross-comparison

Main regression findings and complete comparison: `docs/MULTISTREAM-0562-CROSS-COMPARISON.md`. Old working OESoutput pattern contrasted against full-output softwareCanvas/Bitmap/GLuploads in the Scene independent path; replaced destination raster target with hardwareCanvas GPUBufferQueues/OES while retaining Scenecomposition authority. Second concrete scheduler bug: earlyfresh notification discarded before outputdeadline. Controlled alternating1.8msjitter/600notifications gives0.5.70clock300presentations versus corrected600; fixed per-output pendingfreshness and near-deadline wakes. No rawscreen bypass,Scene deletion,profile downgrade,extra capture session,codec/library upgrade or raised cap.

Verification-only46889789370SUCCESS **beforeAPKpackaging**. Then fullbuild46891732111+publisher46893853407SUCCESS. App2694/Scene220/RTMP67unit tests and21/21nativeinstrumentationPASS, including newlyadded actual destinationhardwareCanvas/OESpixels in both1440porientations plusresize/siblingretirement. Full source/APK/certificate/hash in comparison report and `docs/PHONE-MULTISTREAM-0.5.71.md`. Exact built source909f576052655a8f5d172e1d17e6a9e90fdef55b. Source/deterministic/Android/nativeboundary gates PASS; actual S25Ultra multistream/receiver/thermal/longsoak gates remain OPEN. No declaration of fullyzero-copycapture or physicallyproven constant60fps.
