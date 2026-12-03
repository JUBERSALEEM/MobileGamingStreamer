# Execution and reconciliation update

This is an additive correction to historical reports, not a replacement or acceptance declaration.

## Repository preservation and pushes

- Initial local HEAD: `e1dc6cb372e28c9e91da9b5d046bc623487db47f`.
- Fetched existing remote branch: `arena/335c0c6e-mobilegamingstreamer`, remote HEAD `81d81aef483b8a6dd8cc4b79bcb78e4bf31417d8`; local HEAD was an ancestor.
- Before reconciliation, 1,057 remote tracked file blobs were byte-identical to the workspace; 14 differed and zero were absent. The apparent unrelated changes were already represented by remote commits.
- Reconciled by seeding the index with the exact remote tree (without writing workspace files) and fast-forwarding. Verified every file in the initial inventory remained byte-identical, including candidate modifications and untracked reports. No reset, clean, checkout, force push, branch switch or history rewrite.
- The initial index was empty. All newly staged files were checked for high-confidence credential markers and private-key filenames. Existing tracked debug key remained unchanged. This limited scan is not a complete secret audit.
- `93ac302`: paused audit and readiness WIP evidence only.
- `39cc28e`: performance implementation/tests explicitly checkpointed as WIP; missing architecture and hardware acceptance not concealed.
- `0fd0c86`: baseline/performance reports and reconciliation classification/inventory.
- `798fec9`: artifact-only exact-candidate workflow.
- `cdbfb9c`: comply with repository action allowlist using SDK emulator directly.
- `4a52f66`: versioned APK and identity summary; emulator may run even if lint fails.
- `c205939`: start ADB before emulator and expose bounded boot/launch/instrumentation diagnostics.
- All above commits pushed normally to the existing feature branch; no release or production branch publication. Source runtime files have not changed since `39cc28e`; later changes are reports/workflow only.
- Cache/tool downloads are ignored and excluded, as are all APK/build outputs. Sensitive existing signing material was neither modified nor newly staged.

## Actual Android evidence

Run [47077594543](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47077594543), exact source `cdbfb9cdb459361d94fb83a0c8cbdf98efb34a73`:

- Android job **PASS** (8m41s): JDK17, Gradle8.13; production debug assembly, app Android-test assembly and scene-engine instrumentation Kotlin compilation; APK signature/package verification; all three modules' debug unit tests and lint.
- Installable APK artifact uploaded: [15704504609](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47077594543/artifacts/15704504609), artifact name `performance-candidate-cdbfb9cdb459361d94fb83a0c8cbdf98efb34a73`, compressed bytes 29,016,978. Contains APK, instrumentation APK, source/toolchain/build/package/signature/SHA evidence. This is not the historical 0.5.77 APK.
- Verified package check requires `com.jubersaleem.mobilegamingstreamer.debug`. Source version `0.5.77-debug`, code88, min29/target36, debug build signed with unchanged existing development key; not Play/production signing.
- Emulator job **FAIL** exit124 after 4m56s; installation, launch, GPU/codec instrumentation and physical runtime must NOT be marked passed. The step combined boot/install/tests; exit124 alone does not prove which timed operation failed.
- Initial push and manual run failed before jobs because repository policy forbids unverified `reactivecircus/android-emulator-runner@v2`. Replaced with SDK shell commands, not a policy relaxation.
- Workspace artifact/log downloads are blocked by allowed-host restrictions: GitHub redirects to Azure artifact storage / actions log hosts. The artifact is user-downloadable via the run page, but APK bytes are NOT present locally. No local independent signature/hash/install verification claimed.
- Subsequent runs `47078720372` (`4a52f66`) and `47079946765` (`c205939`) retain identical runtime source, add versioned APK and public job identity summary / emulator diagnostics. Their final statuses are recorded separately when known.

## Rerun pure verification

After reconciliation, actual pure policy suite reran: **24 passed / 0 failed**, and wiring guard suite **5 passed**. Prior pipeline214 and full source-suite evidence remain preserved. These are not device benchmarks.

## Critical acceptance gaps — still open

1. Serial `eglSwapBuffers` on the capture/render owner can still stall healthy siblings and preview. No EGL worker/fence/mailbox isolation has been implemented or proven. Merely moving the existing code to threads without context ownership and immutable texture handoff would be unsafe.
2. Mixed-profile sessions still allocate per-destination pipelines and enforce the existing two-destination ceiling. Full-compatible subgroup sharing, shared-group lifecycle/recovery and actual group-count admission remain unimplemented. Do not remove the ceiling based on planner grouping alone.
3. Thermal control currently budgets preview only. Per-output pressure attribution, coordinated encoded workload adaptation and gradual recovery have not been implemented. Audio and encoded quality remain untouched, not claimed adaptive.
4. Emulator install/launch/instrumentation acceptance is unresolved. No physical device is attached; all 15/30/60-minute heat/FPS/audio/recovery claims remain UNVERIFIED. Matrix remains NOT_RUN.
5. No verified performance/thermal improvement percentage, sustained 2K60 capability, universal teammate-audio support, or final overhaul acceptance is claimed.


