# Exact baseline and regression analysis

## Identity and preservation
Branch `arena/335c0c6e-mobilegamingstreamer`; HEAD `e1dc6cb372e28c9e91da9b5d046bc623487db47f`. Initial status had477 entries:189 tracked paths modified plus other untracked/deleted paths. The actual baseline is **that dirty working tree**, not pristine HEAD and not the published0.5.77 tag. `evidence/baseline-status.txt`, `baseline-diff-stat.txt`, and `baseline-files.json` preserve status and content identities before this work. No reset/clean/revert, branch change, commit, push or publication.

App0.5.77, versionCode88, minSdk29/target36/compile36. Debug suffix `.debug` / `-debug`; release is also installable with the existing repository development key, not a Play signing identity. No flavor block. Signing configuration/version/dependencies unchanged. Pinned signing key exists; no key contents exported. Initially Java/Gradle/SDK/ADB were absent. No local APK found.

## Verified historical identities
Fetched only these commit objects (no checkout/branch switch):
- `v0.5.62-release.758` -> `c778d3b27cf5d6b758753f9f317bb616a9ff5324`, app0.5.62/code73.
- `v0.5.75-debug.825` -> `592cefac6c81288eb918d2a1f0b05a337ad90c39`, app0.5.75/code86.
- Remote0.5.77 artifact source found at `4d22dc6d386116dec5ea5fd3a3d2067a262eae57`, **not this HEAD or dirty candidate**.

Tag suffix numbers are workflow identifiers, NOT Android versionCodes. Historical relevant source copies and the dual-engine diff are in evidence. These are source comparisons, not installed-APK identity proof. No user incident logs/APK SHA/device measurements are available to prove the actual smooth/affected installation.

## What changed
0.5.62 independent rendering was direct capture-texture/output-transform drawing, with50ms bounded producer waits and a last-presentation minimum-gap filter. It did not execute the later reference Scene composition stack. The later scene-engine integration substantially changed source/media preparation and rendering. Changelog0.5.71 documents HWUI migration;0.5.72 introduces directOES/GL Scene-plan composition;0.5.73 changes EGL drawable initialization;0.5.75 adds native editor monitor borrowing the capture owner. Retain those features and capture fixes; do not revert blindly.

0.5.75 already contains deadline-clock logic with1–8ms polling, native Scene GPU composition and a separate optional monitor draw. The dirty current shared Scene source additionally unconditionally treated every tick as new content. Those are source-established unnecessary workloads. Whether they account for S25 Ultra heating/stutter quantitatively is **unknown**.

## Initial architecture
One projection/VirtualDisplay per active route. Identical whole-session configurations route to one RootEncoder H264 encode fanned to independent sockets. Different profiles route to DualOutputEngine: one captureOES/EGL owner, separate output surfaces/codecs/transports, common AAC producer. Scene GL supports full-screen source geometry, layers/media/blur/transitions; native preview borrows theGL owner. Shared path additionally traverses RootEncoder GL input/force-render. Audio mode mixing/playback/mic/DSP and timestamp epoch remain in existing source owners. Existing thermal observation was DeviceVitals/optional numeric diagnostics, not an active budget controller.

No before-device performance baseline could be recorded. The executed baseline is the211-test pure-policy suite, **not FPS/heat measurement**.


## Additive repository/Android execution update

Earlier no-build/no-commit statements describe their historical checkpoint. See [reconciliation/EXECUTION-STATUS.md](reconciliation/EXECUTION-STATUS.md) for preserved-file fast-forward reconciliation, logical commits/pushes, successful exact-source Android compile/unit/lint/APK packaging, artifact access limitation, failed emulator verification and still-open architecture/physical acceptance gates. This update does not declare the overhaul complete.
