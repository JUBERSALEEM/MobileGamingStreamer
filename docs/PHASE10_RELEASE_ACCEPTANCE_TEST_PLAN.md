# Physical Acceptance Test Plan — Samsung Galaxy S25 Ultra and Lower-End Android Devices

**Status: `DEVICE PENDING` / `OWNER ACTION REQUIRED`.** This is a repeatable test plan, **not** a record of completed device tests. No physical device, emulator instrumentation, receiver observation, or thermal chamber run was executed in the production of this plan.

Baseline: branch `arena/5d8f3871-mobilegamingstreamer`; thermal actuator `43e0551`; startup/thermal admission `cb80945`; version `0.5.84` / versionCode `95`.

## 0. Four FPS quantities — never conflate

| Quantity | Where to read it | What it proves | What it does NOT prove |
| --- | --- | --- | --- |
| **Preview FPS** | Studio preview / `localMonitorBudgetFps` / `previewCommandFps` in Diagnostics export | Local UI draw cadence and `ThermalWorkloadMonitor.previewFps` | **Not** encoded workload reduction. |
| **Encoder input FPS** | `VideoPipelineProbe` / source-frame submission cadence; `StreamBase.setRuntimeEncodedFpsCap` applied value (`lastSetterFps`) for classic shared engine; `OutputFrameClock` + `OutputFrameMailbox` pacing cap (`encoderGroupAdmissionFpsCaps`) for independent `DualOutputEngine` | Frames offered to `MediaCodec` input / GL cadence | **Not** confirmed MediaCodec output or receiver playback. |
| **Actual encoded FPS** | `OutputPipeline.measuredFps()` / `ActiveWorkloadSummary` `measuredFps` (MediaCodec `acceptEncoded` output-buffer count per generation); classic engine `measuredFps` / `EncoderCadenceTracker` | Real encoded output frames produced on-device | **Not** receiver-reported playback or viewer-visible smoothness. |
| **Receiver-reported FPS** | YouTube Studio / third-party ingest dashboard / RTMP receiver stats | End-to-end delivered rate | Cannot be inferred from any local cap or setter value. |

For every row below, record all four quantities with timestamps and the exact `configKey` (`WxH@fps`) and `encoderGeneration`. If a quantity is unavailable, write `UNKNOWN` — never substitute a requested or paced FPS for a measured one.

## 1. Common recording sheet (per run)

Record: device model, Android API, build/versionCode, APK SHA-256, build variant/signing certificate SHA-256, capture mode (single/dual), profile(s), orientation(s), audio mode (`MIC`/`GAME`/`NORMAL`/`BALANCED`), network type and measured uplink, start/end wall time, and:

- Battery temperature in °C (label **battery proxy, not SoC/CPU temperature**), battery %, charging state.
- `PowerManager.currentThermalStatus` (0–6) and `getThermalHeadroom(10)` where available (API 30+), with sample age.
- Power-save mode, `MemoryInfo.lowMemory`, app PSS and available/total RAM, estimated app CPU %.
- Actual encoded FPS, bitrate (kbps), dropped frames, transport queue/backlog and retry episodes, network stability.
- Audio continuity (gaps, repeats, echo, noise suppression state).
- Intervention events: thermal policy level transitions, `FPS_STEP_DOWN`, governor cap decisions, OS emergency stop, adaptive recovery steps, user retries, projection interruption.
- Redacted Diagnostics export (no stream keys, RTMP URLs with keys, OAuth tokens, account identifiers, or private credentials).

Devices: at least (a) Samsung Galaxy S25 Ultra / equivalent flagship, (b) mid-range 1080p60-capable phone, (c) lower-end device (low-RAM / modest codec capability). Start each device from a cool state (OS thermal status 0–1, battery <40 °C); note if cooling is not achievable and treat the run as warm-start evidence, not a cool baseline.

## 2. Single-stream test

