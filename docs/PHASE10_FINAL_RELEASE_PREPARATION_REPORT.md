# Final Release Preparation & Acceptance Milestone — Report (Phases 1–8)

**FINAL VERDICT: `BUILD-VERIFIED, DEVICE-QUALIFICATION REQUIRED`**

A real signed release APK was built and fully attested in hosted CI at `eed5e07`, including `apksigner`, `zipalign`, `aapt`, lint, upstream integrity, and 16 KB ELF/RELRO checks. It is **not** a Play production identity, no AAB was produced, Google OAuth error 10 remains an owner-side Cloud Console registration, and no physical-device or receiver acceptance has been performed. Therefore this is not a device-qualified or fully production-ready release candidate.

---

## A. Exact repository state

| Field | Value |
| --- | --- |
| Repository | `JUBERSALEEM/MobileGamingStreamer` |
| Branch | `arena/5d8f3871-mobilegamingstreamer` |
| Starting HEAD (verified before edits) | `48c0c3ae1cc4aacc33c3e18e8f3e2cc4b8dc79fc` |
| Final HEAD | `eed5e07d7622954cf3ff29d7a222a901f4948318` |
| Remote HEAD | `eed5e07d7622954cf3ff29d7a222a901f4948318` (exact match) |
| Worktree | Clean; no uncommitted edits; no force-push, reset, or history rewrite |
| Version | `0.5.84` / `versionCode 95` unchanged |
| CI at start | No active runs; no running workflow cancelled, restarted, or duplicated |

All audit baseline SHAs were verified against the actual repository: `46e7ec6` (audit start), `cb80945` (Google sign-in review-expiry fix), `43e0551` (thermal actuator), `48c0c3a` (audit report), `51697051788` (latest reported verification run at audit start).

## B. Existing fix verification (`cb80945`, `43e0551`)

Both commits remain intact, unmodified, and verified by full diffs plus caller inspection:

- `cb80945` — `StartupReviewTransaction.kt` hashes only publication identity (volatile thermal/network/upload evidence removed), `MAX_AUTH_WAIT_REVIEW_AGE_MS=600_000L` while `awaitingYouTubeGrant`, `rebaseAfterAuth()` fails closed, `MainActivity.ensureAcceptedStartupReviewCurrent()` emits the exact screenshot failure only on real consent change/expiry; `DeviceVitals.readThermalConstraints()` adds `getThermalHeadroom(10)`; `SessionAdmission.safetyFrom` uses battery proxy + forecast + power-save + low memory; CONSTRAINED heavy batches refused with `THERMAL_MEMORY`; `ThermalAdaptivePolicy.WARNING` sets `encodedCapFps`.
- `43e0551` — `StreamBase.setRuntimeEncodedFpsCap(capFps)` clamps to prepared `videoEncoder.fps` and coherently sets `videoEncoder.setForceFps`, `videoEncoderRecord.setForceFps`, `glInterface.forceFpsLimit`, `setForceRender(true, applied)`; wired in `RtmpBroadcastService.kt:3347` (start prep) and `:631` (T04 governor caps) inside `AsiCoordinator.executeSharedForceRender` with retry/rollback. `RuntimePerformanceEvidence.kt` neutral-UNKNOWN battery guard prevents stale/missing battery temperature from degrading clean platform thermal evidence. Lineage hashes and `scripts/test_asi_safety_wiring.py` match.
- Classic shared `MultiRtmpStream` / `StreamBase` path and independent `DualOutputEngine` / `OutputPipeline` path were inspected separately; no newer commit superseded either implementation.

## C. YouTube authentication

