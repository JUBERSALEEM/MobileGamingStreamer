# Phase Completion Ledger — historical Phases 0–6 and current release evidence

> **Historical section below:** the Phases 0–6 implementation audit was made on
> branch `arena/42b54d32-mobilegamingstreamer` at `8bdca52`. Its phase scope,
> branch, and run IDs remain historical. This document is not a complete
> current roadmap. Current hosted Android release-attempt evidence and the
> exact candidate SHA are appended in the **Current release verification**
> section at the end. See `docs/PHASE10_ANDROID_INTEGRATION.md` for the split
> between hosted CI, JVM-only checks, APK/device, and receiver proof.

Historical branch: `arena/42b54d32-mobilegamingstreamer`.
Historical ledger HEAD: `8bdca52` (69 commits beyond base `1c385167`).
Historical scope: roadmap as it existed in the earlier Phase 0–6 audit.

Result categories are reported separately throughout:
- **Source / unit** — code exists and pure-Kotlin tests pass (local harness).
- **CI** — historical `Development CI` result for each row; current candidate
  `Android CI and APK Release` evidence is in the addendum below.
- **Emulator** — historical `Android Emulator Smoke Tests` result in the rows;
  the API 34 emulator install/launch outcomes for candidate runs #900 through #902
  are recorded in the addendum. None verified app runtime; an emulator is not a
  physical device.
- **Device** — physical Samsung Galaxy S25 Ultra evidence. None exists.
- **Receiver-side** — what an ingest server or YouTube actually received.
  None exists.

No row claims PHYSICAL DEVICE VERIFIED or receiver-side success.

---

## Ledger

