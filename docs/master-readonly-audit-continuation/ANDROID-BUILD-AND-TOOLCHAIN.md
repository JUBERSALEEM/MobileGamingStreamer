# Android build/toolchain investigation

**Status: PARTIAL source configuration; BLOCKED local Android configuration, compilation and APK build.** The environment was rechecked for the Android verification recovery; no Gradle or Android SDK task ran.

## Environment evidence (rechecked 2026-12-15)

`java`, `javac`, `gradle`, `sdkmanager`, `adb`, `aapt2`, `apksigner` and `bundletool` are not on `PATH`. A Temurin Java 17 runtime is provisioned under ignored `.cache/kotlin-tools/jdk4py/java-runtime` for the standalone Kotlin harness (`17.0.9+9`); this is a runtime-only package and does not provide `javac` or a full JDK. A pinned Kotlin/JVM 2.2.20 compiler distribution is provisioned separately under ignored `.cache/kotlin-2.2.20` for the harness. No Gradle wrapper is checked in. `ANDROID_HOME` and `ANDROID_SDK_ROOT` are unset; no SDK manager or ADB is available.

The project sandbox's outbound allowlist does not include the Gradle distribution host, Google Maven or Android SDK download hosts. No untrusted Gradle/SDK binaries or machine-specific paths were added. The successful local Kotlin harness result is not Gradle configuration, Android compilation, APK assembly or device evidence. Current results and remote artifact identity are recorded in [VERIFICATION-RECOVERY-2026-12.md](VERIFICATION-RECOVERY-2026-12.md).

| Declared input | Result |
|---|---|
| AGP | 8.13.2 root application/library plugins |
| Kotlin/Compose | 2.2.20 |
| Java bytecode | 17 compileOptions/jvmTarget |
| CI Gradle | 8.13 via workflow setup; not installed locally; no wrapper |
| App SDK | compile 36, target 36, min 29 |
| Scene SDK | compile 36, min 29 |
| Local transport | compile 36, min 21; app remains 29 |
| Variants | debug suffix `.debug` / `-debug`; release base package; no flavors observed |
| Version | 92 / 0.5.81 |
| Release R8 | minify false; optimize default + proguard-rules declared but not run locally |
| Proto | protoc 4.31.1 Java-lite generation writes outputs |
| ABI | no explicit abiFilters/splits/native build in inspected modules; transitive AAR decides packaged libraries |
| Signing | release workflow uses the repository development signing identity; no production signing changes made |

## Read-only build feasibility

Gradle configuration/dependency resolution writes `.gradle`, caches and generated outputs and can execute repository logic; even dependency inspection is not guaranteed write-free. Assemble/bundle tasks produce artifacts. A local Android run would require an approved full JDK, the compatible Gradle 8.13 distribution, SDK 36/build tools and resolved Google/Maven dependencies. These are not available through the current sandbox allowlist. No SDK install, configuration change or workflow bypass was used.

## Isolated method — documented, not executed

With explicit authorization: copy the exact worktree, including required untracked source/modules/proto/resources/build inputs, into a separate root without `.git`; record a sorted hash manifest and omissions; do not accidentally include private diagnostic/credential exports. Mount the protected checkout read-only/deny writes. Set isolated `HOME`, `GRADLE_USER_HOME`, `ANDROID_USER_HOME` and `TMPDIR`; use approved JDK 17, Gradle 8.13 and SDK 36/build tools/license acceptance; restrict credentials/network and use no production signer initially. Capture hash equivalence before and after.

Inspect actual tasks, configuration/resolved `releaseRuntimeClasspath` and merged release manifest; then module unit tests/lint/instrumentation preparation. Likely tasks include `:app:processReleaseMainManifest`, `:app:testDebugUnitTest` and `:app:dependencies --configuration releaseRuntimeClasspath`, but confirm names from the installed toolchain before running. Release APK/AAB is a separate authorized signer/artifact scope. Save logs, exit status, artifact/dependency/signer identity, not just a CI green badge.

## Cannot conclude

No local Gradle configuration/typecheck/proto generation success, AGP/Gradle resolved compatibility, merged SDK components/permissions, Android production/test compilation, lint, release shrinker behavior, final native ABIs/16 KB alignment/size, local APK reproducibility or signed AAB validity. Android configuration and physical functionality remain separate gates; see the recovery report for exact checks and blockers.
