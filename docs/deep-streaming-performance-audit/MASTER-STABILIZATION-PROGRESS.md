# Master stabilization — engineering progress and release gates

**Overall: PARTIALLY VERIFIED. NOT RELEASE READY.** This checkpoint implements a regression-proven capture authority repair and strengthens mandatory native CI. It does not complete the user's eleven-stage architecture/performance mission. Full audit, capture state/recovery/pixel-to-encoder proof and stages C–G remain open. This distinction must survive APK delivery.

Baseline, repository reconciliation, ownership map, initial toolchain audit and mandatory gates: [MASTER-STABILIZATION-BASELINE.md](MASTER-STABILIZATION-BASELINE.md).

## Confirmed findings and changes

### CAP-01 — P0 — competing capture dimension authorities

**VERIFIED source defect and bounded repair, including exact-source Android/native regression verification.**

- Original path: service configuration callback sends physical bounds to `DualOutputEngine.onDisplaySizeChanged`, while Android 34+ projection callback sends app-content bounds to the same synchronized mailbox.
- Root cause: `CaptureSizeMailbox.offer` used latest-arrival semantics without preserving content authority. Thread-safe last-writer-wins is not correct when callbacks have different authority.
- Reproduction before production edit: same new regression suite against unchanged baseline implementation: **223 passed / 3 failed**, 28 test classes. The three failures demonstrate pending-content overwrite, fallback takeover after content was consumed, and concurrent fallback flooding. Full output retained locally; concise evidence below.
- Fix: valid content observation latches session-scoped authority; later fallback offers cannot replace it. Taking pending work does not reset authority. Clear/new instance resets authority. Invalid content observations never latch it. Newer valid content observations still coalesce.
- Changed runtime file: `app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/CaptureSizeMailbox.kt` only. No scene/encoder geometry, lifecycle, permission, timing, quality, audio or transport policy changes.
- Tests: six new `CaptureSizeMailboxTest` cases; pipeline harness now includes them and existing `CaptureResizeReadinessTest` and `CaptureFreshnessDeadlineTest`.
- Risk: if an OS stops issuing authoritative content callbacks after providing one, this code does not manufacture content bounds from physical display size. Correct response/recovery needs separate capture health work. Source authority does not prove actual acquired buffer dimensions or encoded frame freshness.
- Root cause equivalence to the reported S25 Ultra incident: **NOT VERIFIED**.

### CI-01 — P1 — incomplete instrumentation could appear green

**VERIFIED acceptance-logic gap and stricter gate; all seven mandatory native identities passed in exact-source CI.**

- Original workflow checked successful runner footer, no failures and global `passed > 0`. It did not require identities of mandatory capture/graphics tests. Missing or skipped capture tests could therefore coexist with green graphics results.
- Fix: `scripts/verify_candidate_instrumentation.py` parses terminal status bundles and requires all four named projection startup/rotation tests plus the isolated presentation test and both scene GPU tests. Rejects failures, missing identities, missing tests and duplicate terminal results. Only the three explicitly named encoder hardware-capacity probes may skip. Unexpected skips fail.
- Workflow runs eight parser regression tests before building. Parser consumes actual `am instrument -r -w` results, not test-APK compilation. No instrumentation assertion was removed.
- Regression fixture with one passing test and missing capture identities is rejected; capture skips are rejected even with `OK` runner footer. These fixtures test evidence enforcement, not Android functionality.

### TEST-01 — P2 — obsolete watchdog source assertion

**VERIFIED correction.**

The broad script test expected the old direct `CaptureFrameGate.timedOut` literal in renderLoop after the previously verified persistent-deadline refactor. Replaced with stronger checks for deadline creation, resize/acquisition wiring, timeout evaluation, unchanged 10-second policy and non-renewal of an outstanding deadline. Kept pre-capture no-black/no-clear and draw-order assertions. Added existing deadline behavioral tests to the local pipeline harness rather than treating source strings as behavior proof.