| Layer | Status |
| --- | --- |
| Source status | `SOURCE VERIFIED` — backendless GMS `AuthorizationClient` (`YouTubeAuthActivity`, `ChatAndroidWiring.authorizeSilently`), scopes `youtube.readonly` + `youtube` (`YouTubeChatApi.kt:37-38`), token refresh only on explicit 401 (`AuthorizedYouTubeTransport.kt:22`), 401/403 classification (`YouTubeSessionTelemetry.kt:170-172`), redacted diagnostic identity (`SigningIdentity.oauthClientLine`). Startup review-expiry fix `cb80945` is JVM/CI-verified. |
| OAuth configuration status | **BLOCKED — `OWNER ACTION REQUIRED`.** No `google-services.json`, OAuth client ID, web client secret, or token exists in the repository. `ApiException: 10` (DEVELOPER_ERROR) is a Google Cloud Android OAuth client registration mismatch (package + signing SHA-1), not an app-code defect. |
| Debug sign-in status | `OWNER ACTION REQUIRED` — no real device sign-in performed; `com.jubersaleem.mobilegamingstreamer.debug` must be registered with the development SHA-1. |
| Release sign-in status | `OWNER ACTION REQUIRED` — `com.jubersaleem.mobilegamingstreamer` (release build uses the same pinned development key) must be registered with the development SHA-1; a future `playRelease` production/Play signing certificate requires its own additional Android OAuth client registration. |
| YouTube API authorization status | `OWNER ACTION REQUIRED` — YouTube Data API v3 enabled on the same Cloud project, consent screen publishing/testing status and test users, scopes authorized, channel/broadcast eligibility, quota. |

### Exact owner-side correction for error 10

1. Navigate to **Google Cloud Console → APIs & Services → Credentials → OAuth 2.0 Client IDs → Create Credentials → OAuth client ID → Android**.
2. Use the Cloud project that owns the OAuth consent screen for the account being signed in.
3. Create/correct **two** Android OAuth clients (package names differ because `debug` uses `applicationIdSuffix = ".debug"`):
   - `com.jubersaleem.mobilegamingstreamer`
   - `com.jubersaleem.mobilegamingstreamer.debug`
4. Both use the **pinned public development certificate** (`debug-signing/debug.keystore`, subject `C=US, O=Android, CN=Android Debug`, alias `androiddebugkey`) obtained from the repository/build configuration:
   - **SHA-1:** `FB:37:E9:28:27:B4:00:E5:32:40:DE:76:DE:0B:67:78:8B:3E:CD:49`
   - **SHA-256:** `9D:38:54:72:FD:3F:F3:9A:EA:1F:79:25:E7:08:80:8E:9C:1A:18:69:B8:49:24:6D:16:F3:4F:B5:79:97:4E:3B`
   (These are public certificate fingerprints of the checked-in development key, not secrets.)
5. Enable **YouTube Data API v3** on the same project; if the consent screen is in **Testing**, add the signing Google account as a test user. Requested scopes are `https://www.googleapis.com/auth/youtube.readonly` and `https://www.googleapis.com/auth/youtube`.
6. Verify on a real device: install build with recorded SHA-256 → Settings → Accounts & Integrations → CONNECT YOUTUBE → account picker appears → consent → card reads `CONNECTED` → GO LIVE → encoder starts and YouTube Studio shows **Live** → DISCONNECT revokes cleanly. The in-app diagnostic line `youtube sign-in package=... sha1=...` always reflects the installed APK's true signing identity.
7. For any future `playRelease` build signed with an owner-supplied upload/Play App Signing key, register that certificate's SHA-1/SHA-256 as an additional Android OAuth client for `com.jubersaleem.mobilegamingstreamer`.

**No claim that YouTube login is fixed:** real successful sign-in and YouTube authorization have not been demonstrated.

## D. Build artifacts

| Item | Value |
| --- | --- |
| Release APK path (CI artifact) | `release-verification-eed5e07d7622954cf3ff29d7a222a901f4948318/candidate-release.apk` (also `app/build/outputs/apk/release/app-release.apk` on the runner) — hosted in GitHub Actions run `51700991999`; **not copied into the workspace** because artifact-blob download returned `EOF` from this sandbox |
| Release APK SHA-256 | `88c939b757860d2c3e8b8939bf9ad7b92eac6efd743343f1be415cb0dde1e47a` |
| APK signing verification | `apksigner exit=0`, certificate SHA-256 `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b` (pinned repository **development key**, not Play production key) |
| Package / version / SDK | `com.jubersaleem.mobilegamingstreamer`, versionName `0.5.84`, versionCode `95`, `minSdk 29`, `targetSdk 36`, `compileSdk 36` |
| Alignment / native / DEX | `zipalign -c -P 16 4 exit=0`; ELF 16 KB check: **2 packaged 64-bit libraries PASS** (`arm64-v8a`, `x86_64`); ABIs `arm64-v8a, armeabi-v7a, x86, x86_64`; DEX 5 files, 277208 methods, 45069 classes (warning: one DEX at 65525/65536 method refs) |
| Release AAB path | **NOT PRODUCED** |
| Why no AAB | `app/build.gradle.kts` intentionally fails closed on `:app:bundleRelease` (refuses development-signed AAB). `:app:bundlePlayRelease` requires owner-supplied `MGS_PRODUCTION_KEYSTORE`, `MGS_PRODUCTION_KEYSTORE_PASSWORD`, `MGS_PRODUCTION_KEY_ALIAS`, `MGS_PRODUCTION_KEY_PASSWORD` pointing to a keystore outside the repo; none are available. Generating a fake/temporary upload key would produce a misleading identity and is not done. |
| Manifest & secrets | `aapt` badging and `scripts/verify_release_readiness.py` pass; no debug-only flags or test credentials in release config; no secrets/tokens committed; no Play publication. |

