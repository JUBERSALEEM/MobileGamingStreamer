# Portrait screen flashing (phone + stream): findings and fixes

Branch: `arena/5d8f3871-mobilegamingstreamer`
Verified code SHA: `079c48beced00013830f32104fdc2b1568c62a2e`
Reported symptom: flashing appears **both on the phone screen and on the stream** while streaming in portrait.

## Why both surfaces flash together

Flashing on the phone and the stream at the same time points to the **shared capture surface**, not just a shader or the Compose UI. Every destructive capture resize does `VirtualDisplay.setSurface(null)` -> replace `SurfaceTexture` -> `VirtualDisplay.resize(...)` -> `setSurface(...)`: that detaches the surface Android is capturing (visible on the phone as the capture indicator/surface blinking) and stops producer frames to the encoder (visible on the stream as a gap/black flash).

### Confirmed defect 1 — capture size taken from the OUTPUT scene aspect
In `RtmpBroadcastService.startDualIfPlanned()`:

```kotlin
val composition = BroadcastSceneHolder.programmeScene()
val sourceWidth = composition.aspect.width   // 1080 for a portrait scene
val sourceHeight = composition.aspect.height // 1920 for a portrait scene
engine.start(sourceWidth, sourceHeight)
```

`DualOutputEngine.start()` uses these numbers to create the **capture** `VirtualDisplay`. A portrait scene's *output canvas* (1080×1920) is not the phone's *capture surface* (e.g. S25 Ultra 1440×3120 portrait or 3120×1440 landscape BGMI). On a portrait session, the engine therefore starts with a guaranteed-wrong display size, and Android's `onCapturedContentResize` immediately forces the destructive detach/resize/reattach cycle — the first flash.

**Fix:** start the engine with real `screenMetrics()` (device display width/height/dpi). API 34+ `onCapturedContentResize` remains authoritative for the selected app's bounds, but startup no longer manufactures a mismatch.

### Confirmed defect 2 — no settling for `onCapturedContentResize` bursts
`MediaProjection.Callback.onCapturedContentResize` can deliver a rapid portrait/landscape burst while a game rotates or the phone is held in portrait. Both `DualOutputEngine` and `ReferenceSceneSource` fed **every** callback straight into their size mailboxes; `applyPendingCaptureSize()` / the scene `tick` then executed a full `setSurface(null)` + `replaceCaptureSurface` + `resize` + `setSurface` on each iteration. A transient size that immediately reverted to the live size still caused an irreversible rebind, and alternating sizes caused repeated flashing.

**Fix:** new pure `CaptureSizeSettler` (`settleMs = 200L`, `minApplyGapMs = 600L`) used by both capture engines:
- a burst that returns to the currently applied size cancels the pending resize (zero surface detach);
- only the newest size stable for 200 ms is released, and two destructive rebinds are at least 600 ms apart;
- a real, persistent size change still applies once, so scene framing and the freshness deadline stay authoritative.

### Contributing HUD staleness fixed
`FloatingControlService.refreshBroadcastState()` (1 s ticker) did not read persisted `KEY_CAPTURE_STATE`, `KEY_CAPTURE_SOURCE` or `KEY_OUTPUT_ORIENTATIONS`, so the capture-interruption card and `DEGRADED` chip could go stale on periodic refresh even when the status broadcast had already announced the stop. It now reads those persisted values and refreshes the card/orientation line.

## What is not claimed
- No device trace or receiver recording was captured in this workspace; physical S25 Ultra portrait verification is still **DEVICE PENDING**, and emulator instrumentation **NOT PASSED** (skipped).
- Rotating the phone while MainActivity is foreground still recreates the Activity (no `configChanges` in the manifest), which can produce a brief system rotation flash; this change deliberately does not alter Activity lifecycle without device proof.

## Verification
| Check | Result |
|---|---|
| Local Python static suite (446 existing + 5 new portrait wiring tests) | **451 OK**, 0 failures |
| `scripts/check_duplicate_imports.py` | 1000 Kotlin files, 0 duplicate imports |
| CI `verify_only=true, skip_emulator=true` run `51827848166` (`079c48b`) | **SUCCESS** — compile, all Gradle JVM tests including `CaptureSizeSettlerTest`, UI render, lint |
| CI `release_verification_only=true` run `51829169482` (`079c48b`) | **SUCCESS** — release build, lint, dev signer, zipalign/apksigner, DEX, 16 KB native page check; artifact `release-verification-079c48beced00013830f32104fdc2b1568c62a2e` |
| Failed intermediate CI `51826649903` | Test clock baseline in `CaptureSizeSettlerTest` (fixed forward in `147db17`/`079c48b`) |