| Phase | Original requirements | Actual implementation | Missing work | Verification | Status |
|---|---|---|---|---|---|
| **0** — Destination model, profiles, plan | Full text not recoverable from the repo. Scope label in the master status: "Destination model, profiles, plan". | Per-destination `DestinationProfile` and `LiveOutputPlan`, versioned persistence and migration, plan codec. Introduced in `efc6278`; plan consumed by the service via `aa0bcff` (Stage 0). | Original requirement text is not in the repo. Mapping of each requirement to code cannot be re-verified. | Source/unit: `DestinationProfileRules`, persistence and plan tests. CI `success`, emulator `success` (per master status, at `aa0bcff`). Device: none. Receiver-side: none. | CODE VERIFIED |
| **1** — `OutputTransform` geometry core | Full text not recoverable. Scope label: "`OutputTransform` geometry core". | Pure transform core in `capture/OutputTransform.kt`, introduced in `8f5dad4`. Edge rounding fixed to half-up in `084ad3e`. | Full requirement text not recoverable. Transform is pure geometry; GL composition on a device is not verified. | Source/unit: transform tests. CI and emulator `success` (per master status, range `8f5dad4`…`084ad3e`). Device: none. | CODE VERIFIED |
| **2** — Independent dual-output engine | Source: `REMAINING_PHASES_PLAN.md` §2. One MediaProjection, one shared texture. Per-pipeline `MediaCodec`, drain thread and `RtmpClient`. Audio encoded once and fanned out. Independent failure per destination. Refuse, never silently downgrade. Identical-profile sessions keep the proven `MultiRtmpStream` path. | `capture/DualOutputEngine.kt`, `OutputPipeline.kt`, `DualOutputPlan.kt`, introduced in `4523257`. Engine wired into the service at `RtmpBroadcastService.startDualIfPlanned` (GO LIVE reaches it, from `919c200`). Start refuses with a named reason if any output lacks an encoder. Teardown is async (`releaseAsync`, from Phase 5). Audio ownership rule added in Phase 5. | Simultaneous hardware encoder capacity is **not verified** (`REMAINING_PHASES_PLAN.md` §1). A/V sync across two encoders is **not verified**. Measured fps, bitrate and thermal behaviour are **not verified**. Real GL composition into two surfaces at frame rate is **not verified**. Per-output capability probe does not prove joint capacity. | Source/unit: `DualOutputPipelineTest`. CI and emulator `success` (`45464625494` / `45464625799` for `25ab82e`). Device: none. Receiver-side: none. | CODE VERIFIED · wired · device pending |
| **3** — Destination assignment and compatibility | Source: `REMAINING_PHASES_PLAN.md` §3. Each destination assigned to a `LayoutPattern` (landscape or portrait), either direction. The plan is built from the assigned profile. Compatibility validation before GO LIVE. UI shows what the engine will do. | `capture/DestinationRouting.kt`, `destinations/DestinationPlanCodec.kt`, introduced in `1db5f4d`. Two independent orientation lanes (`OrientationAssignment`, `0673bf2`). Compatibility gate and refusal named in the service. Integrated at `acdfe88`. | Compatibility gate is per-output. Joint capacity is not checked (see Phase 2). "UI shows exactly what the engine will do" is covered by a stream-page render but not verified on a device. | Source/unit: `DestinationRoutingTest`, `OrientationAssignmentTest`, `EndToEndOrientationFlowTest` (16 assertions). CI and emulator `success` (`45468795830` / `45468795702` for `acdfe88`). Device: none. Receiver-side: none. | CODE VERIFIED · integrated |
| **4** — Settings, platform management, floating dashboard | Source: `REMAINING_PHASES_PLAN.md` §4. Settings holds connection and enablement. Three distinct concepts: connected, enabled as a destination, selected for this stream. Facebook and Twitch shown as "Coming soon" with disabled toggles. Landscape and portrait assignment UI. Floating pill: real app icon, reliable expand and collapse, free drag with saved position, safe boundaries, rotation handling. | Readiness model `destinations/DestinationReadiness.kt` (`5eef444`). Destination section in Settings (`47e44a9`). Orientation groups on the stream page (`84cdd5d`). Pill: real icon, free drag (`31ab96f`), content-sized compact pill (`daced0b`, `9f5696f`, `ca730a9`). Expanded card with Clay tiles (`d76c114`). Floating state mapper (`aafe9ff`). | Pill drag feel, rotation behaviour, and saved-position behaviour on a real device are **pending** (`OverlayPositionTest` covers logic only). Physical tap targets over the real app are not verified. | Source/unit: `OverlayPositionTest`, `DestinationReadinessTest`, `FloatingCardStructureTest`. CI and emulator `success` (`45488434053` / `45488434041` for `84cdd5d`). Emulator: width matrix and run-as preview evidence (`20dd99d`, `663a596`). Device: none. | CODE VERIFIED · INTEGRATION TESTED (emulator) · device pending |
| **5** — Regression and reliability | Source: `REMAINING_PHASES_PLAN.md` §5. Regression tests for every new behaviour, existing streaming paths, persistence and migration, pipeline lifecycle and failure, dashboard state and position, platform connection states. Full CI and emulator. | Three defects fixed in `eadb0fa`: a failed dual start muted the fallback stream (audio ownership rule), engine teardown blocked the main looper (`releaseAsync`), and a late callback could repaint "LIVE" after stop. Tests `EndToEndOrientationFlowTest`, `PartialFailureReportingTest` (12 tests), plus a scenario coverage matrix in the master status. | A/V sync is **not verified on device**. Encoder cleanup is covered by unit tests, but device behaviour is **pending**. Dashboard feel and rotation are **pending**. Known flaky tests are listed in the master status and were not modified. | Source/unit: scenario matrix in master status. CI and emulator `success` (`45531515668` / `45531515689` for `eadb0fa`). Device: none. Receiver-side: none. | CODE VERIFIED · device pending |
| **6** — Device acceptance and release readiness | Source: `REMAINING_PHASES_PLAN.md` §6. Produce the full S25 Ultra checklist. Nothing marked passed without real device evidence. Every item stays NOT VERIFIED with its exact evidence requirement. | `docs/PHASE6_MANUAL_DEVICE_TESTS.md` (sections 0–9 plus the automated-check summary), added in `ccc2c36`. Shell import fix and guard in `7ed54c7`. | **Every device item is open.** This is the phase's own output and is not executed. Release readiness is not claimed. The pre-release requires final CI, and the Master Completion Directive still lists work beyond this roadmap. | Automated checks: CI `success` (`45534138152`) and emulator `success` (`45534138155`) for `7ed54c7`. Device: **none, not executed**. Receiver-side: **none**. | AUTOMATED CHECKS COMPLETE · DEVICE NOT VERIFIED |

