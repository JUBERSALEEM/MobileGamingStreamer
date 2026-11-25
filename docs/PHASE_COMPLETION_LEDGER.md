# Phase Completion Ledger — Phases 0–6

Branch: `arena/42b54d32-mobilegamingstreamer`
Ledger audited at HEAD: `8bdca52` (69 commits beyond base `1c385167`)
Scope: the numbered phase roadmap in `docs/MASTER_PHASE_EXECUTION_STATUS.md`
and `docs/REMAINING_PHASES_PLAN.md`. The roadmap defines Phases 0–6 only.
No Phase 7 or later definition exists in `docs/`, `README.md`,
`CHANGELOG.md`, `PLAY_STORE_READINESS.md`, or the commit history.

Result categories are reported separately throughout:
- **Source / unit** — code exists and pure-Kotlin tests pass (local harness).
- **CI** — GitHub `Development CI` workflow result.
- **Emulator** — GitHub `Android Emulator Smoke Tests` result. An emulator
  is not a device.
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
4. **Phase 7 and later.** No definition exists in the repository. This
   ledger does not invent one.

---

## Current verdict

- Phases 0–5: CODE VERIFIED. Several have device items pending.
- Phase 6: AUTOMATED CHECKS COMPLETE. DEVICE NOT VERIFIED.
- No recoverable phase remains in the numbered roadmap that can be closed
  without device or receiver evidence.
- The Master Completion Directive remains **IMPLEMENTATION INCOMPLETE**
  (see `docs/MASTER_COMPLETION_AUDIT.md`). It covers work outside this
  roadmap: audio sequencing, dual-path I-frame interval, single-owner
  mutual exclusion, hardware profiles, the normal pill and expanded card
  redesign, all 12 screens, the chat regression, and physical acceptance.
