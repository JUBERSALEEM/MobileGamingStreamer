# Phase 06 — Production signing and Android App Bundle (AAB)

Starting HEAD: `6c30ecd40d3c877d76800bcd35478905253cc777` ("Harden Phase 05 CI toolchain, Robolectric pre-cache, and release asset integrity"), branch `arena/5d8f3871-mobilegamingstreamer`. Global CI freeze remained active: **no GitHub Actions run, dispatch, rerun, APK/AAB publication, GitHub release, or Play Console change**. No production keystore was created, generated, overwritten, or inspected; no signing secret was printed, logged, transmitted, or stored.

## 1. Initial audit — gap matrix (COMPLETE / PARTIAL / MISSING / BLOCKED)

| Area | Status | Evidence at starting SHA |
|---|---|---|
| Application ID / namespace / version metadata | **COMPLETE** | `app/build.gradle.kts`: `namespace = "com.jubersaleem.mobilegamingstreamer"`, `applicationId = "com.jubersaleem.mobilegamingstreamer"`, `versionCode = 93`, `versionName = "0.5.82"`, `minSdk = 29`, `targetSdk = 36`, `compileSdk = 36`; `CHANGELOG.md` `## 0.5.82-dev`; `StudioStatus.MgsVersionName = "0.5.82"`. Verified by `scripts/verify_release_readiness.py`. |
| Development/debug signing | **COMPLETE** | `signingConfigs["debug"]` uses checked-in `debug-signing/debug.keystore` (`android` / `androiddebugkey`). Public cert SHA-256 `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b` pinned in `release-verification.yml`, `android-build.yml`, and historical evidence. `debug` build type applies `.debug` / `-debug` suffixes. |
| Existing keystore / credential-loading paths | **PARTIAL → FIXED for production** | Previously only the checked-in development keystore and hardcoded dev password existed; no protected environment-variable path for production credentials. `*.jks` and `*.keystore` are gitignored; `debug-signing/debug.keystore` is the only tracked keystore. Phase 06 adds env-only `signingConfigs["production"]`. |
| Gradle build types / product flavors | **PARTIAL → FIXED** | `debug` and `release` only; no product flavors. `release` was intentionally assigned `signingConfigs["debug"]` (documented development-installable release, **not** a Play identity; master audit finding R02 BLOCKER). Phase 06 adds a distinct `playRelease` build type with production signing and `matchingFallbacks` to library `release` variants. |
| APK packaging | **COMPLETE (development APK)** | `assembleDebug`, `assembleRelease`, `apksigner`, `zipalign -c -P 16 4`, `aapt` badging, DEX header/method checks, ABI inventory, ELF64 16 KB alignment and upload-copy byte equality via `scripts/packaging_attestation.py` + `scripts/verify_native_pages.py`. No `abiFilters` (all dependency ABIs preserved). |
| AAB packaging | **MISSING → FIXED at configuration/source level** | No `bundle*` task, AAB build type, AAB naming/verification or Play upload configuration existed. Phase 06 adds `:app:bundlePlayRelease`, forbids dev-signed `:app:bundleRelease`, and adds AAB verification logic. **AAB generation is BLOCKED locally** (no Android SDK/Gradle/bundletool). |
| AGP / Gradle / Kotlin / JDK | **COMPLETE (source audit)** | AGP 8.13.2, Kotlin 2.2.20, Gradle 8.13 (CI `setup-gradle@v4`, no wrapper), Temurin JDK 17, Java/Kotlin JVM target 17. |
| Native library / ABI packaging | **PARTIAL** | No `abiFilters` or ABI splits; 16 KB ELF64 checks exist in `verify_native_pages.py` for `arm64-v8a` and `x86_64`, and DEX method-ref headroom warnings exist in `packaging_attestation.py` (historically ~65,524/65,536 refs in one DEX). AAB per-ABI splits and 16 KB device behavior remain **BLOCKED / DEVICE PENDING**. |
| Release workflows / attestation | **COMPLETE (unchanged)** | `release-verification.yml` (`workflow_dispatch` + `workflow_call`) builds/lints dev-signed `assembleRelease` and asserts the development certificate; `android-build.yml` publishes only a development-signed prerelease APK with SHA-256 round-trip verification (Phase 05). No workflow changes in Phase 06 under CI freeze. |
| Signing documentation / secret assumptions | **PARTIAL → DOCUMENTED** | `docs/PLAY_PUBLISH_AUDIT.md`, `docs/RELEASE_READINESS.md`, `docs/YOUTUBE_ACCOUNT_CONNECT.md`, `docs/S25_ULTRA_HANDOVER_CHECKLIST.md` and `docs/master-readonly-audit-2026-11-25/CRITICAL-FINDINGS.csv` (R02 BLOCKER) identified the public development key and requested an owner-controlled signing/upload plan; no env-var contract or Play App Signing procedure existed. Now documented below. |
| Accidental development signing of production builds | **PARTIAL → FIXED** | Previously `release` pointed at `signingConfigs["debug"]`. Now `playRelease` is the only production variant and is bound exclusively to `signingConfigs["production"]`; `:app:bundleRelease` fails closed; missing production credentials fail closed with a non-secret error. |
| Secret leakage through Gradle logs, outputs, Git history | **PARTIAL → CONTROLED** | Production values are read only from environment variables, never `-P`/`gradle.properties`, never printed by build scripts or verification output; `scripts/verify_play_signing.py` redacts credential values and PEM headers. Gradle configuration cache must be disabled for production signing (`--no-configuration-cache`). Git history was not rewritten; `debug-signing/debug.keystore` remains the only tracked keystore. |
| Google Play App Signing state | **USER ACTION REQUIRED / UNVERIFIED** | No Play Console access, no production upload key, no enrolled app signing key, no OAuth client registration for a production signing SHA-1. |