## Local test execution

| Command | Result | Scope / duration |
|---|---|---|
| `python tools/jvm-harness/run-pipeline.py` before fix | **FAILED: 223 pass / 3 fail**, 28 classes | Actual pure Kotlin production classes; approximately 20 s including compile. The baseline failures were expected regression evidence, not ignored candidate failures. |
| same command after fix | **VERIFIED: 226 pass / 0 fail**, 28 classes | Approximately 20 s including compile; no Android/EGL/MediaCodec execution. |
| `python -B -m unittest discover -s scripts -p 'test_*.py'` after capture fix | **VERIFIED: 124 pass / 0 fail** | Python runner 0.045 s; combined command including Kotlin harness runs ~36 s. |
| same command after stricter CI gate | **VERIFIED: 132 pass / 0 fail** | Python runner 0.059 s; end-to-end command including policy harness ~16 s. |
| focused performance-policy harness invoked by discovery | **VERIFIED: 110 pass / 0 fail**, 14 classes | Overlaps other suites; not additive unique coverage or physical performance measurement. |
| `git diff --check` | **VERIFIED** | No whitespace errors. |

Local JDK/compiler installed in ignored `.cache/kotlin-tools`; generated classes remain ignored. Local Android SDK/Gradle not present; exact Android verification delegated to existing artifact-only CI, not silently skipped.

## Additional current-source audit findings (not fixed in this checkpoint)

| ID / priority | Evidence / execution path | Status and required work |
|---|---|---|
| CAP-02 / P0 | `CaptureResizeReadiness.isPostResizeArrival` accepts sequence greater than boundary; native capture fixture checks acquisition events/source metadata, not acquired pixel dimensions through encoded output | **NOT VERIFIED**: preserve drain fix, add actual fresh-pixel/orientation/encoded-frame oracle. No readiness claim from counters alone. |
| CAP-03 / P0 | `CaptureFreshnessDeadline` is active only during startup/resize outstanding wait; renderLoop repeats a latched frame thereafter | **NOT VERIFIED**: ongoing layer-specific health/state/recovery required; must distinguish static content from source stalls. No naive timestamp-silence auto-restart added. |
| GPU-01 / P0 | `IsolatedEncoderSurface.consume` runs `glFinish` before window presentation to protect texture-slot reuse; producer uses EGL fence | **NOT VERIFIED**: measure completion/fence/swap separately on hardware before alternative consumer fence design; do not remove safe completion. |
| GPU-02 / P1 | `DualOutputEngine.renderLoop` composes groups and calls preview on shared render owner | **PARTIALLY VERIFIED ownership**: preview/scene work and driver remain common blocking boundaries; quantify before parallelization/sharing changes. |
| THERM-01 / P0 | `ThermalWorkloadPolicy` changes preview; `PerOutputThermalPolicy` changes speculative slots, with encoded profile unchanged | **NOT VERIFIED**: actual encoded-workload governor, explicit user policy and measured hysteresis/tier restoration still required. No thermal-performance benefit claimed here. |
| ENC-01 / P0 | `EncoderWorkloadAdmission` assigns hardware configurations/instance hints and reports performance-point coverage | **PARTIALLY VERIFIED**: not a sustained BGMI qualification; no supported 2K60 claim. |
| NET-01 / P1 | `OutputPipeline` bounds library queues and destination generations; codec drain fans out queue admission, RtmpSender coroutines perform socket writes; TcpSocket delegates to external RootEncoder common StreamSocket | **PARTIALLY VERIFIED**: full dependency timeout semantics, congestion/server rejection/failure injection and receiver playback remain unqualified. |
| AV-01 / P1 | Common `SessionMediaClock`, shared audio source/encoder and per-destination audio duplication exist | **PARTIALLY VERIFIED**: a common clock is not receiver synchronization proof; drift/discontinuity/recovery/endurance testing remains. |
| LIFE-01 / P0 | Release waits for render/presentation/native completion before resource deletion/lease release | **PARTIALLY VERIFIED**: safer than force deletion, but GPU-wide hang may retain resources indefinitely. Need diagnosable controlled failure, not unsafe forced cleanup. |
| DIAG-01 / P1 | Probe has bounded stage/lane samples, age/PTS/queue/percentiles; DeviceVitals distinguishes battery temperature from unavailable SoC/GPU metrics | **PARTIALLY VERIFIED**: independent glFinish/fence measurements and unified capture/encode/transmit freshness still incomplete. |
| BUILD-01 / P1 | No tracked Gradle wrapper; CI installs Gradle 8.13; release variant uses development signer | **NOT RELEASE APPROVED**: reproducible wrapper/tool inventory and production signing process remain separate work. No signer changed. |

