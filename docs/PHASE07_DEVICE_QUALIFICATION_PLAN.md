# Phase 07 — physical-device qualification plan (NOT EXECUTED HERE)

This document is a **plan and a checklist, not a result**. No physical
device was available in this environment, no `adb`/`emulator` session was
run against a real device, and no numbers below are measured. Every
device-side pass condition is written as **NOT VERIFIED** until someone
executes this plan on the listed hardware and reports real measurements.
Do not read this file as a quality claim: the automated evidence that
existed here (612→617 JVM harness tests, GPU-sync harness, sender-transition
harness, structural wiring scripts) establishes that the code **compiles**
and passes its **JVM** contracts — it says nothing about a real stream on a
phone.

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
| RUNTIME_PROVEN | Real encoded frames produced at ≥70% of target FPS over ≥1 s window |
| SUSTAINED | ≥120 s of healthy windows (not a short burst) |
| UNSUPPORTED | Real failed init or complete negative advertisement |
| UNKNOWN | Evidence incomplete or unreadable — never selected as proven |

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

## 8. What this plan deliberately does NOT claim

- Performance on the physical device. Nothing here is measured.
- Camera/codec quality scores.
- Capacity numbers for the three device classes.
- Android compilation, packaged APK install, or any hosted CI result here
  — noted separately in the mission report.

## 9. Honest status line

> Device proven is NOT claimed. JVM harness alone is not Android
> compilation; Android compilation alone is not device performance.
