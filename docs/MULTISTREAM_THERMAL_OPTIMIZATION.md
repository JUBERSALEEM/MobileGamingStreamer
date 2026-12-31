# Multi-Stream Thermal Heating — Diagnosis & Applied Optimizations

Verified source: `c202bbd57497edf88acc12f8eac875675bd5fc5b` (branch `arena/5d8f3871-mobilegamingstreamer`).
Build/JUnit/release verification: **PASS** in GitHub Actions. Physical thermal qualification: **DEVICE PENDING**.

## Why multi stream ran hotter

The prior thermal chain (`ThermalWorkloadMonitor` → `AsiCoordinator` → `EncodedWorkloadGovernor` +
`PerOutputThermalPolicy` → pacing/mailbox → Smart Auto) had five concrete multi-stream blind spots:

1. **No aggregate multi-stream pressure signal.** Both governors reacted to per-group
   `WorkloadSample.backpressured` or an already-severe OS thermal status (`>= 3`). With two or
   more independent encoder groups each keeping up with its own socket, *no* destination is
   backpressured and Android's thermal status can remain `0..2` while aggregate GPU/encoder/
   upload work heats the device. Every group therefore stayed at full requested FPS with a
   two-frame speculative mailbox.
2. **Hot battery and high estimated CPU were invisible to encoded admission and speculative
   slots.** `AsiCoordinator.thermalRisk()` and `RuntimePerformanceEvidence` already treated
   battery `>= 450` deci-C (proxy, not SoC) and CPU `>= 100%` (approximate `/proc` estimate)
   as CONSTRAINED, and `SessionAdmission` used the same evidence — but neither the encoded
   governor nor the mailbox policy consumed it. `ThermalWorkloadPolicy.startRefusal()` only
   checked OS status `4..6`.
3. **Thermal-listener callbacks did not carry their own timestamp.** `sample()` passed the
   heartbeat time as `statusAtMs` even when no new OS callback had arrived, refreshing the age
   of a cached status for up to 15 s and weakening pressure/recovery freshness checks.
4. **Smart Auto's advisory encoded cap never reached dual-output pacing.** The classic
   shared-encoder path applied `ThermalWorkloadMonitor.effectiveEncodedCap()` to both the
   source clock and published caps; `DualOutputEngine` published ASI `commandedFps` without
   applying the advisory cap, so `ThermalAdaptivePolicy`'s 30/15 FPS encoded caps could sit
   idle during a multi-stream session. `publishEncodedCaps` also truncated to three entries,
   although independent encoder admission allows up to eight.
5. **Double sustained-window latency** would have delayed aggregate relief by ~20 s if both
   the new detector and the existing governor each required a separate 10 s streak.

## Applied optimizations

| Fix | Files | Effect |
| --- | --- | --- |
| Sustained aggregate multi-stream pressure detector | `capture/MultiStreamThermalPressure.kt`, `capture/AsiCoordinator.kt` | Requires `>= 2` independent (non-shared) encoder groups, aggregate `pixelsPerSecond > 62,208,000` (one conservative 1080×1920@30 group; engineering threshold, **not** hardware calibration), and 10 s of fresh device warning/heat evidence. Shared-encoder destinations submit one leader sample and are never double counted. |
| Encoded admission & speculative slot response | `capture/EncodedWorkloadGovernor.kt`, `capture/PerOutputThermalPolicy.kt` | Sustained aggregate excess applies the existing severe FPS cap (half requested, floor 15) across active groups and bounds speculative mailboxes to one frame per group; cools gradually (120 s governor, 60 s mailbox) only with fresh cool evidence. A single slow destination still only affects its own sample. |
| Fresh device-heat evidence | `capture/AsiCoordinator.kt`, `capture/EncodedWorkloadGovernor.kt`, `capture/PerOutputThermalPolicy.kt`, `capture/ThermalWorkloadPolicy.kt`, `capture/RtmpBroadcastService.kt` | Fresh battery `>= 450` deci-C or estimated CPU `>= 100%` feeds both governors using the same CONSTRAINED thresholds as `SessionAdmission`/`RuntimePerformanceEvidence`; startup refusal also covers battery `>= 480` deci-C and forecast `>= 0.95`. Unknown/missing readings stay neutral. |
| Honest listener timestamp | `capture/ThermalWorkloadMonitor.kt` | `listenerStatusAtMs` is set only by real `OnThermalStatusChangedListener` callbacks; a heartbeat without a new callback re-reads `currentThermalStatus` and assigns a fresh sample time instead of aging-resetting cached status. |
| Dual-output Smart Auto clamp | `capture/DualOutputEngine.kt`, `capture/ThermalWorkloadMonitor.kt` | Per-group budgets are clamped by `effectiveEncodedCap()` before `OutputPacingActuation.applyBatch()` and `publishEncodedCaps()`; up to 8 group caps are published. Never raises an ASI cap. |
| Single sustained window | `capture/EncodedWorkloadGovernor.kt` | Verified `multiStreamSustainedExcess` counts as sustained group pressure directly, avoiding a redundant second 10 s wait. |

No saved profile, resolution, bitrate, audio policy or destination list is silently lowered;
the user's configured profiles remain unchanged.

## Tests and verification

- New JVM policy tests: `app/src/test/java/.../capture/MultiStreamThermalOptimizationTest.kt`
  (8 tests: aggregate 60→30 cap + slots without backpressure, single/shared-group exclusion,
  unknown/burst rejection, hot battery/CPU escalation, gradual heat recovery, Smart Auto
  advisory clamp, critical startup refusal, slow-destination isolation).
- New static wiring checks: `scripts/test_multistream_thermal_optimization_wiring.py` (6 tests).
- Updated existing static wiring assertions in `scripts/test_asi_safety_wiring.py` and
  `scripts/test_thermal_integration_wiring.py`; local Python static suite **457 OK**,
  `check_duplicate_imports.py`: 1002 Kotlin files, 0 duplicates.
- CI `51883761351` **SUCCESS** (`verify_only=true`, `skip_emulator=true`): compile, all Gradle
  JVM/module tests, UI render, lint. Intermediate failed fixed-forward runs `51881668424`,
  `51881951960`, `51882742603` were corrected in `08454a6`, `117369d`, `c202bbd`.
- CI `51884739528` **SUCCESS** (`release-verification.yml`): release build/lint, development
  signer, zipalign/apksigner/DEX/16 KB native page checks. APK SHA-256
  `b36bcec67a857665a4554947a135f4c15fe36a2b0a5518601e4f600074b2f089`; artifact
  `release-verification-c202bbd57497edf88acc12f8eac875675bd5fc5b`.

## Honest limits

- OS thermal status, forecast headroom, battery temperature and `/proc` CPU share are
  observations/proxies, not SoC temperature; `62,208,000 px/s` and the heat thresholds are
  conservative engineering assumptions, not device-calibrated limits.
- **DEVICE QUALIFICATION REQUIRED**: real Samsung Galaxy S25 Ultra (and at least one lower-end
  device) 30 min / 1 h / 2 h+ multi-stream soak comparing device heating, `MediaCodec` encoded
  FPS, audio continuity and slow-destination isolation before/after this change.
- Emulator instrumentation remains **NOT PASSED** (runner emulator environment unavailable);
  it was skipped with `skip_emulator=true`, which does not skip release gates.
- Prior portrait-flashing and mixed-orientation/capture-stop fixes on this branch remain
  intact; their physical-device qualification also remains pending.