## 2. Production signing architecture

```
Development / test (unchanged)
  signingConfigs["debug"]    -> debug-signing/debug.keystore (public repo key)
    buildTypes["debug"]      -> .debug suffix, -debug versionNameSuffix
    buildTypes["release"]    -> installable development APK, cert 9d385472...
                                CI release-verification.yml / android-build.yml

Production / Play (Phase 06, fail-closed)
  signingConfigs["production"] -> env vars only:
      MGS_PRODUCTION_KEYSTORE               (absolute path OUTSIDE repo)
      MGS_PRODUCTION_KEYSTORE_PASSWORD
      MGS_PRODUCTION_KEY_ALIAS
      MGS_PRODUCTION_KEY_PASSWORD
    buildTypes["playRelease"] -> signingConfigs["production"]
                                 same applicationId / versionCode / versionName
                                 no .debug suffix, not debuggable, minify=false,
                                 matchingFallbacks = ["release"]
                                 tasks: :app:bundlePlayRelease, :app:assemblePlayRelease

  Guard (gradle.taskGraph.whenReady):
    - :app:bundleRelease  -> GradleException (refuse dev-signed AAB)
    - any :app:*PlayRelease task -> require all four env vars + absolute
      external non-empty keystore; otherwise GradleException naming only
      variable names / generic path requirements. No credential values logged.
```

- **No fallback:** `playRelease` never references `signingConfigs["debug"]`; ordinary development builds (`assembleDebug`, `assembleRelease`, `:app:signingReport`, unit tests, lint) never require production env vars.
- **Release instrumentation:** `isMinifyEnabled = false` and `isShrinkResources = false` are deliberately **preserved** for `playRelease`. Enabling R8/resource shrinking is a separate, reviewed change requiring full keep-rule validation (it must not be switched on merely to pass a build); lint, tests, DEX and native-page checks remain unchanged.
- **Native ABI policy:** no `abiFilters` added; AAB packaging produces per-ABI splits from the same dependencies and native 16 KB/ABI checks remain governed by `scripts/verify_native_pages.py` and `scripts/packaging_attestation.py`.
- **Artifact naming:** Gradle's deterministic output is `app/build/outputs/bundle/playRelease/app-playRelease.aab`; the documented canonical distribution name is `MobileGamingStreamer-0.5.82-93-playRelease.aab` (copy without modifying bytes; record SHA-256). APK outputs for existing workflows are untouched.

## 3. Google Play App Signing and upload-key relationship — **USER ACTION REQUIRED**

