# APK Install Failure Investigation — "App not installed"

Status: ROOT CAUSE NOT PROVEN. Static source/workflow/metadata investigation
COMPLETE; device-side verification PENDING. This remains an OPEN release
blocker until a hashed, verified APK installs successfully on a real device
or a defect is proven with logs.

## 1. Reproduction status

- NOT reproduced in this environment. No physical device (restricted: no
  device interaction; testing only after 7 PM UAE with explicit go-ahead),
  no emulator (no Android SDK/adb; SDK hosts unreachable from sandbox),
  and no obtainable APK bytes (every binary egress path is blocked —
  see §10). No install result was invented.
- User symptom (reported): previous APK installed successfully; after
  uninstalling it, the newer APK fails with Android's generic "App not
  installed." No `INSTALL_FAILED_*` code, no log, no screenshot captured yet.
- Most likely failing file: release asset `MobileGamingStreamer-0.5.23-release.apk`
  (54,987,878 B, downloadCount 3) from pre-release `v0.5.23-release.495`,
  built by workflow_dispatch run #495 (`44943416828`) on branch
  `arena/239daa25-mobilegamingstreamer` at K1's exact HEAD `0a304c3`.
  Alternative: the PR artifact ZIP (`MobileGamingStreamer-v0.5.23-release`,
  17,035,668 B) from run `44936948671`. WHICH file the user installed is
  UNCONFIRMED — needed evidence (§6).

## 2. Build and size comparison table

APK/artifact bytes could not be downloaded (all binary hosts blocked), so
SHA-256 values are UNOBTAINABLE from this sandbox. Sizes below are API-
reported ground truth (artifact ZIP bytes / release asset bytes):

| Build | Source | Run (event) | Artifact / asset | Size (B) |
|---|---|---|---|---|
| J1-era | `497a5ad` (arena) | #485 `44912750701` (dispatch) | release `.485` asset | 54,791,270 |
| J5 (last working) | `d893a0b` (arena) | `44928056649` (PR) | artifact `14715878704` | 17,015,256 |
| K1 | `0a304c3` (arena) | `44936948671` (PR) | artifact `14720136921` | 17,035,668 |
| K1 dispatch | `0a304c3` (arena) | #495 `44943416828` (dispatch) | release `.495` asset | 54,987,878 |
| K2 fix | `ad34aa9` (arena) | `44945757376` (PR) | artifact (same name) | 17,068,182 |
| K2 docs/HEAD | `38341c9` (arena) | `44946288984` (PR) | artifact `14723678513` | 17,068,164 |

- Correction: the "17,068,182 bytes for 38341c9" figure conflates two
  builds — 17,068,182 B is `ad34aa9`'s artifact, 17,068,164 B is
  `38341c9`'s. Both verified via API.
- Artifact ZIPs (~17 MB) are GitHub's compression of the ~55 MB APKs.
- Growth J5→K1 (+20,412 B) and K1→K2 (+32,496 B) is monotonic and
  proportionate to added Kotlin code. No size anomaly (no sudden
  megabytes, no truncation to a stub).
- Provenance proof that `.495` = K1 arena build (not main): tag/asset
  carry versionName `0.5.23` read from `app/build.gradle.kts` at build
  time; main at that time carries `0.5.9`/`versionCode 16`. Run metadata
  confirms head `0a304c3` on the arena branch. Quirk (metadata only): the
  `.485`/`.495` tag refs point at main HEAD `50efd87`, not at the built
  arena commits — tag placement does not affect APK bytes.
