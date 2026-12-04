# 0.5.77 engineering candidate — delivery and remaining acceptance gates

## Installable APK

[Download MobileGamingStreamer-0.5.77-debug.apk](https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/download/v0.5.77-debug.830/MobileGamingStreamer-0.5.77-debug.apk)

- Installed versionName: **0.5.77-debug**, versionCode **88**.
- Package: `com.jubersaleem.mobilegamingstreamer.debug`.
- Size: **87,486,780 bytes**.
- SHA-256: `f2c5f33fc349acedb0e5fd317c60a444469f16d0936a529aa031ed43bacd2145`.
- Signing certificate SHA-256: `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b`.
- Source branch: `arena/335c0c6e-mobilegamingstreamer`.
- Exact APK source: `4d22dc6d386116dec5ea5fd3a3d2067a262eae57`.
- Build/verification: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46994095593
- Exact-artifact publisher (no rebuild): https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46996670194
- Hash corroborated by signing/build annotation, publication notes and GitHub asset digest.
- Emulator verified installed identity, launch and continued process life after ten seconds. This is installability evidence, not live-stream stability evidence.

Update an existing same-signed debug build without clearing scenes/settings. Do not uninstall or clear app data merely to test this candidate.

## Changes and causal limits

See [engineering findings](CRITICAL-CAPTURE-076-WORK.md) for complete comparison and modified components.

Confirmed defects corrected:
1. The engine reused the initial first-frame error after invalidating capture on resize. It now distinguishes initial startup from missing fresh frames after resize. No timeout extension or failure suppression.
2. YouTube in-progress states redundantly read ingest despite no legal transition being available. They now read only exact broadcast lifecycle every 7.5 seconds instead of two resources every 15 seconds. Same steady-state read quota rate; unchanged write backoff, exact bound-active-ingest prerequisites for ready/testing, and authoritative LIVE confirmation.
3. CI exposed a retained narrow-image Stretch regression: explicit IN_BAND intent is now honored even when FIT narrows width. Manual transforms clear that intent and retain ownership of their box.

Added redacted bounded capture lifecycle evidence: permission handle, EGL setup, OES surface, VD creation, content visibility, resize, first frame, post-resize first frame, latch error and deadline. Existing per-output pipeline instrumentation remains intact.

**The exact phone capture regression root cause is NOT established.** The production dual capture engine is byte-identical between published 0.5.75 and compared 0.5.76. Only scene-model/editor/version production changes intervene; this does not rule out an indirect interaction. No truthful evidence currently explains why the phone succeeds on 0.5.75 but fails on 0.5.76. Do not describe diagnostic attribution as a repaired producer lifecycle or claim final acceptance.

## Verification

| Gate/scenario | Status | Evidence/limit |
|---|---|---|
| Android compilation | PASS | Production and instrumentation APKs compiled |
| App unit suite | PASS | 2,729 executed, zero failed/errors/skipped |
| Scene-engine unit suite | PASS | 231 executed, zero failed/errors/skipped |
| RTMP transport suite | PASS | 67 executed, zero failed/errors/skipped |
| Android lint | PASS | Build job |
| Packaging/signature | PASS | Pinned cert, APK asset exists |
| Emulator install/launch | PASS | Correct package/version/code; alive after 10s |
| Native instrumentation | PASS | 24 tests |
| Landscape initial projection | PASS (emulator) | IndependentProjectionStartupTest and real projection pixel test |
| Portrait initial projection | PASS (emulator) | IndependentProjectionStartupTest and real projection pixel test |
| Independent landscape/portrait GPU composition | PASS (automated scope only) | DirectSceneGpuTest / DestinationSceneGpuTest resize/retirement coverage; NOT dual receiver streams |
| Compositor repeated start/stop | PASS (emulator) | One hundred cycles |
| YouTube protocol/ingest/transition rules | PASS (replayed API) | Unit suite, including no extra ingest reads/writes in in-progress states |
| Landscape single real stream / portrait single real stream / dual real streams | BLOCKED | Phone and receiver tests not performed |
| Minimize after authoritative LIVE for 2min / restore / repeated minimize | BLOCKED | Phone/YouTube sessions unavailable |
| Phone rotation / Activity and Surface recreation | BLOCKED | Emulator GPU resize is not equivalent |
| Real encoder-failure sibling survival | BLOCKED | Pure failure isolation contracts are not receiver evidence |
| Shared-source failure diagnosis on phone | BLOCKED | Improved events not yet exercised in failing phone scenario |
| Long-duration delivery / sustained 60FPS pacing | BLOCKED | No physical receiver measurements |
| Corrected YouTube median/worst-case time | BLOCKED | No real repeated handshake measurements |

CI history: first source 41a02a4 failed one scene regression assertion; assertion retained and model corrected in 4d22dc6. The final run's first emulator attempt failed before producing test/screenshot evidence; raw logs were inaccessible from the workspace, cause unestablished. Only the failed job was rerun with existing APKs; second attempt passed all 24 tests. Neither suite assertions nor install gates were bypassed. Publisher cross-checked executed tests and published the same artifact.

Local checks: 117 Python checks, 669 Kotlin files / zero duplicate imports, upstream integrity 49 exact + 16 documented adaptations, release-readiness audit and whitespace check passed.

## YouTube timing

User baseline: +2s feeds connected; +3s ready/inactive; +22s liveStarting; +37s API LIVE.
Corrected physical median/worst case: **NOT MEASURED**. No fabricated before/after timing or arbitrary startup promise.

The in-progress observation interval decreases 15s → 7.5s, with network latency additional. This reduces the maximum polling-only observation interval, not YouTube server processing time. Resource preparation/reuse was not changed speculatively.

## Acceptance

An installable, automatically verified engineering APK is delivered. **The full critical task is NOT complete**: producer root cause, minimize/restore architectural recovery, actual repeated YouTube timings, receiver failure isolation, soak and frame pacing still require evidence and further correction. This candidate must not be advertised as a proven fix for the two reported phone incidents.
