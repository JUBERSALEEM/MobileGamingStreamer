# Candidate 0.5.68-debug (79) — build 803 attestation

## Exact source and artifact

- Repository/branch: JUBERSALEEM/MobileGamingStreamer / arena/335c0c6e-mobilegamingstreamer.
- Source commit: `4d557b7f13beb917efbd1ee0f641d9e121c52aff`.
- Git source tree: `dc561eb045b077c3f9f7038e997e5c90acf302d9`.
- app tree: `895aa9d6b1221d031d74dc6d6c99d2036caac26c`.
- scene-engine tree: `14b8cd7cad5bc91a0ed8b68e36278d7851f285dc`.
- Build command: `gradle :app:assembleDebug --no-daemon`; existing android-build.yml, JDK17 / Gradle8.13 / AGP8.13.2 / Kotlin2.2.20 / SDK36.
- Build https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46833456144 — SUCCESS.
- Existing verified-build publisher https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46835105805 — SUCCESS; no rebuild.
- Release https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/tag/v0.5.68-debug.803 — prerelease; tag verified at exact source commit.
- **Direct APK:** https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/download/v0.5.68-debug.803/MobileGamingStreamer-0.5.68-debug.apk
- Release asset ID821180270, state uploaded, **81,743,643 bytes**.
- GitHub asset digest, CI SHA and publisher SHA agree: **fc235b21af596c02e93e4637c2ad2c5cf9b8e928a3693e4d2d8fd478b30ffd72**.
- CI direct-APK artifact ID15581257447 (Actions wraps artifacts in ZIP; use release link for phone).

APK package `com.jubersaleem.mobilegamingstreamer.debug`, versionName `0.5.68-debug`, versionCode79, minSDK29/targetSDK36/compileSDK36. Native ABIs arm64-v8a, armeabi-v7a, x86, x86_64. Development signer SHA256 `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b`. Debug is a different package from the installed release; do not uninstall release or assume shared settings.

## Retained CI check annotations (selected, non-private)

Check143295988850:

```text
SHA-256 fc235b21af596c02e93e4637c2ad2c5cf9b8e928a3693e4d2d8fd478b30ffd72
apksigner exit=0 cert=9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b
zipalign exit=0
native ABIs arm64-v8a,armeabi-v7a,x86,x86_64
ELF 16 KB check: 2 packaged 64-bit libraries
DEX 23 files 236733 methods 40535 classes (max 65475/dex)
WARNING one classesN.dex holds 65475 method refs (64K per-DEX limit approaching)
upload-copy byte equality True
```

Publisher check143301510053 independently reads source-run logs:

```text
test files: 256, cases: 2674, executed: 2674, failed: 0, errors: 0, skipped: 0
test files: 30, cases: 219, executed: 219, failed: 0, errors: 0, skipped: 0
```

Commands passed: `gradle :app:testDebugUnitTest :scene-engine:testDebugUnitTest --no-daemon`; `gradle :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon`; `gradle :app:lintDebug :scene-engine:lintDebug --no-daemon`; final debug assembly; packaging verification. Exit0 for each step. This verifies current production/test source compilation, not just pure Kotlin helpers.

API34 emulator check143300394417:

```text
VERIFY phase=find-apk result=OK apk=apk/MobileGamingStreamer-0.5.68-debug.apk bytes=81743643
VERIFY phase=identity result=OK package=com.jubersaleem.mobilegamingstreamer.debug
VERIFY phase=install result=OK package=com.jubersaleem.mobilegamingstreamer.debug
VERIFY phase=process-alive result=OK package=com.jubersaleem.mobilegamingstreamer.debug
VERIFY phase=still-alive-after-10s result=OK
OK (20 tests)
```

Instrumentation cases PASS: SceneCompositorPixelTest portraitMiddleThirdWidth, landscapeGameCoversCanvas, landscapeThroughLibraryRenderer, portraitBottomThirdCover, oneHundredCompositorStartStopCycles, portraitFillCoversCanvas, landscapeGradedThroughLibraryRenderer, livePreviewReadbackKeepsBroadcastViewportAndUprightPixels, portraitThroughLibraryRenderer, portraitGradedThroughLibraryRenderer, portraitTopThirdFit, portrait2kThroughLibraryRenderer, landscape2kThroughLibraryRenderer, bitmapOverlayHasUprightRows; ProjectionCapturePixelTest realLandscapeProjectionCoversOutput and realPortraitProjectionCoversOutput; LocalSceneDesignerServiceTest preBroadcastCaptureRendersReferenceSceneAndReleasesOwnership; StreamIncidentTest streamReportPersistsRedactedAndClears, oversizedIncidentIsBoundedAndLatestWins, crashTakesPriorityOverStreamIncident.

## Limits

These emulator tests cover their actual paths, including legacy compositor pixel probes; they are not exhaustive active Scene renderer parity or a live RTMP receiver test. No user's phone tests, sustained Scene-capture rotation broadcast, vendor projection starvation, receiver FPS/A/V, thermal or soak run has passed by inference. No production-ready claim. See ../PHONE-CAPTURE-ACCEPTANCE-0.5.68.md and ../BROADCASTING-IMPLEMENTATION-REPORT.md.

Local sandbox cannot retrieve Azure-hosted Actions logs/artifacts; source checks, signature/package/install and counts above come from durable GitHub check annotations/API and the existing source-run publisher. APK bytes were verified and installed in CI, and release digest matches. No old APK substituted. Full logs remain under the linked CI run.
