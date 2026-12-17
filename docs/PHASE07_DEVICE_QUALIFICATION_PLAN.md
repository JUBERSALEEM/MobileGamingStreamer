# Phase 07 — physical-device qualification plan (NOT EXECUTED HERE)

This document is a **plan and a checklist, not a result**. No physical
device was available in this environment, no `adb`/`emulator` session was
run against a real device, and no numbers below are measured. Every
device-side pass condition is written as **NOT VERIFIED** until someone
executes this plan on the listed hardware and reports real measurements.
Do not read this file as a quality claim. The current selected pure-Kotlin
JVM harness reports 974 tests across 123 classes; those sources compile and
pass the harness contracts, but this is not an Android app/module compile and
says nothing about a real stream on a phone. Current hosted Android workflow
results are tracked separately in `docs/PHASE_COMPLETION_LEDGER.md`.

| Device class | Target device (reference) | Role |
|---|---|---|
| Flagship (reference) | Samsung Galaxy S25 Ultra (Android 15) | Go Live selection, ≥60 min BGMI, multistream |
| Mid-range | Samsung Galaxy A55-class | 720p30/60 admissions, thermal cap path |
| Low-end | 4 GB-class, budget or older-flagship | Conservative 720p30 path, honest UNKNOWN, bounded attempts |

Each section lists what to verify and how. Any step that cannot be measured
is marked **NOT VERIFIED**. Do not turn "it seemed fine" into a pass.

---

## 1. Build and install

1. Build from the exact commit under test (do not use an older APK):
   - `./gradlew :app:assembleDebug` and install to the device (or use the
     authorized APK workflow for a release-variant candidate).
2. Confirm the app version in the APK matches the commit being qualified.
3. Confirm the video capture service can start: **NOT VERIFIED** until you
   see a stream start.

**Local toolchain limitation:** this checkout has no Gradle wrapper, Gradle
installation, Android SDK, or full JDK 17; required Maven repositories are
outside the sandbox's local network allowlist. The selected pure-Kotlin JVM
harness (`tools/jvm-harness/run-pipeline.py`, 974 tests / 123 classes) does not
compile Android/Compose/EGL glue. Hosted Android workflow results for run #902 and the exact tested `0.5.80` candidate
are recorded in `docs/PHASE_COMPLETION_LEDGER.md` and `docs/PHASE10_ANDROID_INTEGRATION.md`.
The bounded ADB reconnect/diagnostic changes were exercised, but the emulator lost its ADB device;
physical-device and receiver checks remain pending. Do not infer an APK build from the JVM result.

---

## 2. Go Live selection (Smart Auto default)

1. Build a real encoder evidence bundle for the device under test: the
   platform codec list is read for the session orientation once per GO LIVE
   (see `EncoderEvidenceReader` / `ProductionCapabilityCache`).
2. Select a scene, a single destination (or two for multistream), leave
   Smart Auto as the mode, and GO LIVE.
3. Record:
   - the reported selection (resolution × FPS, e.g. `1080p · 1920×1080 · 60 FPS`),
   - the stated honest state (SUPPORTED / UNKNOWN / UNSUPPORTED — the
     selection never presents a rung as sustainable that is not),
   - any conservative step-down (FPS cap for thermal/memory, conservative
     720p30/2000 kbps-when-upload-unknown) — the reason text explains it.
4. **Pass:** the chosen configuration is either the requested rung or a
   visibly step-down one, and the reason text names the honest cause.
   **Never a bare "HIGH" with no evidence line.**
5. Toggle Smart Auto → High Quality / Performance / Custom and confirm the
   ladder respects the mode: PERFORMANCE stays ≤1080p30, CUSTOM runs the
   saved values exactly (no search), High Quality prefers resolution
   before FPS.
6. **Pass conditions:** every ladder rung respects the requested quality as
   a ceiling; no rung is ever chosen above the request or above the saved
   bitrate ceiling.

**NOT VERIFIED:** what Smart Auto actually selects on each device class.

---

## 3. Evidence promotion ladder in a live session

The four-layer qualification model exists for exactly this device path.
Do not confuse the layers:

| Tier | Meaning |
|---|---|
| ADVERTISED | Platform codec list says the codec accepts this configuration |
| INIT_VERIFIED | A real encoder init'ed for this exact configuration |
| RUNTIME_PROVEN | Real encoded frames produced at ≥70% of target FPS over ≥3 s window |
| SUSTAINED | ≥120 s of uninterrupted healthy windows (not a short burst) |
| UNSUPPORTED | Real failed init or complete negative advertisement |
| UNKNOWN | Evidence incomplete or unreadable — never selected as proven |

Code-side closure (this mission):