| Case | Profile | Purpose |
| --- | --- | --- |
| S1 | 1080p60 | Mainstream high-cadence sustainability |
| S2 | 1440p30 | Default-resolution conservative workload |
| S3 | 1440p60 | **Only** if device/encoder qualification and cooling allow; otherwise record `NOT ATTEMPTED / UNSUPPORTED` |

For each case: start from GO LIVE consent through encoder start, ingest confirmation, and receiver playback; run at least 30 minutes; then stop cleanly and immediately restart once (session retirement + fresh consent check). Verify:
- Google sign-in (when YouTube selected) completes via account picker and consent, no error 10, `CONNECTED` state, and YouTube Studio shows Live.
- On sustained OS status ≥3 / headroom ≥0.9 / battery ≥43 °C, governor reduces actual encoded FPS 60→30 and, for a 30 FPS request, 30→15; **resolution, bitrate and audio remain unchanged**; applied cap reaches `VideoEncoder.setForceFps` (`lastSetterFps`) and `GlStreamInterface.forceFpsLimit` on the classic path, or `OutputFrameClock`/mailbox pacing on the independent path.
- Actual measured encoded FPS and receiver-reported FPS reflect the reduction (not just preview FPS).
- OS status ≥5 triggers `controlled_session_stop` with an honest user message; no restart until cooled.
- Audio remains continuous while video workload adapts; no crash/ANR, no credential leakage in diagnostics.

## 3. Multistream test

| Case | Scenario | Required evidence |
| --- | --- | --- |
| M1 | Two simultaneous destinations (e.g. YouTube Direct + Manual RTMP) | Per-destination `status`, `measuredFps`, bitrate, drops, transport generation, `deliveryStats`; no shared-encoder corruption. |
| M2 | Different orientations / profiles if supported (independent `DualOutputEngine`) | Per-group `configKey`, `encoderGeneration`, `measuredFps`; incompatible combinations refuse with named reason before allocation. |
| M3 | One destination disconnects | Sibling stays live with unchanged audio and video; disconnected destination retries within `StreamConnectionPolicy` bounds (5 attempts, 2–30 s backoff, 120 s episode) or stops permanently on auth/TLS/endpoint errors. |
| M4 | One destination becomes slow | Backpressure/drop counters grow on that destination only; healthy sibling not downgraded; `VideoBacklogPolicy` bounds queue. |
| M5 | Thermal pressure during simultaneous streaming | Per-group caps reduce actual encoded FPS without killing healthy sibling or audio; OS emergency stop applies to whole session only when required. |
| M6 | Stop one output without terminating the other | `stopSecondaryStream` / `stopExtraStream` / `stopPrimaryStream` behaviour is destination-scoped; remaining output continues. |
| M7 | Full session stop and immediate restart | Old encoder/socket/capture generations retire (no stale SPS/PPS/VPS), fresh consent accepted, no leaked service/socket/notification. |

## 4. Long-duration progression

1. **30 minutes** (single + multistream) — baseline stability.
2. **1 hour** — sustained thermal equilibrium, cooldown/recovery steps (120 s stable cool window), audio sync listen check.
3. **Longer sessions (2 h+)** — only after 1 h passes cleanly; extend in 1-hour increments with bounded periodic diagnostics exports.

**Do not claim six-hour stability without completing an actual six-hour physical test.** A 16 KB page-size / native-library runtime check requires the packaged artifact on an Android 15+ device (`getconf PAGE_SIZE` = `16384`) and is also `DEVICE PENDING`.

## 5. Owner-side prerequisites before any device run

1. Google Cloud Console Android OAuth client registration for exact package + SHA-1 (see `docs/YOUTUBE_ACCOUNT_CONNECT.md`), YouTube Data API v3 enabled, consent screen testing users added.
2. An installable build artifact with recorded SHA-256 (release APK from `release-verification` CI, or an owner-signed `playRelease` AAB/APK once production signing env vars are supplied).
3. Real Google account with a YouTube channel and broadcasting eligibility, plus a test RTMP receiver.

No result in this plan may be marked PASS until the corresponding physical session and receiver observation are actually recorded.
