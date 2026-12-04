# Android build/toolchain investigation

**Status: PARTIAL source configuration; BLOCKED exact-source Android build. No assemble/bundle/dependency task run.**

## Environment evidence

command -v java/javac/gradle/kotlinc/sdkmanager/adb/aapt2/apksigner/bundletool returned no paths. JAVA_HOME/ANDROID_HOME/ANDROID_SDK_ROOT/GRADLE_USER_HOME not present in inspected environment. Standard /usr/lib/jvm,/opt/android-sdk,/usr/local/lib/android,~/.gradle,~/.android absent in inspected listing. Saved evidence/toolchain.txt. Not a claim every conceivable filesystem path searched. No checked-in wrapper/artifact closure; required Maven/Google/JitPack/Gradle distribution access unavailable. gh metadata works, not current-source build.

| Declared input | Result |
|---|---|
| AGP |8.13.2 root application/library plugins |
| Kotlin/Compose |2.2.20 |
| Java bytecode |17 compileOptions/jvmTarget |
| CI Gradle |8.13 installed, no wrapper |
| App SDK |compile36,target36,min29 |
| Scene SDK |compile36,min29 |
| Local transport |compile36,min21; app remains29 |
| Variants |debug .debug/-debug; release base package; no flavors observed |
| Version |88/0.5.77 |
| Release R8 |minify false; optimize default+proguard-rules declared but not run |
| Proto |protoc4.31.1 java-lite generation writes outputs |
| ABI |no explicit abiFilters/splits/native build in inspected modules; transitive AAR decides libs |
| Signing |release uses development debug config |

## Read-only build feasibility

Gradle configuration/dependencies writes .gradle/caches/generated outputs and can execute repository logic; even dependencies isn't guaranteed write-free. Assemble/bundle unambiguously produce artifacts. User forbids unapproved release build/silent cache modifications; missing JDK/SDK/network separate technical blockers. No config edits/SDK installs/workflows used to bypass.

## Isolated method — documented NOT executed

With explicit authorization: copy exact worktree including required untracked source/modules/proto/res/build inputs into separate root without .git; record sorted hash manifest and omissions, don't accidentally include private diagnostic/credential exports. Mount protected checkout read-only/deny writes. Set isolated HOME/GRADLE_USER_HOME/ANDROID_USER_HOME/TMPDIR, approved JDK17/Gradle8.13/SDK36/build tools/license acceptance; restricted credentials/network, no production signer initially. Capture hash equivalence before/after.

Inspect actual tasks then configuration/resolved releaseRuntimeClasspath/merged release manifest; module unit tests/lint/instrumentation preparation. Likely :app:processReleaseMainManifest / :app:testDebugUnitTest / :app:dependencies --configuration releaseRuntimeClasspath, task names confirmed before run. ReleaseAPK/AAB only separately authorized signer/artifact scope. Save logs/exit/artifact/dependency/signer identity, not just CI green badge.

## Cannot conclude

No compile/typecheck/proto generation success, AGP/Gradle resolved compatibility, merged SDK components/permissions, release shrinker behavior, final nativeABIs/16KB/size, artifact reproducibility or signed AAB validity. Android application plugin makes generation possible in principle, environment/authorization/signing prevent actual verification.117 current Python checks/669import scan are useful distinct source checks, not Android build.