## Performance comparison

| Metric | Baseline | This candidate |
|---|---|---|
| Wrong-authority overwrite regressions | 3 failures | 0 failures |
| Actual delivered FPS / repeated-frame rate | NOT MEASURED | NOT MEASURED |
| End-to-end age, p50/p95/p99 / GPU waits | NOT MEASURED | NOT MEASURED |
| Sustained encoder throughput / thermal tier efficacy | NOT MEASURED | NOT MEASURED |
| Memory growth / battery temperature trends | NOT MEASURED | NOT MEASURED |
| Receiver AV / network playback / BGMI responsiveness | BLOCKED: physical setup absent | BLOCKED: physical setup absent |

No numerical GPU, thermal or gameplay improvement is claimed from source changes or passing tests.

## Exact CI/APK and repository checkpoint

- Baseline `f2bff8e561516eafd179af4799cc37111fe25b8b`.
- Capture fix/test/baseline report commit `b4d8e9bc820502a94ccc2af2c2387f86ec1a1cc2`.
- Stricter CI gate commit / candidate `3d7f98f85e4b1149dac5ec50479840f8ccef83b0`.
- Both pushed to the active branch; no switches/rebases/force pushes.
- Superseded candidate run 47181511942 was intentionally canceled when the stricter CI gate was added; not counted as a pass or native failure.
- Exact final candidate run: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47181790176 — **SUCCESS**. No earlier APK is substituted.

## Next dependency-gated engineering work

Finish Phase Zero full audit and Stage B capture pixel-to-encoder readiness/state/continuous health/recovery tests. Only then advance dependent GPU optimization and encoded-workload thermal engineering. A passing bounded APK does not close these tasks. Physical S25 Ultra BGMI qualification and staged 30/60/120-minute endurance remain **BLOCKED**, not waived.


## Exact Android verification and APK delivery

**VERIFIED debug candidate**, not a production release. Workflow [47181790176](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47181790176), exact source **3d7f98f85e4b1149dac5ec50479840f8ccef83b0**:

| Suite / step | Actual result |
|---|---|
| `:app:testDebugUnitTest` | 2791 passed / 0 failed / 0 errors / 0 skipped |
| `:scene-engine:testDebugUnitTest` | 231 passed / 0 failed / 0 errors / 0 skipped |
| `:rtmp-transport:testDebugUnitTest` | 67 passed / 0 failed / 0 errors / 0 skipped |
| Forced `YouTubeContinuousChatTest` repeats | 80 tests, 20 iterations, 0 failures/skips (overlaps full suite; not unique total coverage) |
| Mandatory instrumentation evidence parser tests | 8 passed; separate Python tests, not Android tests |
| Debug app + androidTest assembly; scene androidTest compile | PASS |
| All three modules `lintDebug` | PASS |
| Package/signature check, emulator install/start/PID | PASS |
| Real projection/native graphics tests | **7 mandatory passed / 0 failed** |
| Hardware-capacity startup probes | **3 skipped**, not passes or sustained profile support |

