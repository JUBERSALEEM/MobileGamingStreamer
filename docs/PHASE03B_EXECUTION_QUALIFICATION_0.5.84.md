# Phase 03B JVM + Android Execution Qualification and APK Preparation — 0.5.84

## Identity

- Branch: `arena/5d8f3871-mobilegamingstreamer`
- Exact starting baseline: `13e8542e22f4fbea55943d3ec1972c0aa23a9e90`
- Version after bump: `versionName = "0.5.84"`, `versionCode = 95` (from `0.5.83` / `94`)
- Application ID / namespace: `com.jubersaleem.mobilegamingstreamer`
- `compileSdk = 36`, `minSdk = 29`, `targetSdk = 36`, Java 17, Kotlin `jvmTarget = "17"`
- AGP `8.13.2`, Kotlin plugin `2.2.20`, Roborazzi `1.79.0`, protobuf plugin `0.9.5`
- Repository has **no Gradle wrapper** (`gradle/wrapper/gradle-wrapper.properties` and `gradlew` absent); the release workflow supplies `gradle-version: '8.13'` via `gradle/actions/setup-gradle@v4` and JDK 17 via `actions/setup-java@v4` (Temurin).
- Release APK variant: `:app:assembleRelease` → `app/build/outputs/apk/release/app-release.apk`, signed with repository development key `debug-signing/debug.keystore` (certificate SHA-256 `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b`, **not** a Google Play production key). `playRelease` requires protected `MGS_PRODUCTION_KEYSTORE*` env vars; no AAB is built.

## Version-bump consistency

Updated in lockstep: `app/build.gradle.kts`, `app/src/main/java/.../StudioStatus.kt` (`MgsVersionName`), `CHANGELOG.md` (`## 0.5.84-dev`), `README.md`, `scripts/verify_play_signing.py` (`VERSION_NAME`/`VERSION_CODE`), `scripts/test_ci_toolchain_consistency.py`. No streaming/capture/encoder source was changed for the bump. `scripts/verify_release_readiness.py` and `scripts/verify_play_signing.py` source audits PASS.

## Stage B — isolated toolchain provisioning attempt and exact blocker

The sandbox permits outbound HTTPS only to `github.com`, `codeload.github.com`, `api.github.com`, `registry.npmjs.org`, `pypi.org`, `files.pythonhosted.org`. Provisioning attempts and observed results:

| Requirement | Attempted source | Result |
| --- | --- | --- |
| JDK 17 (`java`/`javac`) | Adoptium `temurin17-binaries` release assets (`github.com` → `release-assets.githubusercontent.com`) | BLOCKED: release-asset CDN TLS handshake fails (`SSL_ERROR_SYSCALL`) |
| JDK 17 | PyPI `jdk4py` 17.0.9.2 wheel (files.pythonhosted.org) | Wheel contains a JRE only (`bin/java`, no `javac`); Gradle build requires a JDK |
| Gradle 8.13 | `services.gradle.org/distributions` | BLOCKED: host not reachable |
| Gradle 8.13 | GitHub repos mirroring `gradle-8.13*.zip` via `codeload.github.com` | Git LFS pointer only (418-byte archive), no distribution bytes |
| Kotlin compiler | npm `kotlin-compiler` 2.5.0 (registry.npmjs.org) | Reachable (91 MB bundle with `kotlinc`), but unusable without Gradle/JDK/dependencies |
| Android SDK platform 36 / build-tools / emulator / system image | `dl.google.com/android/repository` | BLOCKED: host not reachable |
| Android plugin / AndroidX / Compose / JUnit / Robolectric artifacts | `maven.google.com`, `repo.maven.apache.org`, `repo1.maven.org`, `jitpack.io` | All BLOCKED: TLS handshake fails |

No repository build configuration was changed to accommodate the environment. No toolchain was installed into the repository.

## Stages C–E — actual execution status

- `:app:testDebugUnitTest`, `CodecCallbackOwnershipTest`, `BaseEncoderRecoveryLifecycleTest`: **BLOCKED / NOT EXECUTED** (no JDK/Gradle/Android SDK and no artifact resolution; a source-text assertion is not behavioural test execution).
- `:app:assembleDebug`, `:app:compileDebugAndroidTestKotlin`, `:app:assembleRelease`, lint: **BLOCKED / NOT EXECUTED**.
- `connectedDebugAndroidTest`, `BaseEncoderCallbackRetirementTest`, `BaseEncoderRecoveryLifecycleTest` instrumentation, emulator boot/ADB: **BLOCKED / NOT EXECUTED** (no Android SDK/emulator/system image; zero tests executed, therefore no PASS claim).
- No intermittent failure data exists because no JVM or instrumentation test ran.

## Executed source/Python checks (at this branch)

- `python3 -m unittest discover -s scripts -p 'test_*.py'`: `Ran 442 tests`, 433 passed, 0 failed, 9 errors (`Missing local JVM/Kotlin compiler. No checks executed.`).
- Focused suites: Phase 03B framing matrix 9/9 OK, video clarity 11/11 OK, play privacy boundaries 12/12 OK (32 tests in combined run OK).
- `verify_rtmp_transport.py`: 68 exact + 8 adaptations; `verify_rootencoder_lineage.py`: 145+5 / 75+3; `verify_scene_engine_upstream.py`: 48+17; `verify_play_signing.py`: source + secret PASS; `verify_release_readiness.py`: PASS; `verify_streaming_wiring.py`: 4/4 + 9 entrypoints; `check_duplicate_imports.py`: 995 Kotlin / 0 duplicates; `py_compile scripts/*.py`; `git diff --check`: PASS.
- These are source/static checks only and are **not behavioural proof**.

## Stage G — version-bumped APK-only release

- `:app:assembleRelease` could not run because JDK 17, Gradle 8.13, Android SDK platform 36/build-tools and Google/Maven dependency resolution are all blocked in this sandbox.
- **No APK was built.** No debug APK was substituted for a release APK. Package identity, versionName/versionCode inside an APK, APK signature, SHA-256 and packaged-content inspection therefore remain **BLOCKED / NOT VERIFIED**.
- No AAB, Play Console upload, Play Store submission, Play App Signing enrollment or production publication was performed.

## Stage H — CI freeze and workflow trigger inspection

All seven workflows re-inspected:
- `android-build.yml`: push `main`, `fix/stream-key-claymorphism`; PR `main`; `workflow_dispatch`.
- `performance-candidate.yml`, `phase48-evidence.yml`, `physical-comparison-builds.yml`: push `arena/335c0c6e-mobilegamingstreamer`; `workflow_dispatch`.
- `android-prerelease-publish.yml`, `deep-streaming-evidence.yml`: `workflow_dispatch` only.
- `release-verification.yml`: `workflow_dispatch`, `workflow_call` only.

No push trigger matches `arena/5d8f3871-mobilegamingstreamer`. No workflow was dispatched or run; CI remains frozen.

## Final status classification

- `SOURCE`: **PASS** (version references consistent, no source regression introduced; static checks pass)
- `JVM`: **BLOCKED / NOT EXECUTED**
- `ANDROID COMPILE`: **BLOCKED / NOT EXECUTED**
- `ANDROID INSTRUMENTATION`: **BLOCKED / NOT EXECUTED**
- `APK`: **BLOCKED / NOT BUILT OR VERIFIED**
- `PHYSICAL DEVICE`: **PENDING**
- `RECEIVER PLAYBACK`: **PENDING**
- `PLAY STORE`: **NOT SUBMITTED**

No crisp/stable/continuous broadcast, release-ready, behavioural-QA or device-acceptance claim is made.