- With **Google Play App Signing**, Google manages the **app signing key** used to sign APKs delivered to users. You keep an **upload key** (private, owner-controlled) used to sign the AAB you upload. Play verifies the AAB against the registered upload certificate.
- **Do not assume App Signing is enabled or that a package exists in Play Console.** This is **USER ACTION REQUIRED**, **UNVERIFIED**.
- If an existing Play app already has an app signing key lineage, the upload key must be enrolled/reset according to Play Console's instructions; never replace an existing key without explicit owner authorization.
- The currently pinned development certificate (`9d385472...`) is public and **must not** be used as either an upload key or an app signing key.
- The existing Google Cloud OAuth client fingerprints in `docs/YOUTUBE_ACCOUNT_CONNECT.md` (`FB:37:E9:...`, development certificate) will **not** match a new production upload/Play app signing certificate. Registering the production SHA-1/SHA-256 with Google Cloud / YouTube API credentials is **USER ACTION REQUIRED**.

### Secure upload-key generation (owner action; do not run in this repository)
1. On a trusted, encrypted machine, choose a filesystem path **outside** this repository (e.g. an encrypted password-manager vault or hardware-backed secure store), and a unique alias.
2. Generate a 4096-bit RSA upload key with `keytool` using interactive password prompts or `-storepass:env MGS_PRODUCTION_KEYSTORE_PASSWORD` / `-keypass:env MGS_PRODUCTION_KEY_PASSWORD` so passwords never appear in shell history or process arguments:
   ```
   keytool -genkeypair -v \
     -keystore "$MGS_PRODUCTION_KEYSTORE" \
     -alias "$MGS_PRODUCTION_KEY_ALIAS" \
     -keyalg RSA -keysize 4096 -validity 10000
   ```
   Set the four environment variables in a protected shell session before running; never paste them into chat or commit them.
3. Record only the **public** certificate fingerprint (SHA-256 / SHA-1) in `docs/` or your secure notes:
   ```
   keytool -list -v -keystore "$MGS_PRODUCTION_KEYSTORE" \
     -alias "$MGS_PRODUCTION_KEY_ALIAS" \
     -storepass:env MGS_PRODUCTION_KEYSTORE_PASSWORD | grep -E 'SHA256:|SHA1:'
   ```