## E. Remaining thermal issues

**Actual source defects:** none confirmed remaining in the classic encoded-FPS actuator path after `43e0551`; extra-output protocol error now reports to its own checker (`7f53b86`). `SessionAdmission` threshold provenance and `DualOutputEngine` evidence boundary are documented explicitly (`7f53b86`); `PipelineRecording` already exports `appliedFps=NULL` (no codec readback claim), `lastSetterFps`, `encoderGroupAdmissionFpsCaps`, `localMonitorBudgetFps`, and measured workload FPS with `UNKNOWN` when unavailable.

**Honest boundaries / non-defects:**
- **H1 (UNKNOWN thermal admission):** missing readings stay `UNKNOWN`, never `SAFE`; verdict is `ADMITTED_UNVERIFIED` (not a safe claim), so lower-end devices without thermal sensors are not rejected outright while runtime governors remain active.
- **H2 (thresholds):** Android API-based readings are distinct from conservative engineering assumptions (battery proxy 430/450/480 deci-C, forecast 0.9/0.95, 62,208,000 px/s, 12,000 kbps, 10 s/120 s windows). **Device-calibrated measurements: NONE.**
- **H4 (dual codec readback):** `OutputPipeline.measuredFps()` counts real MediaCodec output buffers per generation (actual encoded FPS); live `MediaFormat.KEY_FRAME_RATE` remains at requested profile FPS and is **not** read back at runtime (unknown codec-format readback). Applied pacing cap is never reported as measured encoded FPS.
- **M4 correction:** prior audit's "unused `FOREGROUND_SERVICE_CAMERA`" was **incorrect** — `CAMERA` permission and `foregroundServiceType="mediaProjection|microphone|camera"` are used by Scene studio camera layers with a runtime permission check at `RtmpBroadcastService.kt:2544-2551`. No manifest change made.
- **WakeLock:** no WakeLock added; foreground service heartbeat (2 s handler, 5 s health check) is kept pending real background/interruption measurement.

**Missing device measurements (not source defects):** real 60→30/15 actual encoded and receiver FPS, thermal equilibrium/cooldown, 30 min / 1 h / 6 h endurance, multi-device threshold calibration, 16 KB runtime loading on a 16 KB Android device.

## F. Multistream acceptance

**Tested in source/static & CI:** shared `MultiRtmpStream` topology (one capture/encoder, independent primary/secondary/extra RTMP clients, per-destination lineage retirement), `DualRtmpStreamClient` independent retry, `StreamConnectionPolicy` bounded backoff and permanent-failure markers, `VideoBacklogPolicy`, TLS hostname/certificate verification (`VerifiedTlsTcpStreamSocket`, `TlsPeerHostnameVerifier`), invalid extra-output protocol callback, atomic pacing validation/rollback, `OutputPacingActuation` documented in-memory-only boundary.

**Untested (`DEVICE PENDING`):** every physical scenario in `docs/PHASE10_RELEASE_ACCEPTANCE_TEST_PLAN.md` — two simultaneous live destinations, different orientations, one destination disconnecting or becoming slow, thermal pressure during dual streaming, stopping one output without terminating the other, and full stop/immediate restart with receiver observation.

## G. CI evidence