## Latest exact-source artifact identity (CI-reported, not independently downloaded)

- Run [47081810787](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47081810787), source `0f2616a0bfa6c952fffaf357826236335d061b0b`. Only workflow/report content differs from the first successfully tested runtime source.
- APK artifact [15707352474](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47081810787/artifacts/15707352474), compressed bytes 56,700,204 (includes original APK plus version-named identical copy and test APK/evidence).
- Version-named file inside artifact: `candidate-evidence/MobileGamingStreamer-0.5.77-debug-0f2616a0bfa6-debug.apk`.
- APK SHA256: `9e35e5aecc1dfb0052c461c9e529f82d078b6ccf1c359d913329e2a07e9ba95c`.
- Development signer certificate SHA256: `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b` (certificate identity, NOT private-key material).
- CI-reported build-start timestamp: `2026-12-03T10:03:36Z` (preserved as reported by runner, not a correction of session/local date).
- AppID `com.jubersaleem.mobilegamingstreamer.debug`, version `0.5.77-debug`, code88, debug; JDK17/Gradle8.13; compilation/packaging/signature/package verification and artifact upload **PASS**.
- Latest combined unit/lint step **FAIL**, exit1. Earlier two Android jobs passed the same runtime source, but those passes DO NOT override this latest failure. Exact failing task/details are in the verification artifact; log download is blocked by the workspace network allowlist. No guessed cause or green acceptance.
- Verification artifact [15708021274](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47081810787/artifacts/15708021274).
- Run `47079946765` was canceled by GitHub's pending-concurrency replacement when a newer workflow-only revision was pushed; it produced no Android result. No working files were lost.
- Run `47078720372`: Android job PASS; emulator exit124 FAIL, not an installation pass.

### Reproducible installation and integrity verification

Download the latest artifact above in the browser (GitHub authentication may be required), extract it and verify the APK SHA256 before installing. Keep the baseline and candidate artifact identities separate; never use a historical APK as the new candidate.

```sh
sha256sum candidate-evidence/MobileGamingStreamer-0.5.77-debug-0f2616a0bfa6-debug.apk
apksigner verify --verbose --print-certs candidate-evidence/MobileGamingStreamer-0.5.77-debug-0f2616a0bfa6-debug.apk
adb install -r candidate-evidence/MobileGamingStreamer-0.5.77-debug-0f2616a0bfa6-debug.apk
adb shell am start -W -n com.jubersaleem.mobilegamingstreamer.debug/com.jubersaleem.mobilegamingstreamer.MainActivity
```

These commands are optional reproduction instructions, NOT claims that the owner has a PC/ADB or a requirement to supply one. On-device package installation from extracted artifact is another option. Projection/microphone consent remains Android-mediated; no automated approval or restriction bypass. Execute the existing paired device matrix only where a suitable physical device is available. Capture screenshots/recordings/diagnostics only with permission; do not publish endpoint keys or personal media.

## Emulator failure narrowed using actual runner diagnostics

Latest completed run `47081810787` emulator **FAIL** before device availability: emulator37.3.10.0 reports **Unknown AVD name [candidate]**, no `candidate.ini` in its searched AVD directories. This is CI AVD-home mismatch evidence, not an application launch/graphics failure. Startup timeout124 must not be counted as an app test failure or pass. Full bounded annotation preserved in `evidence/emulator-failure-annotations.json`.

Commit `ad6752c` explicitly aligns `ANDROID_AVD_HOME`, `ANDROID_USER_HOME`, `ANDROID_EMULATOR_HOME`, AVD creation path and checks the `.ini` before boot; retains Android unit/lint failure-tail check annotations for diagnosis without requiring disallowed artifact/log hosts. Retry run `47084479981`, exact source `ad6752cd9a39a0948ec65d33c21c7f8598f72c8d`, started; no result inferred before completion. No architecture claims changed.


## Delivery retry completed

Run `47084479981` completed: compile/package/signature/artifact PASS, emulator install/launch/selected instrumentation PASS, combined Android verification FAIL on `YouTubeContinuousChatTest.continuousIdleReadsDoNotPollAndOutboxStillSends` (2,744 app tests, one failure). APK SHA256 unchanged from preceding workflow-only build. See [delivery status](../DELIVERY-STATUS.md) for exact source/version/hash/certificate/timestamp/download locations. Reconciled pure pipeline rerun214PASS/0FAIL, log preserved. No critical architecture gap has been represented as solved.