4. **Backup/recovery (owner action):** store an encrypted copy of the keystore and credentials in at least two independent, access-controlled offline locations (e.g. encrypted vault + sealed offline backup). Losing the upload key requires a Play Console upload-key reset (identity verification and possible 12-month waiting periods depending on Play's current policy); losing the app signing key enrollment state is far more serious. Never email, chat, or commit the keystore or passwords.

### Required environment variables (names only — no values)
| Variable | Meaning |
|---|---|
| `MGS_PRODUCTION_KEYSTORE` | Absolute path to the owner-controlled upload keystore, outside this repository |
| `MGS_PRODUCTION_KEYSTORE_PASSWORD` | Keystore password |
| `MGS_PRODUCTION_KEY_ALIAS` | Upload key alias |
| `MGS_PRODUCTION_KEY_PASSWORD` | Key password |

Configure these in your local protected environment (or, later, as protected CI secrets under an owner-approved production workflow — **not** added under this phase's CI freeze). Do **not** put them in `gradle.properties`, shell rc files committed to Git, `-P` flags, or workflow logs.

### Local production AAB build procedure (once credentials are configured)
```
export MGS_PRODUCTION_KEYSTORE=/absolute/path/outside/repo/upload.jks
read -rsp 'Keystore password: ' MGS_PRODUCTION_KEYSTORE_PASSWORD; export MGS_PRODUCTION_KEYSTORE_PASSWORD
read -rsp 'Key alias: ' MGS_PRODUCTION_KEY_ALIAS; export MGS_PRODUCTION_KEY_ALIAS
read -rsp 'Key password: ' MGS_PRODUCTION_KEY_PASSWORD; export MGS_PRODUCTION_KEY_PASSWORD

gradle :app:bundlePlayRelease --no-daemon --no-configuration-cache --console=plain
cp app/build/outputs/bundle/playRelease/app-playRelease.aab \
   MobileGamingStreamer-0.5.82-93-playRelease.aab
sha256sum MobileGamingStreamer-0.5.82-93-playRelease.aab
```
`--no-configuration-cache` prevents Gradle from serializing signing configuration. Do not add `--info`/`--debug` when signing, and never paste full build logs containing signing configuration into public issues.

### Verification procedure
```
python3 scripts/verify_play_signing.py --source          # source separation + secret scan
python3 scripts/verify_play_signing.py --source \
    --apk <built-apk> --expected-cert <PUBLIC_PROD_SHA256> --expect-production
python3 scripts/verify_play_signing.py --source \
    --aab MobileGamingStreamer-0.5.82-93-playRelease.aab --expected-cert <PUBLIC_PROD_SHA256>
```
- **APK verification (APK Signature Schemes):** require `ANDROID_HOME` with `build-tools` (`aapt`, `apksigner`). `aapt dump badging` checks package identity/versionCode/versionName/min-target SDK; `apksigner verify --verbose --print-certs` checks APK signature schemes and reports the signer certificate SHA-256; plus SHA-256, ABI inventory and ELF64 16 KB alignment.
- **AAB verification (JAR upload signature — NOT `apksigner`):** an AAB is a JAR signed with the upload key, so `apksigner` is not used for AAB signatures. `verify_play_signing.py --aab` requires:
  1. **Signature metadata and cryptographic per-section coverage.** `META-INF/MANIFEST.MF`, `META-INF/*.SF` and matching `.RSA`/`.DSA`/`.EC` signature blocks must exist. The byte-preserving `JarManifest` parser identifies the main section and each named section while retaining **exact raw bytes** (CRLF/LF endings, RFC822 continuation lines, section-ending blank lines); it rejects malformed, unterminated, duplicate or ambiguous section structures. For every non-metadata AAB payload entry (e.g. `BundleConfig.pb`, `base/...`), **every present supported payload digest attribute** (`SHA-256-Digest`, `SHA1-Digest`) is validated against the actual ZIP entry bytes — if both are present, both must match; a mismatch or malformed Base64 in either produces **FAILED**. Any unsupported attribute ending in `-Digest` (excluding `-Digest-Manifest`) is also rejected, even when a supported digest is valid; unrelated non-digest metadata attributes are ignored. At least one supported payload digest must be present. Coverage by an `.SF` file is accepted only through either:
     - a **whole-manifest digest** (`SHA-256-Digest-Manifest` or `SHA1-Digest-Manifest`) matching the exact original `META-INF/MANIFEST.MF` bytes, or
     - a **per-section digest** (`SHA-256-Digest` or `SHA1-Digest`) in that same `.SF` section matching the exact raw bytes of the corresponding `MANIFEST.MF` named section (including its terminating blank line and continuation lines).
     Digest comparison uses strict base64 decoding (`validate=True`) and constant-time byte comparison. A matching section *name* alone never counts as coverage. Each `.SF` file is validated independently and must have a matching signature block; multiple `.SF` files are never merged, and any invalid `.SF` file's coverage is rejected. Missing, unsupported, mismatched or forged digests, missing corresponding manifest sections, malformed sections, and tampered payloads all produce **FAILED**.
  2. **JDK `jarsigner -verify -verbose -certs <aab>`** must exit 0 and report `jar verified`, with **no** unsigned-entry or incomplete-integrity warning across JDK phrasing variants (e.g. `"This jar contains unsigned entries which have not been integrity-checked."`, `"unsigned entry"`, `"not integrity checked"`, `"entries not listed in manifest"`, `"partially signed"`, `"missing signature"`, `"without a signature"`), nor invalid-signature/tamper diagnostics. A valid signature on part of an AAB does **not** imply the unsigned remainder was integrity-checked; partial coverage is always rejected. Self-signed upload certificates and untrusted-chain warnings are **allowed** — the upload key's chain is not expected to be in a public trust store.
  3. **`keytool -printcert -jarfile <aab>`** extracts the **actual** signer certificate SHA-256 fingerprint (exactly one signer identity required; never inferred from a keystore filename or Gradle configuration), compared against `--expected-cert` when provided.
  4. `bundletool validate --bundle=<aab>` and successful `bundletool dump manifest --node={package,versionCode,versionName}` via `java -jar "$BUNDLETOOL_JAR"`, requiring non-empty, parseable exact values `com.jubersaleem.mobilegamingstreamer`, `0.5.82`, `93`. Any failed command, empty/malformed output, or mismatch is **FAILED**, never a successful check. `java` is resolved from `MGS_JAVA`, `JAVA_HOME/bin/java`, or `PATH`.
  5. An ambiguous or incomplete verification result is **FAILED**, never **COMPLETE**.
- **BLOCKED behavior:** if `jarsigner`/`keytool` or `BUNDLETOOL_JAR`/`java` are missing, the check returns **BLOCKED** with a clear explanation and a nonzero exit status — never **COMPLETE**. Diagnostics are redacted before display: complete PEM private-key blocks (RSA, EC, OPENSSH, DSA, generic `PRIVATE KEY`, `ENCRYPTED PRIVATE KEY`) are removed as a single unit including header, multiline body and footer; standalone PEM headers and active environment secret values are also redacted, while surrounding ordinary diagnostic text is preserved.
- **Regression tests vs real verification:** `scripts/test_aab_verification.py`, `scripts/test_aab_signature_coverage_and_redaction.py`, and `scripts/test_play_signing_security.py` construct real temporary archive/JAR digest fixtures (with OpenSSL-generated non-production X.509 certificates where needed) and mock only `jarsigner`, `keytool`, `java`/`bundletool` and `apksigner` to test fail-closed coverage logic and redaction. Coverage cases include valid whole-manifest digests, valid per-section SHA-256/SHA-1 digests without whole-manifest coverage, continuation lines, CRLF/LF, missing/incorrect/swapped digests, post-generation manifest modification, missing/malformed/duplicate sections, and multiple `.SF` files with one invalid. Payload-digest cases A–K cover SHA-256-only, SHA-1-only, both valid, one of both incorrect, unsupported digest alone or alongside a supported digest, malformed Base64, missing digest, tampered payload bytes, and one invalid entry among multiple entries (**43 focused tests passed, 0 failed** at the final local check). These are **local test-fixture logic verification only**, not verification of a real production signed AAB; real AAB verification remains **BLOCKED** until a real AAB and the JDK/bundletool are available.
- Any certificate fingerprint printed is public; private keys and passwords are never printed.

### Key rotation and recovery considerations
- **Upload key compromise/loss:** generate a new upload key, record its public fingerprint, and use Play Console's upload-key reset flow (identity/owner verification); until completed, old upload credentials cannot publish updates. No keystore overwrite in this repository.
- **App signing key rotation:** Play-managed app signing keys can be rotated in Play Console; this does not replace the upload key. Existing installed users must remain on the same app signing lineage, and Google OAuth/YouTube API credentials must include the active signing SHA-1/SHA-256.
- **Existing installed development APKs:** they are signed by the public development certificate and cannot be upgraded in-place by a Play-signed app (different signing lineage); the user must uninstall/reinstall, and provider/OAuth credentials pinned to the old SHA-1 need separate handling.

## 4. Blocked work and exact user actions

**BLOCKED locally:** Android SDK/Gradle 8.13/bundletool/JDK signing tools unavailable → no `:app:bundlePlayRelease` build, no production APK/AAB signing, no `apksigner` (APK) or `jarsigner`/`keytool`/`bundletool` (AAB) verification of a real artifact, no 16 KB device test. Under global CI freeze, no production AAB CI job or attestation workflow was added or executed.

**USER ACTION REQUIRED:**
1. Securely generate the production upload keystore outside this repository and back it up (Section 3).
2. Configure the four `MGS_PRODUCTION_*` environment variables locally (or as protected secrets only when you later authorize a production CI workflow).
3. Confirm in Google Play Console whether the app/package and Google Play App Signing are enabled, and enroll/verify the upload-key certificate; do not assume any existing Console state.
4. Register the production upload/Play app signing SHA-1/SHA-256 with your Google Cloud OAuth client and YouTube API project before relying on Google chat/Direct in production.
5. Perform final consolidated CI qualification when you explicitly authorize it (Phase 05 and Phase 06 qualification remain pending).

Phase 07 was **not started**. Production signing status: **CONFIGURED (source), NOT EXECUTED**. AAB generation/verification: **BLOCKED**. Google Play App Signing: **USER ACTION REQUIRED / UNVERIFIED**.
