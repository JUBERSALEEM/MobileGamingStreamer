# Candidate delivery — acceptance remains incomplete

## Download

[Download candidate APK artifact](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47084479981/artifacts/15706704680)

Extract `candidate-evidence/MobileGamingStreamer-0.5.77-debug-ad6752cd9a39-debug.apk` from the ZIP. This is a new candidate build, not the preserved historical 0.5.77 APK. Browser GitHub authentication may be required. No GitHub release or Play publication was performed.

| Identity | Verified/recorded value |
|---|---|
| Source commit | `ad6752cd9a39a0948ec65d33c21c7f8598f72c8d` |
| Runtime source | Unchanged since performance checkpoint `39cc28e`; subsequent changes only workflows/reports |
| Application ID | `com.jubersaleem.mobilegamingstreamer.debug` |
| Version / code / type | `0.5.77-debug` / `88` / debug |
| Toolchain | JDK17 / Gradle8.13; AGP8.13.2 / Kotlin2.2.20 |
| CI-reported build start | `2026-12-03T10:17:15Z` (runner-reported timestamp retained verbatim) |
| APK SHA256 | `9e35e5aecc1dfb0052c461c9e529f82d078b6ccf1c359d913329e2a07e9ba95c` |
| Signer certificate SHA256 | `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b` |
| Signing | Existing unchanged development key; not production/Play signing |
| Local downloaded APK | Unavailable: artifact byte download redirects to a host excluded by sandbox network allowlist |

Hashes/signature are CI-reported, preserved through the check annotation API; no independent local binary inspection is claimed. The previous workflow-only commit produced the same APK SHA256. The versioned copy and original APK in the artifact are identical bytes.

## Verification result

[Exact delivery run 47084479981](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47084479981)

- **PASS**: production debug build, app instrumentation APK assembly, scene-engine instrumentation Kotlin compilation.
- **PASS**: package ID assertion, APK signature verification, versioned APK and evidence upload.
- **PASS**: emulator boot, installation of app and instrumentation APKs, app Activity launch command, selected `EncoderWorkloadStartupTest`, `DirectSceneGpuTest`, `DestinationSceneGpuTest` instrumentation. The script checks the instrumentation `OK (` marker and absence of failure markers. This is not physical throughput, frame freshness after real projection consent, image-quality, microphone/audio or endurance proof.
- **FAIL**: latest combined unit/lint step. App unit tests: **2,744 executed, 1 failed**, specifically `YouTubeContinuousChatTest.continuousIdleReadsDoNotPollAndOutboxStillSends`, AssertionError. Scene-engine and transport lint completed in the captured log; do not claim all latest lint tasks passed after app test failure. Two earlier full Android unit/lint runs passed the identical runtime source, but they do not supersede the red latest result. Exact assertion/stack requires the verification artifact; no speculative production change, assertion removal or chat/quota policy mutation was made.
- **PASS**, independent rerun after reconciliation: pure pipeline **214/0**, focused policy **24/0**, wiring guards **5/0**. Overlapping suites are not summed as unique coverage.
- **UNVERIFIED**: physical 15/30/60-minute comparison, thermal improvement, receiver FPS, A/V drift, rotation/capture recovery across physical devices, sustained maximum profiles.

[Unit/lint evidence artifact](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47084479981/artifacts/15709086955) · [Emulator evidence artifact](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47084479981/artifacts/15708761290)

## Implementation acceptance gaps

The requested overhaul is **not complete**:

1. Encoder `eglSwapBuffers` calls remain serial on the render/capture owner. Bounded per-consumer EGL texture handoff and blocked-consumer isolation have not been implemented/proven.
2. Identical subgroups within mixed-profile sessions are not integrated into shared encoder instances; the conservative existing destination ceiling remains. Existing admission covers actual per-destination allocations, not a completed mixed-group lifecycle.
3. Thermal control currently budgets preview only; full per-output encoded workload attribution/adaptation/hysteresis/recovery remains unimplemented. No audio or arbitrary encoded-quality cuts were introduced.
4. Latest app unit-test failure remains unresolved. Final acceptance is not granted by APK availability or selected instrumentation success.

## Repository state and preservation

Existing feature-branch remote ancestry safely fast-forwarded without modifying original workspace file bytes. Original unrelated work was largely already committed remotely. Preserved audit/readiness reports, candidate implementation/tests, performance baseline/reconciliation evidence, and artifact-only CI were committed separately. Pushes target only `arena/335c0c6e-mobilegamingstreamer`, normally, without force/rebase/reset/clean/branch switching. No APKs/caches/new keys/secrets were committed. The original audit remains paused.

Full chronology, exact commit ledger and per-path classification: [reconciliation/EXECUTION-STATUS.md](reconciliation/EXECUTION-STATUS.md), [classification CSV](reconciliation/CHANGE-CLASSIFICATION.csv). All twelve earlier reports and historical evidence remain intact with additive status links. [Physical matrix](DEVICE-TEST-MATRIX.csv) and integrity/install reproduction instructions in the execution status remain available; they are not a requirement that the owner supply a PC/ADB.