---

## Gaps that cannot be closed from this repository

1. **Phases 0 and 1 full requirement text.** The master status records only
   scope labels for these phases. The original requirements cannot be
   recovered exactly. This ledger does not reconstruct them.
2. **Phase 2 joint encoder capacity.** Whether two hardware encoders run at
   the same time is established only on a device. Source cannot prove it.
3. **Every device, A/V sync and receiver-side item in Phase 6.** These need
   the S25 Ultra and a receiving ingest server or YouTube stream.
4. **Later phase coverage.** This ledger's original scope was Phases 0–6 and
   it did not cover the later Phase 07–10 plans and results. Those documents now
   exist separately (`PHASE07_DEVICE_QUALIFICATION_PLAN.md`,
   `PHASE08_DEVICE_TEST_PLAN.md`, `PHASE09_INTELLIGENT_RUNTIME_MANAGEMENT.md`,
   and `PHASE10_ANDROID_INTEGRATION.md`); this historical table does not
   replace them.

---

## Historical verdict at the original ledger audit

- Phases 0–5: CODE VERIFIED. Several had device items pending.
- Phase 6: AUTOMATED CHECKS COMPLETE. DEVICE NOT VERIFIED.
- The original audit found no remaining item in its numbered Phases 0–6
  roadmap that could be closed without device or receiver evidence.
- The Master Completion Directive status and gap list below reflect that
  historical audit only. Current candidate verification and open handover
  gates are recorded in the addendum that follows.

---

## Current release verification — candidate 0.5.80

This section supersedes the older Phase 0–6 summary only for the release-candidate/build facts below.
It does not convert emulator evidence into physical-device or receiver evidence.

| Field | Evidence |
|---|---|
| Work branch | `arena/5d8f3871-mobilegamingstreamer` |
| Candidate source SHA tested | `d9e86b7d160419f08c8ffcd17f5aedec65498a14` |
| App version | `0.5.80` / versionCode `91` (no version bump) |
| Corrective commit | `05a451c` — aligns the light Clay lower-tone test with `.20f` card / `.12f` control mixes, retaining `.14f` action mix |
| Previous failed run | #899 / `50063790094`; one stale `DarkClayDefaultTest` expected value failed after 3,866 cases were reported |
| Prior verification runs | #900 / `50065349941` built successfully but emulator timed out at 40 minutes; #901 / `50090552021` built successfully but ADB closed during emulator verification |
| Current hosted workflow | #902 / `50097896909` — [run page](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/50097896909) |
| Build job | `release-build` / `154461390109`: **success**; unit-test step and executed-test gates, Android lint, `assembleRelease`, signer verification and package attestation all passed |
| Overall workflow / emulator | Run #902 concluded **failure** because emulator job `154476979655` failed. APK install/identity and launch intent passed, but screenshot retries returned `no devices/emulators found`; PID retries failed, `adb devices` showed no emulator, boot-state/activity diagnostics could not connect, and logcat timed out (exit 124). No screenshot, process-alive, or script-complete evidence exists. The job ran 3m49s, not the 40-minute limit. `verify-release-artifact`, `apk-only`, and `scene-verification` were skipped; compositor-probe APK upload/rendered-fixture attestation in `release-build` passed. |
| APK / package | `MobileGamingStreamer-0.5.80-release.apk`; `com.jubersaleem.mobilegamingstreamer`; versionCode `91`; minSdk `29`; targetSdk `36`; standalone size `68,044,291` bytes per emulator annotation |
| APK SHA-256 | `b52abd3b89a076b320aa535f56db5e8d52767ce2efb770f26cb5a53d44471daf` (workflow packaging attestation) |
| Signer certificate SHA-256 | `9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b` (matches pinned development signing key; not a Play production key) |
| Packaging checks | `apksigner`, `zipalign`, package metadata, native-page inspection, and byte-equality attestation passed. Warning: busiest DEX uses 65,524 of 65,536 method references; five DEX files contain 275,133 methods / 44,853 classes. |
| Direct APK artifact | `MobileGamingStreamer-Arena-release.apk`, artifact ID `17139022225` (22,713,325 bytes for the stored archive; not standalone APK size; 30-day retention) |
| Support bundle | `MobileGamingStreamer-Arena-release-bundle`, artifact ID `17139711762` (21,857,356 bytes) |
| Emulator diagnostics | `emulator-diagnostics-release`, artifact ID `17139581456` (4,089 bytes); upload succeeded, but download from this sandbox failed with EOF |
| Publication | The workflow reported `No existing release v0.5.80; nothing attached`. This verification did not create a release or tag. The optional workspace APK-copy step warned that delivery was unavailable; artifact downloads from this sandbox failed with EOF. |
| Test count | The complete configured Android unit-test step and executed-test gates passed. The exact run #902 case count was not captured in available API evidence; do not copy an earlier run's count as the current pass count. |
| Physical S25 Ultra / BGMI / Smart Auto / receiver | **NOT VERIFIED / NOT EXECUTED.** No stream, physical install, sustained soak, or receiver recording is established. Follow `docs/S25_ULTRA_HANDOVER_CHECKLIST.md`; Smart Auto's actual choice is authoritative, and target settings must not be forced. |