Instrumentation command actually executed the four IndependentProjectionStartupTest startup/rotation methods, IsolatedEncoderSurfaceTest and both DirectSceneGpuTest/DestinationSceneGpuTest methods, plus EncoderWorkloadStartupTest's three hardware-capacity probes. Native execution used Android **35**, Google APIs **x86_64** emulator, Pixel 7 AVD configuration, SwiftShader indirect GPU. This is not a Samsung S25 Ultra or BGMI workload. The stricter parser's observed `mandatoryPassed=7` ensures capture tests were not silently skipped. Existing two resize fixtures exercise 24 real rotations in total, but still do not establish encoded fresh-pixel dimensions.

Actual commands/configuration are preserved in `.github/workflows/performance-candidate.yml` at the source commit. CI packages candidate artifacts early to preserve failure evidence, then tests/lints/installs/executes native tests; it does not call early upload a qualification pass. No release signing/Play-ready claim is made. Exact check-run annotations and timed job/step outcomes are retained in `evidence/master-stabilization/`. Individual JUnit test durations are in uploaded XML artifacts; not separately recovered locally. Build Tools auto-selection remains unpinned/unmeasured in this report; it is not guessed.

### Download and identity

[Download fresh installable APK artifact](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47181790176/artifacts/15764561430)

Extract **`candidate-evidence/MobileGamingStreamer-0.5.77-debug-3d7f98f85e4b-debug.apk`** (not androidTest).

- Version **0.5.77-debug**, code **88**, variant **debug**.
- Package **com.jubersaleem.mobilegamingstreamer.debug**.
- Source **3d7f98f85e4b1149dac5ec50479840f8ccef83b0**, tree **39718797cc476ec32a4b200074c75c3cea852d53**.
- APK SHA-256 **eeb3a3128f30ef0f17c2b4ce4d461e622914ddf6810d669d392e0561dfb89ad3**.
- Existing v2 signer certificate SHA-256 **9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b**; unchanged development signer.
- Runner-attested build-start timestamp **2026-12-03T19:09:46Z**, quoted verbatim from CI, not inferred from session clock.
- Verification artifact **15765122563**; emulator evidence artifact **15764586750**, same workflow and source.
- Install as an update over the same-signed debug app. No uninstall or clear-data request. Android may require allowing installation from the downloading app.

### Phone checklist — pending, not passed

1. Start with one conservative chosen output and normal Android consent. Confirm moving video at the receiver, not merely a connected socket.
2. Exercise landscape/portrait, minimize/restore, floating AUDIO settings and preview on/off. Confirm full game edges, continued video and intended audio; do not accept repeated old images as capture recovery.
3. Repeat with independently configured destinations. Interrupt only the secondary destination and confirm primary receiver continuity.
4. Export bounded redacted pipeline diagnostics if a freeze occurs. Do not send keys, URLs or gameplay pixels as diagnostics.
5. Only after earlier profiles pass, advance the requested resolution/FPS matrix and controlled endurance sessions. Stop high-load testing if overheating; record exact S25 Ultra model/Android version/network/profile/duration/ambient conditions. No ADB/PC ownership is assumed.

**Release decision: NOT APPROVED.** Full capture recovery/pixel-to-encoder proof, measured GPU optimization, real encoded-workload thermal control, complete failure injection, receiver AV, physical device and endurance gates remain open. A new APK and green automated gates do not close them.

CI `android` job duration: **656 seconds**, including setup/artifacts; timestamps in `android-job-timings.json`. This is not a performance benchmark.

CI `emulator` job duration: **262 seconds**, including setup/artifacts; timestamps in `emulator-job-timings.json`. This is not a performance benchmark.

Independent read-only evidence workflow [47183264994](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47183264994) **SUCCESS**: retrieved the exact candidate artifacts without rebuilding and independently re-extracted APK metadata/hash/signer/source and native statuses. Retained in `independent-exact-evidence.json`.