- Note: arena release runs are `pull_request` events, so they publish no
  GitHub Release (publish step is push/dispatch-gated); only manually
  dispatched runs (#485, #495, …) produce downloadable release assets.

## 3. Signing and manifest comparison

All claims in this section are proven from git (byte-level) + CI metadata:

- Identity (single source of truth for J5, K1, K2 — file identical):
  `applicationId com.jubersaleem.mobilegamingstreamer`, `versionCode 30`,
  `versionName 0.5.23`, `minSdk 29`, `targetSdk 36`, `compileSdk 36`.
- `app/src/main/AndroidManifest.xml`: byte-identical `d893a0b`→`38341c9`
  (empty `git diff`). Therefore permissions, components, `exported`
  attributes, and provider declarations are UNCHANGED across the
  working→failing boundary. No new component could be missing from the
  manifest (and no new component was added — §5).
- Signing: `debug-signing/debug.keystore` byte-identical `d893a0b`→`38341c9`.
  Release uses `signingConfigs.debug` (pinned repo key, not a Play key).
  BOTH pipelines run `apksigner verify --verbose --print-certs` plus a
  cert-digest match gate against the pinned key — the K1 and K2 APKs
  PASSED this gate in CI (a mismatch fails the run). Same certificate by
  construction and by CI verification.
- `isMinifyEnabled = false`: no R8/ProGuard rewrite in any of the three
  builds (proguard files are listed but inactive).
- Dependencies identical (same file): Compose BOM 2025.10.01,
  activity-compose 1.11.0, lifecycle-runtime-ktx 2.9.4, RootEncoder 2.8.1
  (pure-JVM AAR), junit (test-only). No `.so`/jniLibs in the repo.
- Gradle/AGP/Kotlin: `gradle-8.13` (workflow-pinned), JDK 17 Temurin,
  same build scripts (empty diff) — identical toolchain.

## 4. DEX and packaging analysis

- Static (proven): with minify off, DEX deltas are exactly the added
  Kotlin: K1 = 2 new pure files + 4 edited UI/prefs files; K2 = 1 new
  pure file + edits. No dependency, native-lib, resource, or asset change
  (all empty diffs). No multidex configuration exists or is needed at
  this size; method growth is in the hundreds, not tens of thousands.
- Prior byte-level comparison (accepted context, not re-verifiable here):
  same manifest/resource table/native libs, valid DEX headers/checksums,
  method refs below the DEX limit, both APKs passed CI signing checks.
  This sandbox CANNOT re-verify any byte-level claim (§10).
- Gradle→artifact chain (workflow-read, proven): `cp
  app-release.apk $APK_NAME`, then upload of the copy; release asset =
  the same renamed file. Byte-identical by construction — no repackaging,
  re-signing, or alignment step between Gradle output and upload. (A
  byte-equality attestation is now automated — §9.)
- Gaps found in CI (fixed in §9): `zipalign -c` was never explicitly
  checked (AGP aligns by default, but unverified); no SHA-256, no
  `aapt dump badging`, no DEX header/checksum verification, and none of
  the packaging evidence is API-visible (logs live on blocked blob
  storage; annotations only surface failures).

## 5. Source changes correlated with the first failing build

First failing build: K1 (`0a304c3`); last working: J5 (`d893a0b`).
Complete J5→K1 file list (10 files):

- Modified: `AppShell.kt`, `MainActivity.kt`, `SceneEditorPage.kt`,
  `scene/SceneConfig.kt` (4-line escape/unescape visibility widening)
- New: `scene/SceneCollections.kt`, `scene/SceneCollectionStore.kt`
  (pure Kotlin, zero Android imports)
- Tests: `scene/SceneCollectionTest.kt` (JVM-only, never packaged)
- Docs-only: `K0_ARCHITECTURE_AUDIT.md`, `K1_SCENE_COLLECTIONS.md`, `ROADMAP.md`

K1→K2 delta is the same shape (UI/prefs/pure-registry Kotlin + tests + docs).

- Packaging-filter diff (`AndroidManifest.xml`, all `*.gradle.kts`,
  `gradle.properties`, `gradle/`, `proguard-rules.pro`, `debug-signing/`,
  `.github/`, `scripts/`, `res/`, `assets/`, `jniLibs/`): EMPTY for both
  J5→K1 and K1→K2.
- No new Activity/Service/Provider/Receiver/permission/native-lib/
  dependency/R8-rule/workflow-step exists anywhere in the correlated
  delta. There is NO candidate source change that can affect
  PackageManager install verdicts through any known mechanism.
- Android/Compose code excluded from the JVM harness (reviewed): K1/K2
  UI edits are state-threading + existing clay components; no new
  manifest-registered component, no `exported` change, no new permission
  use, no content-provider authority. A runtime bug here could crash the
  app — it cannot produce "App not installed".

## 6. Failure code and logs

NONE obtainable. Exact missing evidence, in order of diagnostic value:

1. The precise file the user installed (release asset vs artifact ZIP,
   byte size on disk) and its SHA-256.
2. The exact PackageManager result — `adb install` output
   (`INSTALL_FAILED_*` + exception), or Settings installer detail.
3. Device model + Android version + installer app (Files/Chrome/Package
   Installer) + available storage.
4. `adb logcat` around the install attempt (PackageManager/ART lines).
5. APK bytes for independent verification (blocked in sandbox).

## 7. Root cause

NOT PROVEN. Stated precisely: after a complete static investigation,
there is no evidence of a code-introduced install defect, and the
correlated J5→K1 delta contains no change capable of altering install
behavior (same manifest, certificate, SDK levels, dependencies,
toolchain, packaging steps; CI `apksigner verify` green on the failing
build). No signing key, versionCode, applicationId, package-config, or
K1/K2 change was made to chase this symptom, and none is warranted by
current evidence. No rollback (rollback would destroy tested work to
fix a cause located outside the delta).

## 8. Ranked hypotheses

1. Corrupt/incomplete user-side file (MODERATE — highest ranked).
   "App not installed" immediately after an uninstall, with identical
   identity/cert/SDKs, is the textbook symptom of a damaged APK: truncated
   55 MB download, flaky blob/asset transfer, incomplete artifact-ZIP
   extraction, or a ZIP installed as APK. Supporting: downloadCount 3
   suggests repeated attempts; NO published SHA-256 exists for the user
   to check against; artifact-ZIP path requires manual extraction.
   Decisive test: re-download + SHA-256 compare (§9 publishes hashes).
2. Device/installer-environment cause (MODERATE-LOW). Stale
   `/data` remnant after uninstall, "Install unknown apps" not granted
   to the downloading app, insufficient storage, Play ProtectBlock,
   work-profile installer, or OEM installer quirk. Needs §6 items 2–4.
3. Wrong-file / wrong-build confusion (LOW-MODERATE). Several
   near-identical `0.5.23-release` files exist (PR artifacts per commit
   + dispatch assets `.485`/`.495` with same filename but different
   commits). Needs §6 item 1.
4. Real APK-byte defect — DEX/ART verify, signing-block, alignment
   (LOW). Against: CI `apksigner verify` passed on the exact failing
   build; prior byte comparison clean; zero packaging-surface delta.
   Promotable ONLY by ART/PackageManager logs (§6 item 2/4).
5. Target-SDK / OS-version interaction (LOW). `targetSdk 36` does not
   block installs on older devices; `minSdk 29` is explicit and
   unchanged. Needs device Android version to fully exclude.

## 9. Corrective action and regression-prevention plan

Proven working (commit `a0bfa87`, release run `44948178896` SUCCESS —
first API-visible packaging evidence ever captured for this repo):

- APK SHA-256 `0c8eaec8327ab19f4189ac7704e298538cabea81f777dc14e8a785032b54c098`
- `apksigner exit=0`, signer cert digest
  `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b`
- `zipalign -c 4` exit=0; upload-copy byte equality True
- `aapt`: `package: name='com.jubersaleem.mobilegamingstreamer'
  versionCode='30' versionName='0.5.23' ... sdkVersion:'29'
  targetSdkVersion:'36'`
- DEX integrity VERIFIED in CI (magic + adler32 + SHA-1 per file —
  the gate hard-fails otherwise): 3 files, 194,786 method refs total,
  34,911 classes. The app is natively multidex (minSdk 29 needs no
  legacy multidex lib); the 64K limit applies PER classesN.dex, so the
  first-run "exceeds 60000" warning was a totals-vs-per-dex threshold
  bug — fixed to warn on max-per-dex (follow-up commit).
- Note: Development CI `44948175727` also SUCCESS, but its `validate`
  job SKIPS while PR #2 is open (by design: it defers to the release
  workflow's PR run). The release-build PR run is the substantive
  gate on this branch (unit tests + lint + build + attestation).
- Second data point (K3 commit `3c3397f`, release run `44950997718`
  SUCCESS): SHA-256
  `637be5c2f8edde36b3bb029577b3924b464a005210ed00b159314d33702181a2`,
  same signer cert, zipalign PASS, byte equality True, DEX verified
  (3 files, max 65,177 refs/dex — under the 65,536 hard limit; the
  corrected per-dex warning now fires truthfully as informational).
  Two consecutive commits, same identity, zero packaging verdicts —
  the "APK bytes are defective" hypothesis stays LOW.

Implemented (this repo):

- `scripts/packaging_attestation.py` + workflow wiring (both pipelines):
  per-build attestation of the release APK — SHA-256, size,
  `apksigner verify` (scheme matrix + cert digest), `zipalign -c`,
  `aapt dump badging` package/SDK lines, DEX header magic + adler32
  checksum + method/class counts (pure-python DEX parse, no extra
  tools), and Gradle-output-vs-uploaded-file byte equality. Results go
  to the step summary AND `::notice` annotations, which are API-visible
  without log download — so the next install investigation has
  packaging evidence even when blob egress is blocked. Hard-fails the
  build on: apksigner reject, zipalign fail, DEX magic/checksum/
  signature fail, byte mismatch. Warns (no fail) when any single
  classesN.dex exceeds 60,000 method refs (64K limit is per-DEX).
- `scripts/check_duplicate_imports.py` + workflow wiring (both
  pipelines): fails fast on duplicate Kotlin imports — the exact
  CI-only failure class that split K1 (`c6fa87e`) and K2 (`e057ce0`)
  releases, now caught with a clear message in both pipelines.
- APK SHA-256 appended to release notes on publish (push/dispatch path),
  so users can verify downloads (Hypothesis 1 test).

Policy (unchanged): no versionCode bump, key change, id change, or
rollback without a diagnosed cause. A versionCode increment is not a
diagnosis and is explicitly rejected as a "fix".

User-side (requires explicit go-ahead; device rules apply): confirm
which file was installed + its on-disk size; re-download the release
asset; compare SHA-256 against the published value; if it still fails,
capture device model, Android version, and `adb install` output.

Blocker exit criteria: a SHA-verified APK from a green exact-HEAD CI
installs cleanly on the user's device (device validation), or logs
prove a specific defect that is then fixed + regression-gated.

## 10. Proven vs unverified

Statically PROVEN (git byte-diffs + workflow source + CI metadata):

- Zero manifest/build/signing/dependency/toolchain/packaging changes
  across J5→K1→K2 (empty diffs on the full packaging filter).
- Same applicationId/versionCode/versionName/minSdk/targetSdk/compileSdk
  at all three commits (single identical file).
- Release uses the pinned in-repo debug key with minify off; no R8, no
  native libs, no new components/permissions.
- K1/K2 APKs passed CI `apksigner verify` + cert-match gates; the
  `a0bfa87` APK additionally has recorded SHA-256, zipalign PASS,
  aapt identity, upload byte-equality, and CI-verified DEX
  headers/checksums/signatures (3 DEX files, multidex).
- `.495` asset provenance = arena K1 HEAD `0a304c3` (versionName proof +
  run metadata); `.485` asset = arena `497a5ad`.
- Artifact size progression sane (17,015,256 → 17,035,668 → 17,068,164 B).
- Gradle-output→upload byte identity by construction (`cp`, no rework).

NOT verifiable from this sandbox (blocked egress — all attempted):

- `gh run download` (artifacts): `blob.core.windows.net` → EOF.
- Release asset download (browser URL, API octet-stream, `gh release
  download`): `release-assets.githubusercontent.com` → EOF/SSL fail.
- CI step logs: same blob storage → EOF (standing sandbox limitation).
- Emulator/PM install: no SDK/adb/emulator images; SDK hosts unreachable;
  `androguard`-style parsing available on PyPI but useless without bytes.
- Device install: prohibited without explicit user go-ahead.

Bottom line: every static check passes; the correlated delta cannot
explain the symptom; the most probable causes are transfer/file or
device-environment issues requiring the §6 evidence. The new CI
attestation guarantees the NEXT investigation starts with API-visible
packaging facts instead of zero byte-level evidence.