1. `CapabilityRules.sustainable()` consumes the real ledger evidence: a
   healthy, exact-config runtime window (≥3 s, ≥70% ratio, ≤1 stall) or a
   ≥120 s sustained window is SUPPORTED; everything else is honest. An
   unhealthy or short window, a stale generation, a mismatched key, or a
   never-tested config never promotes.
2. First-time startup never requires historical evidence: a first session
   with no ledger record stays ADVERTISED/INIT_VERIFIED — never SUSTAINED.
   No rung is lowered merely because no history exists; a step-down requires
   real evidence (a failed init, a runtime-evidence threshold breach, an
   honestly-labeled UNKNOWN).
3. The evidence is generation-fenced (a codec replacement invalidates the
   whole ledger) and exact-config (orientation/resize/FPS change produce a
   different key and inherit nothing).
4. `RuntimeEvidenceLedger` drops degenerate/non-monotonic/stale-generation
   windows and resets the rolling window on a single unhealthy window.
5. Every selection carries an explicit evidence source (`EvidenceSource`):
   `RUNTIME_PROVEN` only after a healthy exact-config runtime window,
   `SUSTAINED` only after an exact-config sustained window with no
   contradictory unhealthy runtime evidence, `INIT_VERIFIED` after a real
   encoder init, `ADVERTISED` for platform-codec-list advertisement only,
   `UNKNOWN` for incomplete/unreadable evidence. An unhealthy exact-config
   runtime window is never described as runtime-proven, and a sustained
   claim is never honoured against a contradictory unhealthy window — the
   reason text shows the lower honest tier instead.
6. The review/status reason labels the evidence type (`runtime-proven`,
   `sustained-local`, `init-verified`, `advertised, not runtime-proven`,
   `unverified`) rather than hiding the distinction, so a selection that
   is only advertised is identifiable as such in the UI.

1. During a session, record where the ledger reports the key:
   `WxH@fps` (e.g. `1920x1080@60`) — it is orientation-specific and
   generation-fenced, so it does not survive a codec replacement.
2. Confirm the promotion happens only through real production evidence
   (encoded frames + timestamps) — the ledger is not fed from UI state.
3. Confirm a runtime window below threshold (e.g. 25 fps-class production
   at 60 fps target) is **not** reported as SUSTAINED, and the recovery
   path treats sustained-evidence claims against a bad runtime window as
   unverified (see `RecoveryIntegrationTest`).
4. Confirm the review/status lines label UNKNOWN honestly rather than
   presenting it as a verified-safe configuration.

**NOT VERIFIED:** the actual promotion rate on real devices.

---

## 4. ≥60-minute BGMI run

1. Start BGMI, allow the stream to run in the foreground with BGMI in the
   game, and leave the floating controls overlay visible.
2. Record every 10 minutes: CPU temperature (device telemetry), free RAM,
   encoder/transport health from the dashboard, the actual FPS the
   receiver sees (RTMP stats / YouTube health).
3. **Pass:** the stream stays live for the full minute window, the video
   pane does not freeze, the audio does not drift more than noticeable
   (A/V continuity), and the dashboard does not report a failed output.
4. Confirm no uncontrolled re-init loops: recovery is bounded
   (max 3 attempts per session, ≥10 s cooldown).
5. **NOT VERIFIED:** all numeric results here.

---

## 5. Recovery and replacement verification

Code-side closure (this mission):

1. One bounded plan per group, never over an in-flight rollback: the engine
   refuses a recovery plan at the decision point when a rollback is pending
   (`hasUncertainRollback`), and a pending plan owns the group until its
   terminal record resolves.
2. Bounded attempts with ≥10 s cooldown: a plan consumes a bounded attempt
   only when it actually engaged the switch (`ABORTED_PREPARE_FAILED`,
   `ROLLBACK_UNVERIFIED`, `COMMITTED_DOWNSTREAM_VERIFIED`,
   `ROLLED_BACK_VERIFIED`) — a validation rejection or superseded/expired plan
   never spends the budget.
3. Known-good advances in exactly one place (`observeMediaGraphTransactions`)
   on verified commit/rollback; it never advances on a local rejection or a
   failed rollback. A stale pending plan (fenced at an old codec generation)
   is cleared without consuming the attempt or mutating known-good.
4. The candidate is verified before commit (fresh frames, lineage, format,
   FPS and bitrate all checked in `observeMediaGraphTransactions`); a failed
   replacement is rolled back to the last known-good configuration, and
   restoration that cannot be verified does not mark healthy or publish.
5. A generation change clears every ledger/attempt/known-good — no stale
   session state survives.

Device checklist:

1. Trigger a bounded recovery where possible (real device pressure, or a
   controlled test build that simulates a codec stall):
   - confirm a plan is bounded (strictly cheaper than the failed rung),
   - confirm a plan is verified before committing (real downstream
     verification, not a setter return),
   - confirm a verified rollback restores the last known-good configuration
     and that known-good advances only after verified commit/rollback.
