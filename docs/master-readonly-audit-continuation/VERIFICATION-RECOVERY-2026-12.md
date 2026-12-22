# Verification recovery — Android project (2026-12)

## Candidate and scope

- Work stayed on `arena/5d8f3871-mobilegamingstreamer`.
- Before recovery edits, local `HEAD` and a fresh fetch of `origin/arena/5d8f3871-mobilegamingstreamer` both resolved to `71b649113a17d68c544aa0d2ddd554c86f818f39` (0 ahead / 0 behind; clean worktree).
- This recovery did not change selection, encoder, network, upload-budget, capture, callback, or streaming-policy logic. It made one upload-preflight disclosure more explicit, restored truthful existing warning phrases, and repaired Python-invoked Kotlin harness source/classpath lists. No tests or assertions were deleted or changed.

## Toolchain

| Tool | Exact local result |
|---|---|
| Python | CPython 3.11.2 |
| Java runtime | Temurin OpenJDK 17.0.9+9, provisioned in ignored `.cache` by `jdk4py==17.0.9.2`; runtime only (no `javac`, and no full JDK on `PATH`) |
| Kotlin/JVM compiler | `kotlinc-jvm 2.2.20` / `2.2.20-release-333`, from the JetBrains `kotlin-compiler@2.2.20` npm package in ignored `.cache`; compiler reports JRE 17.0.9+9 |
| Project Android plugins | AGP 8.13.2; Kotlin Android/Compose 2.2.20 |
| Project Android config | app compile/target/min SDK 36/36/29; version code/name 92/0.5.81 |
| CI Gradle declaration | Gradle 8.13 via workflow setup; not installed locally; repository has no Gradle wrapper |

## Verification results

### Focused Kotlin/JVM pipeline — PASS

Command: `MGS_KOTLIN_TOOLS="$PWD/.cache/kotlin-tools-jetbrains-2.2.20" python3 tools/jvm-harness/run-pipeline.py`

- **131 test classes; 1,038 passed; 0 failed; exit 0.**
- This is the repository's focused pure-Kotlin harness, not the full Android Gradle/Robolectric suite.
- Non-fatal compiler warnings: duplicate roots for `StreamHealthState.kt`, `AudioEncodedProgress.kt` and `SharedNetworkHealth.kt`; an always-true condition in `MicrophoneAudioDsp.kt`; and a shadowed `Boolean.not()` extension in `SmartAutoAdvisoryTest.kt`.

### Python sweep — PASS

Command: `MGS_KOTLIN_TOOLS="$PWD/.cache/kotlin-tools-jetbrains-2.2.20" python3 -B -m unittest discover -s scripts -p 'test_*.py' -v`

- **All 54 Python test modules discovered; 296 Python unittest cases passed; 0 failures/errors; exit 0.**
- Nine Python suites also compile and run nested Kotlin harnesses: **804 passed / 0 failed across 95 classes**. Counts: `test_android_structure_contracts.py` 55/7 classes; `test_asi_adaptive_learning.py` 385/54; `test_audio_dsp_jvm.py` 55/4; `test_audio_learning_context.py` 5/2; `test_capture_continuity_jvm.py` 32/3; `test_game_audio_effect.py` 2/2; `test_game_audio_source.py` 11/2; `test_media_configuration.py` 122/6; `test_performance_thermal.py` 137/15.
- `test_media_configuration.py` previously exposed three wording assertions; they pass after the user-facing warning language was made explicit and consistent. Assertions were not weakened.

### Python/source hygiene — PASS

- `py_compile`: **92 tracked `.py` files** passed using Python 3.11.2; bytecode was directed to ignored `.cache`.
- `scripts/check_duplicate_imports.py`: **964 Kotlin files, 0 duplicate imports**.
- `scripts/verify_release_readiness.py`: passed.
- `git diff --check`: passed.

### Legacy broad JVM runner — INCOMPLETE / FAILS BEFORE TEST EXECUTION

