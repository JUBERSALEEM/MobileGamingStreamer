# Phase 08 — Native library and Android 16 KB page-size compatibility

**Status: IMPLEMENTATION COMPLETE / QUALIFICATION BLOCKED (no 16 KB PASS claimed).**
Branch `arena/5d8f3871-mobilegamingstreamer`; Phase 08 baseline HEAD verified from live remote and locally as `d5f8fab2715cebbf3fa16c5efbb2a46b731cd71e` (equal to live remote before edits; clean worktree, no PR). Final ZIP alignment correction starting HEAD verified as `2b96ac4d3f8bc0c07eed27d44d93c7cc08814092`; see §6.1. Phase 08 is the final workstream of this session; no Phase 09+ work was started.

**Authoritative sources:** [Android Developers — Support 16 KB page sizes](https://developer.android.com/guide/practices/page-sizes) (chunks 0–4 fetched 2026-12-15) and [Android Developers — zipalign](https://developer.android.com/tools/zipalign) (fetched for the final ZIP alignment correction). Google Play requires apps targeting Android 15 (API 35)+ to support 16 KB memory page sizes on 64-bit devices; the current official page states that starting **February 1, 2027** updates without 16 KB support cannot be released. This app has `targetSdk = 36`, so the requirement applies to it **if** any packaged native code is present directly or via an SDK/AAR. Java/Kotlin-only apps (including all Java/Kotlin libraries) already support 16 KB, but that must be established from the *resolved* artifact set, not assumed from a dependency's source tree.

---

## 1. Scope, constraints and evidence standard

- Preserved Phase 06 and Phase 07 implementation-complete/qualification-pending gates; Phase 08 does **not** mark Google Play readiness complete.
- Global **CI FREEZE** observed: no CI run, `workflow_dispatch`, rerun, hosted build, APK/AAB generation, production signing credentials, workflow modification or disablement.
- Four separate requirements are kept distinct throughout (ELF PT_LOAD alignment, GNU_RELRO page-boundary compliance, ZIP/APK/AAB 16 KB packaging alignment, and runtime loading on a real 16 KB Android system). A static ELF PASS is **never** treated as a runtime or Play certification.
- No false PASS: anything not actually observed in a built artifact or on a 16 KB device is `UNKNOWN`, `BLOCKED`, `NOT APPLICABLE FOR IN-REPO FILES`, or `NOT VERIFIED`.

## 2. Stage 1 — Complete in-repo native inventory (exact paths and hashes)

Recursive repository search for `*.so`, `*.a`, `*.o`, `*.dll`, `*.dylib`, `*.elf`, `*.apk`, `*.aab`, `*.apks`, `CMakeLists.txt`, `*ndk*`, `Android.mk`, `Application.mk`, `*.cmake`, `consumer-rules.pro` found:

| Category | Count | Exact paths | SHA-256 / ABI / ELF class / machine / PT_LOAD / SONAME / build ID / NEEDED |
| --- | --- | --- | --- |
| Packaged-ready ELF shared objects (`.so`) | **0** | none | **NOT APPLICABLE** (no in-repo `.so` files exist) |
| Native static archives/objects (`.a`, `.o`) | **0** | none | **NOT APPLICABLE** |
| Native build configs (CMake, ndk-build, prefab, JNI) | **0** | none | **NOT APPLICABLE** |
| Existing built APK/AAB/APKS artifacts | **0** | none | **NOT APPLICABLE** |
| ProGuard rules (comment-only, no native rules) | 1 | `app/proguard-rules.pro` | `30966d00c351831e36cc02191a3ca7b02858afaac3eb5aeb7b501d5888103d55` (non-native config; no ELF metadata) |
| Source/build config files inspected (evidence anchors) | 9 | `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, all four library `build.gradle.kts` | SHA-256 recorded in §11; these are text configs, not ELF binaries |

Native binary inventory columns (path, SHA-256, ABI, ELF class, ELF machine, PT_LOAD `p_align`, SONAME, GNU build ID, `DT_NEEDED`) are therefore **NOT APPLICABLE for in-repo files** and **UNKNOWN / BLOCKED for resolved dependencies** (§3). No in-repo ELF alignment, RELRO, SONAME, build ID or dependency row is fabricated.

Exact `find` command (reproducible):
`find . -path ./.git -prune -o -type f \( -name '*.so' -o -name '*.a' -o -name '*.o' -o -name '*.dll' -o -name '*.dylib' -o -name '*.elf' -o -name '*.apk' -o -name '*.aab' -o -name '*.apks' -o -name 'CMakeLists.txt' -o -name '*ndk*' -o -name 'Android.mk' -o -name 'Application.mk' -o -name '*.cmake' -o -name 'consumer-rules.pro' \) -print` → only `./app/proguard-rules.pro`.

## 3. Stage 1 — Resolved dependency and published AAR native surface: UNKNOWN / BLOCKED

- Direct source-visible dependency surface (Gradle declarations, not resolved artifacts):
  - `com.github.pedroSG94.RootEncoder:common|rtsp|srt|udp|whip:2.8.1` (via `rootencoder-encoder` and `rootencoder-library`), with `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2`, Ktor network/TLS, BouncyCastle `bcprov`/`bctls`/`bcpkix`, `androidx.annotation`.
  - `com.google.android.gms:play-services-auth:20.7.0`; `io.grpc:grpc-okhttp|grpc-stub|grpc-protobuf-lite:1.75.0`; `com.google.protobuf:protobuf-javalite:4.31.1`; AndroidX / Compose BOM `2025.10.01`; coroutines `1.10.2`; test-only Robolectric `4.17`, Roborazzi `1.79.0`, JUnit `4.13.2`, MockWebServer `4.12.0`.
- `api.github.com` tree of `pedroSG94/RootEncoder` tag `2.8.1` (6,741 entries, `truncated: false`) contains **no** `.so`, `.aar`, `.jar` (except `gradle/wrapper/gradle-wrapper.jar`), `.cmake`, CMake/NDK/JNI/`Android.mk` files. All six consumed module `build.gradle.kts` files (`common`, `encoder`, `rtsp`, `srt`, `udp`, `whip`) declare AGP Android library plugins, Kotlin/coroutines, Ktor/BouncyCastle/annotations, and `singleVariant("release")` publication — no `externalNativeBuild`, `ndk`, or `prefab`. Release tag `2.8.1` has **0 GitHub release assets**.
- **This does not prove the published JitPack/Maven AARs contain no `.so` files.** Resolved Gradle dependency graphs, transitive POMs and published AAR ZIPs could not be fetched or inspected here: no Android SDK/Gradle/JDK in the local environment, `jitpack.io`/`maven.google.com`/`repo.maven.apache.org` are outside the sandbox's permitted outbound hosts, and the RootEncoder Gradle file API responses failed JSON decode (`Extra data`). Therefore **every resolved-dependency ELF/ABI/SONAME/build-ID/NEEDED fact is `UNKNOWN / BLOCKED`**, and the project's overall native-code presence is `UNKNOWN / BLOCKED` until a real APK/AAB or resolved AAR set is inspected.

## 4. Stage 1 — Historical CI release-verification evidence: metadata only, bytes NOT inspected

GitHub API (`gh api repos/JUBERSALEEM/MobileGamingStreamer/actions/runs/51260922188/artifacts` and `.../jobs`) returned for historical completed run `51260922188` (head `7bc0b164c91612b44448b6bbde8365768615f1bc`):
- Artifact `17631849134`, name `release-verification-7bc0b164c91612b44448b6bbde8365768615f1bc`, 22,862,745 bytes, `not expired`, created `2026-12-23T06:05:34Z`, expires `2027-01-06T06:05:32Z`, remote-declared `sha256:d886e2cea06c1720524c37d584667d4bea5ff8c5949c8fac531947506fefb48c`.
- Job `158342589999` (`verify-release-artifact / verify-release`) succeeded; other jobs skipped.

`gh run download` and `gh api .../actions/jobs/158342589999/logs` both failed with Azure blob `EOF`; `gh run view --log` had no relevant lines. **No artifact bytes were obtained, no local SHA-256 verification was performed, and no packaged ELF/ABI/ZIP alignment result can be claimed from this historical run.** No CI was started during Phase 08.

## 5. Stage 2 — Official 16 KB requirement classification (PASS / FAIL / UNKNOWN / NOT APPLICABLE)

Every row is tied to an official requirement from [page-sizes](https://developer.android.com/guide/practices/page-sizes). `UNKNOWN` means an actual built artifact/device was not available locally; `NOT APPLICABLE FOR IN-REPO FILES` is not a claim about resolved dependencies.

| # | Official requirement (source section) | Classification | Evidence / why |
| --- | --- | --- | --- |
| 1 | App targets API 35+ → Play 16 KB rule applies to 64-bit native code (`#google-play-compatibility-requirement`) | **APPLICABLE — CONFIRMED** | `app/build.gradle.kts:16` `targetSdk = 36`; deadline Feb 1, 2027 on current official page. |
| 2 | App contains C/C++ or NDK code directly (`#native-code`) | **NOT APPLICABLE FOR IN-REPO FILES** | 0 `.so`/`.a`/`.o`/CMake/ndk-build/JNI configs in repo; depends on resolved AARs (row 3). |
| 3 | Links third-party native libraries or SDKs that include `.so` (`#native-code`, `#check-sdks`) | **UNKNOWN / BLOCKED** | Resolved AARs/APK unavailable; RootEncoder 2.8.1 source has no native files but does not prove published AAR contents. |
| 4 | ELF `PT_LOAD` `p_align >= 0x4000` and congruent file/vaddr offsets for 64-bit `.so` (`#elf-alignment`) | **UNKNOWN / BLOCKED** for app artifact; **NOT APPLICABLE FOR IN-REPO FILES**; static checker **PASS (9 synthetic tests)** | `scripts/verify_native_pages.py` enforces the rule; no real packaged `.so` inspected. |
| 5 | `GNU_RELRO` compliance: absent, `(VirtAddr + MemSiz) % 0x4000 == 0`, or no writable data after RELRO in the same `LOAD` (`#relro-flag`) | **UNKNOWN / BLOCKED** for app artifact; static checker **PASS (synthetic)** | Implemented in `elf_relro_errors()`, cross-checked against official examples 1–4; no real packaged `.so` inspected. |
| 6 | APK ZIP alignment: **uncompressed** 64-bit `.so` 16 KB aligned, other uncompressed entries 4-byte aligned; compressed entries have no ZIP data-offset alignment requirement (`zipalign -c -P 16 4` / `zipalign -c -P 16 -v 4`, [zipalign](https://developer.android.com/tools/zipalign)) (`#update-packaging`, `#test`) | **UNKNOWN / BLOCKED** | `zipalign` ABSENT locally; no APK built; `scripts/packaging_attestation.py` gates this in CI when an APK exists. Static checker corrected in §6.1. |
| 7 | AGP >= 8.5.1 with uncompressed native libs; legacy `jniLibs { useLegacyPackaging = true }` fallback only for AGP <= 8.5 (`#update-packaging`) | **PASS (configuration only)** | Root `build.gradle.kts:3-4`: AGP `8.13.2` ≥ 8.5.1; no legacy fallback needed; no `gradle.properties` `android.bundle.enableUncompressedNativeLibs=false` override (only needed for AGP <= 8.0). Effective packaging still unverified without a built APK/AAB. |
| 8 | AAB alignment config `bundletool dump config --bundle=<aab> | grep alignment` = `PAGE_ALIGNMENT_16K`, not `4K` (`#update-packaging`) | **UNKNOWN / BLOCKED** | No AAB and no `bundletool` locally; no CI run. |
| 9 | NDK r28+ default 16 KB; r27- linker flags `-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384` (`#compile-16-kb-alignment`) | **NOT APPLICABLE FOR IN-REPO FILES** | No NDK/CMake/ndk-build compilation in this repo; transitive prebuilt `.so` rebuilds belong to SDK vendors (row 10). |
| 10 | Check SDKs for 16 KB prebuilts / provider guidance (`#check-sdks`) | **UNKNOWN / BLOCKED** | Published dependency AARs not resolvable locally; no vendor 16 KB attestation collected. |
| 11 | Fix hardcoded `PAGE_SIZE`/4 KB assumptions, page-aligned `mmap()`, custom allocator heuristics (`#check-code`, `#custom-allocators`) | **NOT APPLICABLE FOR IN-REPO FILES**; **UNKNOWN** inside third-party native binaries | No in-repo C/C++; no ELF disassembly of third-party `.so` available. |
| 12 | Runtime test on 16 KB environment (emulator/Cuttlefish/developer option/Remote Test Lab), `adb shell getconf PAGE_SIZE` = `16384`, full streaming/drill (`#test`) | **UNKNOWN / BLOCKED (DEVICE PENDING)** | `adb` ABSENT; no 16 KB emulator/device; no APK installed. Static ELF alignment alone is explicitly **not** a runtime PASS. |
| 13 | 16 KB backcompat mode / `android:pageSizeCompat` manifest property (`#16kb-backcompat`) | **NOT APPLICABLE FOR IN-REPO FILES / NOT CONFIGURED** | `app/src/main/AndroidManifest.xml` has no `android:pageSizeCompat`; no manifest property is set to suppress compatibility warnings. Backcompat is not a substitute for 16 KB alignment. |
| 14 | Preserve ABI coverage and direct GPU capture/encoding path | **PASS (source-only preservation)** | No `abiFilters`, no native build config edits, no capture/encoder/RTMP/audio changes (§8, §13). |

**Verified FAIL: 0 demonstrated 16 KB failures in in-repo files.** **Verified PASS: configuration rows 1, 7, 14 only.** **UNKNOWN/BLOCKED: rows 3–6, 8, 10, 12.** No runtime compatibility claim is made.

## 6. Stage 3 — Root-cause fixes for demonstrated failures (no speculative changes)

No incompatible in-repo `.so` or misconfigured Gradle native packaging option was found, so **no dependency upgrade, `.so` removal, ABI filter, legacy packaging fallback, manifest `pageSizeCompat` flag or capture/encoding rewrite was made**. Speculative changes would risk breaking direct GPU capture, encoding, audio, RTMP, multistream or ABI coverage.

The **demonstrated verification gaps** in the existing local static checker were fixed with narrow, test-backed changes:
1. `scripts/verify_native_pages.py` previously checked only ELF64 `PT_LOAD` alignment and hashed library bytes. It now additionally checks official `GNU_RELRO` compliance (all three official conditions), ZIP local-header data-offset alignment (**uncompressed entries only**: 16 KB for uncompressed 64-bit `.so`, 4-byte general minimum), ELF class/machine against declared `lib/<abi>/`, and extracts `SONAME`, GNU build ID and `DT_NEEDED` (bounded parsing; no raw binary content printed). `inspect_apk_report()` separates static results from `runtime_16kb_test: NOT_EXECUTED_BY_THIS_CHECK` and `aab_alignment_config: NOT_INSPECTED_BY_APK_CHECK`; `--json` emits structured evidence and exits 1 on any error. Original `inspect_apk()` / `native_inventory()` APIs are preserved for `scripts/verify_play_signing.py`, which now inherits the wider checks.
2. `scripts/test_native_pages.py` grew from 5 to **13** synthetic fixture tests covering RELRO examples (aligned, whole-LOAD, non-compliant, absent), compressed vs uncompressed ZIP alignment, ABI/machine mismatch, metadata extraction, CLI `--json`, compressed-library honesty, and legacy API compatibility. These are **synthetic fixture tests, not real-library certification**.
3. `scripts/packaging_attestation.py` now consumes `inspect_apk_report()` and writes PT_LOAD, GNU_RELRO, ZIP alignment, ABI inventory, `elf64_checked`, `runtime_16kb_test`, `aab_alignment_config` and explicit `native libraries in lib/: none` into `<apk>.native-pages.json`, while retaining the existing `libraries`, `elf64_alignment_errors` and `device_16kb_test` keys used by workflows. This prevents an empty or misaligned native set from being silently reported as a clean 16 KB PASS.

No Gradle, manifest, Kotlin, workflow or CI file was modified in Phase 08.

### 6.1 Final correction — compressed vs uncompressed ZIP data-offset alignment

**Demonstrated defect:** the initial Phase 08 `zip_alignment_errors()` ended with `elif offset % 4 != 0:` for compressed entries, rejecting a compressed `.so` solely because its ZIP local-header data offset was not divisible by 4. That invented an alignment requirement not present in official Android guidance and created a false-positive APK rejection risk (e.g. a compressed library with 4 KB-aligned ELF PT_LOAD and compliant GNU_RELRO could fail on an arbitrary ZIP offset).

**Evidence:** [Android Developers — zipalign](https://developer.android.com/tools/zipalign) states that `zipalign` "helps ensure that all **uncompressed** files in the archive are aligned relative to the start of the file" so they can be accessed directly via `mmap(2)`; `-P <pagesize_kb>` "aligns **uncompressed `.so` files** to the specified page size in KiB", and other files' alignment is determined by the mandatory 4-byte alignment argument. Compressed entries are decompressed before use and are not mmap-aligned at their ZIP data offset, so no ZIP data-offset alignment applies to them.

**Correction (`scripts/verify_native_pages.py`):**
- `zip_alignment_errors()` returns `[]` immediately for non-`ZIP_STORED` (compressed) entries; ZIP offset alignment is applied only to uncompressed entries where required.
- Uncompressed 64-bit `.so` (`arm64-v8a`, `x86_64`): still requires `zip_data_offset % 16384 == 0`; misalignment is rejected.
- Other uncompressed native entries (32-bit ABIs): still requires `zip_data_offset % 4 == 0`, matching the mandatory 4-byte alignment argument; `zip_alignment` status now reports `MISALIGNED_4B` when that fails.
- Compressed entries keep `zip_alignment: COMPRESSED_NO_16K_ZIP_ALIGNMENT` (an informational label, never a claim of 16 KB ZIP alignment or a runtime PASS).
- **No ELF checks were weakened:** `PT_LOAD` alignment/congruence, GNU_RELRO compliance, ELF class, machine/ABI matching, `SONAME`, build ID and `DT_NEEDED` extraction all continue to run on compressed and uncompressed entries alike; invalid local ZIP headers on uncompressed entries are still errors.

**Correction tests (`scripts/test_native_pages.py`, 4 new tests, 13 total):** synthetic compressed `.so` at a 1-mod-4 ZIP offset passes (CLI `--json` exit 0); synthetic compressed `.so` still fails on bad GNU_RELRO, 4 KB `PT_LOAD`, ABI/machine mismatch and malformed ELF; synthetic misaligned uncompressed 64-bit (4 KB only) and 32-bit (1-mod-4) entries are rejected; synthetic correctly aligned uncompressed 64-bit (`ALIGNED_16K`) and 32-bit (`ALIGNED_4B_32BIT`) entries pass. All fixtures are synthetic ZIP/ELF files — **not real APK/AAB validation**, and no 16 KB runtime claim follows.

## 7. Stage 4 — Packaging configuration audit (AGP/NDK, extracted/uncompressed, zipalign, AAB, runtime linker, ABIs)

| Area | Observed configuration | Assessment |
| --- | --- | --- |
| AGP / Gradle / Kotlin | AGP `8.13.2`, Kotlin `2.2.20`, protobuf `0.9.5`, Roborazzi `1.79.0`; no `gradlew`, no local Gradle/JDK | AGP ≥ 8.5.1 satisfies the official packaging prerequisite; execution unverified locally. |
| NDK / CMake / prefab / JNI | None (`externalNativeBuild`, `ndk`, `prefab`, `CMakeLists.txt`, `Android.mk`, `*.so` all absent) | No locally compiled native code; NDK r28/r27 flags `NOT APPLICABLE FOR IN-REPO FILES`. |
| `packagingOptions` / `extractNativeLibs` | No `packagingOptions`, no `jniLibs.useLegacyPackaging`, no `android:extractNativeLibs` in `AndroidManifest.xml` | AGP 8.13.2 default uncompressed native-library packaging applies to whatever transitive `.so` files are resolved. No legacy fallback introduced. |
| `zipalign -c -P 16 4` | Absent tool locally; enforced in `scripts/packaging_attestation.py` when CI runs with Android SDK build-tools | **UNKNOWN / BLOCKED** until a real APK is aligned and checked with Android SDK `zipalign`. |
| AAB / bundletool | `app/build.gradle.kts` provides `playRelease` AAB variant (Phase 06, env-only production signing); `bundletool` absent locally | `PAGE_ALIGNMENT_16K` expectation recorded; **UNKNOWN / BLOCKED** until `bundlePlayRelease` AAB is built and checked with `bundletool dump config`. |
| Runtime linker / page-size code | No in-repo C/C++ or linker scripts; `android:pageSizeCompat` not set; no backcompat warning suppression | Backcompat mode would only warn (Android 17 can force fatal); runtime behavior on 16 KB remains **UNVERIFIED**. |
| ABI coverage / filters | No `abiFilters`, no splits, no ABI exclusion | Preserved: universal packaging includes whatever ABIs resolved dependencies provide; not narrowed to pass scans. |

## 8. Stage 5 — Local-only validation (exact versions, commands, results, hashes)

Environment: `Python 3.11.2`, `GNU readelf (GNU Binutils for Debian) 2.40`, `GNU objdump (GNU Binutils for Debian) 2.40`, `unzip` from Debian binutils/util-linux.
Absent: `java`, `javac`, `jarsigner`, `keytool`, `gradle`, `gradlew`, `bundletool`, `apksigner`, `zipalign`, `aapt`, `adb`, `llvm-readelf`, `llvm-objdump`, Android SDK/NDK.

| Command | Result | Meaning |
| --- | --- | --- |
| `python3 -m unittest discover -s scripts -p 'test_native_pages.py' -v` | **13 tests OK (0 failed, 0 errors)** | Synthetic ELF64/ELF32 PT_LOAD, GNU_RELRO, compressed-vs-uncompressed ZIP alignment, ABI/class/machine, SONAME/build ID/NEEDED, CLI `--json` and metadata parsing; includes the 4 final correction regression tests (§6.1). |
| Cross-check on host ELF: pack `/lib/x86_64-linux-gnu/libc.so.6` as `lib/x86_64/libc.so` in a temporary STORED ZIP, run `inspect_apk_report()` vs `readelf -l -d -n` | **Agreed** on ELF64 / `EM_X86_64`, `SONAME=libc.so.6`, build ID `93ac61ec5a8eb1396f9fbd350e3169a558528a40`, `NEEDED=[ld-linux-x86-64.so.2]`, `PT_LOAD` aligns `[4096,4096,4096,4096]`; correctly reported `MISALIGNED` for unaligned ZIP entry and `NOT_VERIFIED_BY_STATIC_CHECK` for runtime | Parser sanity check on a real host ELF only — **not** an Android library, not a 16 KB PASS. |
| `python3 -m py_compile scripts/verify_native_pages.py scripts/test_native_pages.py scripts/packaging_attestation.py` | **OK** | Syntax check. |
| `git diff --check` | **OK** | Whitespace check. |

Exact SHA-256 of anchor files at the verified Phase 08 state (recomputed after final edits; see final validation log in §11): `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `scripts/verify_native_pages.py`, `scripts/test_native_pages.py`, `scripts/packaging_attestation.py`.

**Explicit non-claims:** no real Android `.so` ELF LOAD/RELRO measurements, no real APK ZIP alignment, no AAB/bundletool `PAGE_ALIGNMENT_16K` output, no resolved-dependency SONAME/build ID/NEEDED inventory, no 16 KB device/emulator runtime result, no CI run, no APK/AAB built or published, no production signing credentials used, no historical artifact bytes verified locally.

## 9. Stage 6 — Open gates and qualified-environment actions (not executed here)

1. With Android SDK/Gradle/JDK in a qualified environment, resolve the full dependency graph and inspect every published AAR/APK/AAB `lib/<abi>/*.so` using `scripts/verify_native_pages.py --json` plus Android SDK `llvm-readelf`/`llvm-objdump` and APK Analyzer (`#identify-native-code`).
2. Run `zipalign -c -P 16 -v 4 <apk>` on a real APK and `bundletool dump config --bundle=<aab> | grep alignment` on a `playRelease` AAB; require `PAGE_ALIGNMENT_16K`.
3. Boot an Android 15+ 16 KB emulator image, Cuttlefish 16 KB, 16 KB developer-option device (Pixel 8/8a/9/9a per official page) or Samsung Remote Test Lab; confirm `adb shell getconf PAGE_SIZE` = `16384`, install the real APK, then exercise capture → encoding → audio → RTMP → multistream and overlay/chat flows with no linker/RELRO crashes or backcompat warnings.
4. If a specific published SDK AAR is shown to ship a 4 KB-aligned `.so` or non-compliant GNU_RELRO, prefer an upstream 16 KB-compliant SDK version; rebuild with NDK r28+ or `-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384` only for code you control; never remove an ABI or replace direct GPU capture with CPU copies to pass a scan.

## 10. Phase 06 / Phase 07 gates (preserved, not closed by Phase 08)

- **Phase 06** (production signing / AAB): implementation complete, qualification **BLOCKED** — no AAB built, no `bundletool`/`apksigner`, no production keystore, no Play App Signing enrollment.
- **Phase 07** (Google Play policy / privacy): implementation complete, **NOT READY FOR GOOGLE PLAY SUBMISSION** — public HTTPS privacy URL/contact, Play Console Data safety, Accessibility/FGS/sensitive-permission declarations and demo videos, merged manifest/lint, 16 KB/AAB verification, production signing and device acceptance remain owner action / blocked / device pending.
- Phase 08 does **not** close any Phase 06/07 gate and does **not** mark Google Play readiness complete.

## 11. Final local validation, review and commit/push safety

**Exact final hashes** (`sha256sum`, after all Phase 08 edits; text anchors, not ELF binaries):

| Path | SHA-256 |
| --- | --- |
| `build.gradle.kts` | `9a9d154c42df27c7fc4a0542575474a64ea6135e5d9227af60eeaabe42a7b218` |
| `settings.gradle.kts` | `416f2513219f675c3681845dd863e4488a8d7bddaed5527699d7ad00b5185084` |
| `gradle.properties` | `d82940fdbfc2da3b86a72a15aa1520144adbcd7b028ec731222fedb3c4cfd4fb` |
| `app/build.gradle.kts` | `8e98ed9b02f2b49ac830c0b9b5383430fc415dc24cb05f2e85f07d6bab3a986e` |
| `app/src/main/AndroidManifest.xml` | `7e9d254e4fc533f08cbfb261b318d4bc023dcf1f27a1f2b2c2d514e4fef85ac3` |
| `app/proguard-rules.pro` | `30966d00c351831e36cc02191a3ca7b02858afaac3eb5aeb7b501d5888103d55` |
| `scripts/verify_native_pages.py` | `a707ea3d2aa00554c05c5761299a449353b496e3aed20579fea255b5f0a473e2` |
| `scripts/test_native_pages.py` | `217cae87f18f5d3efe13c11d99890fee42b6e14aef07186e4438bd2be577272e` |
| `scripts/packaging_attestation.py` | `370ffeccc04f5a94489f2e630e3eb724b7708289e5ac5a27cb33dce88ab197be` |
| `docs/ROADMAP.md` | `bc3cb2781bcc849ef23e9cbb160bf42607369bdf61428238781eec961d296dcb` |

**Full local validation (exact commands and results):**
- `python3 -m unittest discover -s scripts -p 'test_native_pages.py' -v` → **13 OK** (0 failed, 0 errors).
- `python3 -m unittest discover -s scripts -p 'test_*.py'` → **404 tests: 395 passed, 0 failed, 9 BLOCKED** (the same 9 JVM/Kotlin harness modules that require an absent local JVM/Kotlin compiler; `SystemExit: Missing local JVM/Kotlin compiler. No checks executed.`). Phase 07 was 396/387 passed/9 BLOCKED; Phase 08 adds 8 synthetic tests (9 after initial Phase 08, 13 after the final ZIP alignment correction).
- `python3 scripts/verify_play_signing.py --source` → `source audit: COMPLETE / PASS`, `secret scan: COMPLETE / PASS`.
- `python3 scripts/verify_release_readiness.py` → `Release-readiness source audit passed.`
- `python3 scripts/test_release_verification_workflow.py` → **1 OK**.
- Repository-wide duplicate-import scan → **1,301 Kotlin files, 0 duplicate imports** (superset of the earlier 982-file main-source scan).
- `python3 -m py_compile` on all four touched/related Python scripts → **OK**; `bash -n` on workflow shell scripts → **OK**; `git diff --check` → **OK**; diff/new-doc credential scan → **no credentials found**.

**Diff / behavior review:** initial Phase 08 changed 5 files (3 Python verification/attestation scripts plus 2 documentation files); the final ZIP alignment correction changed 4 files (`scripts/verify_native_pages.py`, `scripts/test_native_pages.py`, `docs/PHASE08_NATIVE_16KB_COMPATIBILITY.md`, `docs/ROADMAP.md`). No Kotlin/Java source, Gradle, manifest, ProGuard, signing or workflow file was modified; direct GPU capture/encoding, audio, RTMP, multistream, overlay and chat behavior are untouched; ABI coverage is unchanged. Existing script APIs and `.native-pages.json` keys used by CI remain compatible.

**Commit/push safety check against every applicable trigger (all 7 workflows inspected):**
- `android-build.yml`: `push` branches `main`, `fix/stream-key-claymorphism`; `pull_request` branch `main`; `workflow_dispatch`.
- `performance-candidate.yml`, `phase48-evidence.yml`, `physical-comparison-builds.yml`: `push` branch `arena/335c0c6e-mobilegamingstreamer` only (plus `workflow_dispatch`).
- `android-prerelease-publish.yml`, `deep-streaming-evidence.yml`, `release-verification.yml`: `workflow_dispatch` only (`release-verification.yml` also `workflow_call`, called only from the operated workflows above).
- Current branch `arena/5d8f3871-mobilegamingstreamer` matches **no** push/PR branch trigger, no PR exists for this head, and no workflow was dispatched, rerun or disabled. Historical runs on this branch were manual `workflow_dispatch` runs on older commits. A push of the Phase 08 commit therefore **cannot start any CI workflow**; commit and push to the active branch are safe under the freeze.

**Stop boundary:** Phase 08 ends here; Phase 09+ is not started.