2. **Pass:** the stream returns to a healthy configuration and the ledger
   resets the new generation's evidence cleanly.
3. **NOT VERIFIED:** device conditions. The JVM harness covers the
   decision logic; physical recovery is not proven here.

## 6. Multistream admission

1. Add a second destination (YouTube + RTMP).
2. Record: encoder admission result, shared vs independent encoder groups,
   the review plan's stated concurrency consequence (one shared codec vs
   encoders at a time).
3. Confirm the concurrency gate never presents an oversubscribed config as
   proven; multi-encoder aggregate budget caps 60→30 fps only when the
   aggregate pixel-rate heuristic exceeds advertised performance points.
4. **Pass:** one group runs shared (one codec); several independent groups
   are admitted only when the runtime plan allows it and the alternative is
   honestly reported.
5. **NOT VERIFIED:** admission under real device load.

## 7. Preview / overlay impact

1. Keep the floating control overlay visible during the BGMI run.
2. Confirm the overlay refresh does not push the stream to a stalled
   state and the overlay does not consume frames in the render owner.
3. Confirm the preview (if attached) does not block the encoder; the
   preview and encoder share the render owner without a frame leak.
4. **NOT VERIFIED:** visual/thermal impact.

---

## 7b. Code-side closure: failure classification and hot path

Code-side closure (this mission). The device-side checklists above remain
**NOT VERIFIED**.

### Failure classification (Sec 3)

Every failure source now carries its honest category until the failure is
routed:

| Source | Category | Honest outcome |
|---|---|---|
| Codec drain death (`OutputPipeline.reportDrainDeath`/`fanout` member death) | DRAIN_ERROR | Increments the group's bounded drain-error evidence; only after real windows do we recover |
| Encoder init failure (`startEncoder`/`eglCreateWindowSurface`/presenter construction) | INIT_FAILURE | Honest failure; the sweep never proposes recovery on synthetic evidence |
| Transport/destination write failure (`fanout` member send, `audioDeliveryFailed`) | NETWORK | Reconnect/destination path; never a codec downgrade |
| Presenter failure (`postPresenterFailure`) | INTERNAL | Isolated to the output; no fabricated recovery evidence |
| Render worker/loop exception | INTERNAL | Isolated; no recovery evidence |
| Capture termination (`producer_timestamp_stalled`, `latch_failed`, frame deadline) | — | Re-consent behavior (fresh capture session), never an encoder restart |
| Network/auth/destination rejection | NETWORK / AUTH_REFUSED | Honest lifecycle failure; never recovered by the encoder path |
| Thermal/resource failures | — | Safety controls own the recovery; the encoder never re-initializes on thermal grounds |

Only policy-recoverable categories (DRAIN_ERROR, INIT_FAILURE, OUTPUT_STALLED,
INTERNAL — and only then through real monitor windows) feed the bounded
recovery bookkeeping. UNKNOWN is never recoverable. No wrapper around
`outputFaulted()` exists: every source routes through
`outputFaulted(id, message, category)` and the category is preserved.

### Hot path (Sec 6)

- No per-frame codec enumeration, no per-frame evidence/recovery
  bookkeeping allocation, no per-frame evidence-window samples: the evidence
  sweep (`sweepEncoderHealth` / `adaptSpeculativeWork`) runs once per 2 s
  window and consults the bounded session cache.
- No render-thread blocking waits; `runOnRenderOwner` submits commands on the
  render owner rather than blocking it.
- No Bitmap/ImageReader in the video path: GPU → EGL capture surface → direct
  MediaCodec input surface → EGL WindowSurface (existing direct delivery,
  preserved).
- Streaming > preview/overlay/chat priority is preserved: the encoder is
  presented first in the render owner; preview/scene work does not starve
  the encoder path.
- Bounded maps: runtime ledger ≤ 32 keys, capability cache ≤ 2 orientations,
  recovery controllers/counters bounded to groups, transaction history bounded.
- Unavoidable allocations (documented, not hidden): the per-render-wake
  `snapshot()` copy is cached by `renderSnapshotCache`; the per-2 s sweep
  allocates its small local maps (`healthWindows`, `workloadDetails`,
  `observedBackpressure`). These are bounded and infrequent, never per frame.

### Receiver A/V sync

- A/V sync is NOT VERIFIED on physical hardware. Source-side, audio/video
  are presented to the same capture/socket clock and the receiver A/V sync
  is only a device checklist item (Section 4).

---

## 8. What this plan deliberately does NOT claim

- Performance on the physical device. Nothing here is measured.
- Camera/codec quality scores.
- Capacity numbers for the three device classes.
- Android compilation, packaged APK install, or any hosted CI result here
  — noted separately in the mission report.

## 9. Honest status line

> Device proven is NOT claimed. JVM harness alone is not Android
> compilation; Android compilation alone is not device performance.