| Run | Dispatch | Result | Notes |
| --- | --- | --- | --- |
| `51697051788` | `verify_only=true`, `skip_emulator=true` | **SUCCESS** (10m53s) | Compile/JVM/lint/scene render no failing JUnit XML; baseline at `43e0551` |
| `51699810282` | `release_verification_only=true` | **FAILED** (7m19s) | **Application/dependency defect**, not infrastructure: `libandroidx.graphics.path.so` (`androidx.graphics:graphics-path:1.0.1`) had `GNU_RELRO` end `0x6000` arm64 / `0x7000` x86_64, failing 16 KB RELRO attestation. APK built and signed (`5fbe6292...`); DEX WARNING 65525 method refs. |
| `51700991999` | `release_verification_only=true` | **SUCCESS** (8m43s) | At `eed5e07` after pinning `androidx.graphics:graphics-path:1.1.0`: `apksigner`, `zipalign`, `aapt`, lint, upstream integrity, **ELF 16 KB check PASS**, APK SHA-256 `88c939b7...`; DEX warning 65525 refs remains informational. |
| `51695629175`, `51694917152`, `51694467545` | historical `verify_only` | FAILED | Superseded by `cb80945`, `9eae71c`, `46e7ec6`, `43e0551` |
| `51628858810` and older Phase 03B runs | historical qualification | FAILED | Emulator/ADB infrastructure (`SmokeLaunchTest` empty failure, `device 'emulator-5554' not found`); **NOT PASSED**, workflow removed per owner choice, not restarted |
| `51571923042` | historical broad JVM | FAILED (1 flake) | `TcpTunneledSocketTest` timing flake; later clean JVM runs and `51697051788` passed; test not weakened |

Skipped/not executed: emulator instrumentation (`skip_emulator` or absent qualification workflow), full Play release build, `bundlePlayRelease`, physical-device tests. Local sandbox: 434 Python static tests pass (433 baseline + 1 new extra-output protocol assertion), 0 failures, 0 errors; 9 JVM-harness scripts remain `BLOCKED` locally (no JDK/Kotlin compiler).

## H. Changes made in this milestone

| Commit | Files | Reason | Tests |
| --- | --- | --- | --- |
| `7f53b86` | `capture/MultiRtmpStream.kt`, `capture/SessionAdmission.kt`, `capture/DualOutputEngine.kt`, `docs/YOUTUBE_ACCOUNT_CONNECT.md`, `scripts/test_multistream_hardening.py`, `docs/PHASE10_RELEASE_ACCEPTANCE_TEST_PLAN.md` | Report invalid extra-output protocol to its own `ConnectChecker`; document UNKNOWN/threshold provenance and dual-engine evidence boundary; correct OAuth scope wording and add SHA-256 + debug/release identity guidance; add physical acceptance plan | Local 434 static tests OK; `51699810282` release APK built (failed on dependency RELRO) |
| `eed5e07` | `app/build.gradle.kts` | Pin `androidx.graphics:graphics-path:1.1.0` to fix confirmed 16 KB GNU_RELRO failure in transitive `libandroidx.graphics.path.so` | `scripts.test_play_privacy_boundaries` + `scripts.test_play_signing_security` 22/22 OK; `51700991999` release verification **SUCCESS** |

## I. Remaining blockers preventing release

1. **Google OAuth error 10 (`OWNER ACTION REQUIRED`):** Android OAuth clients for `com.jubersaleem.mobilegamingstreamer` and `.debug` with the development SHA-1/SHA-256 above; YouTube Data API v3 enabled; consent screen/test users; real device sign-in and YouTube Live authorization not yet demonstrated.
2. **No production signing / no AAB (`OWNER ACTION REQUIRED`):** owner upload keystore outside the repo and Play App Signing enrollment required for `:app:bundlePlayRelease`; Play Console publication is not authorized.
3. **Device/receiver qualification `DEVICE PENDING`:** physical S25 Ultra + mid/lower-end runs per `docs/PHASE10_RELEASE_ACCEPTANCE_TEST_PLAN.md`; encoded/receiver FPS under thermal caps; audio continuity, multistream isolation, background/interruption, 16 KB runtime `getconf PAGE_SIZE=16384`.
4. **Play/privacy sign-off `OWNER ACTION REQUIRED`:** hosted privacy policy/contact, Data safety, Accessibility/FGS/sensitive-permission declarations, closed beta, DEX method-ref headroom warning (65525/65536 in one DEX) monitoring.

## J. Final verdict

**`BUILD-VERIFIED, DEVICE-QUALIFICATION REQUIRED`**

Justification: an actual release APK exists in CI with recorded SHA-256, verified development signature, zipalign/manifest/lint/16 KB ELF checks; `cb80945` and `43e0551` remain intact. AAB, production signing, Google OAuth registration/sign-in, and every physical-device/receiver/thermal acceptance item remain uncompleted. No claim of full production readiness, error-free behaviour, YouTube login success, or device qualification is made.