`MGS_KOTLIN_TOOLS="$PWD/.cache/kotlin-tools-jetbrains-2.2.20" bash tools/jvm-harness/run.sh` discovered 303 main and 369 test Kotlin files, then stopped during main compilation. It emitted **151 unresolved/redeclaration diagnostics in 11 files**; no broad-runner tests executed. This is a harness source/dependency-census defect, not a reported production test failure. The main blockers are: absent gRPC/proto dependencies, Compose/scene-engine model types, Pedro module sources excluded by the import census, Android codec-probe surface stubs/sources, and a duplicate `DirectLifecycle` harness stub. Do not count this run as passing or as evidence for the full Gradle suite.

## Android configuration, compilation and Debug APK — BLOCKED / NOT RUN

No Gradle executable or wrapper, full JDK/`javac`, Android SDK, `sdkmanager`, Android build tools or SDK environment variables are present. The sandbox outbound allowlist excludes the Gradle distribution, Google Maven and Android SDK hosts. No arbitrary/untrusted build binaries were installed. Consequently:

- Gradle project configuration and Android production/test compilation: **not run**.
- `:app:testDebugUnitTest` / `:scene-engine:testDebugUnitTest`: **not run**.
- Android lint: **not run**.
- `:app:assembleDebug`: **not run; no Debug APK was produced**. There is no local APK path, checksum, size or variant artifact to report.
- Physical-device/ADB qualification: **not run**; `adb` is absent and no S25 Ultra was connected to this environment.

A build, if later obtained, would still not establish capture, encoder, network-route, RTMP destination, receiver playback or physical-device functionality.

## Remote CI/artifact context — not current-source evidence

Fresh GitHub API/CLI checks found that the branch HEAD at the start of this recovery was `71b649113a17d68c544aa0d2ddd554c86f818f39`. The inspected successful Android CI run `50374903940` and pre-release run `50377189634` were both for **different SHA `8e91eccae154bc5b000fb51644cbbc6d803a2fdb`**. They do not verify the local candidate.

The artifact API returned metadata for `MobileGamingStreamer-Arena-release.apk` from run `50374903940`: **22,752,257 bytes**, SHA-256 `5cfeb749f00622ce6b626056e918ea65b747c5e4cb853b27b24dce8316613937`, not expired. The run steps identify it as a **release** APK. It is not a Debug APK and is not built from the current recovery source. The artifact archive itself and CI logs were not available locally; `gh run view --log` ended with EOF from the external Actions log receiver, outside the sandbox's permitted outbound hosts. No remote binary was substituted for a local build.

## Recovery disposition

The focused pinned-version Kotlin pipeline, all 54 Python suites, nested JVM checks, Python compilation and source-hygiene gates pass. Full Android Gradle unit tests/configuration/compilation, lint, Debug APK assembly and device qualification remain unmet because the compatible Android build toolchain is unavailable. The broad legacy JVM runner remains independently incomplete as detailed above.

---

## Later Phase 02 RTMP transport follow-up (2026-12-15)

The recovery results above are a historical checkpoint; the current branch subsequently added RTMP endpoint-bound authorization and tunnel lifecycle changes and repaired the three Python harness source lists. The latest full discovery on `arena/5d8f3871-mobilegamingstreamer` passed **304 Python cases** with **805 nested Kotlin assertions across 95 test classes**. Focused RTMP policy/core/tunnel/direct-TLS assertions, the 135-class/1,074-pass capture contract suite, 55 audio DSP tests, RTMP manifest verification (69 exact + 7 adaptations), the 978-file duplicate-import scan, and `git diff --check` also passed. The updated full Python output and concise command results are preserved under `evidence/phase02-*`.

This follow-up does not change the unverified Android Gradle/CI/APK/device/receiver status above. It does not close external provider interoperability, packaged binary provenance, real ingest, thermal/soak acceptance, or the broader audit findings. See [`Phase 02 RTMP report`](../PHASE02_RTMP_TRANSPORT_HARDENING.md).