Run #902 is evidence for exactly tested SHA `d9e86b7`. It proves Android build/package and its
configured tests; emulator install succeeded but no connected device remained for process/screenshot
verification. Bounded retries and diagnostic annotations did not recover ADB. Neither the build nor
emulator attempt proves streaming behavior, receiver quality, thermal endurance, or S25 Ultra
acceptance.

---

## Current workstream verification — Phase 02 RTMP transport hardening (2026-12-15)

This is a separate audit/remediation workstream and **does not replace or complete historical Phase 2 — Independent dual-output engine** in the ledger above. No Phase 03 work was started.

| Field | Evidence |
|---|---|
| Work branch | `arena/5d8f3871-mobilegamingstreamer` |
| Pre-edit HEAD at validation | `0e1d9eee39cdac1c77503bd815e1e8191435c0a5`; the Phase 02 implementation and test-harness changes were present in the worktree. The checkout is shallow, so ancestry to the branch point named in the session note could not be verified locally. |
| RTMP integrity | `scripts/verify_rtmp_transport.py`: RTMP 2.8.1, 69 exact files + 7 adaptations verified. |
| Focused transport tests | RTMP policy/core/tunnel/direct-TLS JVM runner passed, including local certificate/hostname, tunnel redirect/cap/cancellation, delivery accounting, and endpoint-bound authorization assertions. |
| Broader local regression | Capture contract: 135 classes / 1,074 passed; audio DSP: 55 passed; Python discovery: 304 Python tests and 805 nested Kotlin tests / 95 classes passed. |
| Source hygiene | Duplicate-import scan: 978 Kotlin files, 0 duplicates; `git diff --check` passed. |
| Status | **CODE/JVM CHECKS PASS.** Android Gradle/CI, APK, provider/receiver, physical-device, and long-session acceptance remain **NOT VERIFIED**. |
| Detailed record | [`PHASE02_RTMP_TRANSPORT_HARDENING.md`](PHASE02_RTMP_TRANSPORT_HARDENING.md); raw Python discovery output: [`master-readonly-audit-continuation/evidence/phase02-python-unittest-2026-12-15.txt`](master-readonly-audit-continuation/evidence/phase02-python-unittest-2026-12-15.txt). |
