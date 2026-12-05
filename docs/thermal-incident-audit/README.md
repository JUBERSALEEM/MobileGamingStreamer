# Thermal incident audit — multistream overheating (S25 Ultra)

This directory holds the source-level audit of the reported heating incident and the
phased remediation plan. It is **audit and planning documentation**, not a device-thermal
certification. No claim here establishes lower heat, lower energy, or sustainable
game-plus-multistream on real hardware.

## Incident (as reported)

- Device: Samsung Galaxy S25 Ultra
- Route: YouTube + custom RTMP, over Wi-Fi, **not charging**
- Scene: screen share centred, with **two still-image layers** (one above, one below)
- No camera, video, or GIF sources
- Symptom: after ~10 minutes the phone became extremely hot; the user observed no benefit
  from prior thermal assurances
- Still missing (asked of the user, not blocking source analysis):
  - exact installed APK build / SHA256
  - per-output resolution, FPS, video bitrate, orientation, assigned scene
  - whether the session used shared encoding or independent encoders
  - scene background/effects (especially blur), audio mode/effects
  - game graphics/FPS and display refresh
  - existing diagnostic export, if any

## Evidence standard

Compile/unit/emulator success does **not** establish lower heat, lower energy, or
sustainable gameplay plus multistreaming. The following are kept strictly separate:

- **Confirmed code behaviour/defects** — verified by reading source and by compiling and
  running the real production Kotlin policies in the local JVM harness.
- **Suspected hotspots requiring device measurement** — plausible from source but not proven
  without a trace of the actual session.
- **Device/platform constraints** — Android/SoC limits that source cannot override.
- **Equal-quality efficiency** — a cooler phone caused by lower delivered FPS is **not** an
  equal-quality efficiency improvement. Any adaptive reduction must be visible and governed
  by an approved user-facing policy.

No physical trace of the user's session has been analysed. Source inspection alone cannot
prove every thermal cause.

## How the audit reproduces findings

`reproduce.py` compiles the **real production policies** (not copied algorithms) with the
local JVM harness and runs the existing contract suites. `PolicyReproduction.kt` holds the
targeted reproductions for the numbered findings below. Results are recorded in
`POLICY-RESULTS.txt`.

This is contract-level reproduction only. It is **not** a thermal measurement.

## Findings

### T01 — Missing physical thermal acceptance
Previous native tests cover ownership, pixels, allocation/startup and related contracts,
**not** sustained game-plus-stream power/heat. Written test plans are not executed evidence.
Physical-device acceptance remains an open requirement (Phase 5).

### T02 — Severe-pressure cap is ineffective for existing 30-FPS streams
`capture/EncodedWorkloadGovernor.kt`:
- Sustained severe status/backpressure capped at a **flat 30 FPS**.
- Critical OS status capped at 15 FPS.
- Reproduced: requested 30 FPS at severe status for simulated 10 minutes **remains 30 FPS**
  (`min(30, 30) = 30` — a no-op). Requested 60 FPS becomes 30. Resolution and bitrate
  unchanged.
- **Phase-1 fix applied**: the sustained-severe cap now scales with the request (at most half
  the requested FPS, floored at 15), so a 30 FPS stream drops to 15 instead of staying at 30.
  Critical OS pressure keeps the hard 15 FPS floor. See `PolicyReproduction.kt` and
  `POLICY-RESULTS.txt`.

### T03 — Encoder governor ignores forecast headroom
`ThermalWorkloadMonitor` samples headroom, and the preview policy (`ThermalWorkloadPolicy`)
uses it (`>= 0.9f` = pressure), but `EncodedWorkloadGovernor.update` received only
status/timestamp/backpressure — **not headroom**.
- Reproduced: high headroom pressure could constrain the preview while the encoded target
  stayed unchanged.
- **Phase-1 fix applied**: `EncodedWorkloadGovernor.update` now accepts `headroom` and treats
  a finite `>= 0.9f` forecast as pressure (same threshold as the preview policy). A forecast
  never escalates to CRITICAL (that is an OS-only signal). Both call sites
  (`DualOutputEngine.adaptSpeculativeWork`, `ReferenceSceneSource`) now pass
  `ThermalWorkloadMonitor.observation.headroom`.

### T04 — Shared path has two cadence owners
`RtmpBroadcastService.kt` calls `setForceRender(true, activeProfile.fps)`;
`scene/ReferenceSceneSource.kt` constrains its own source clock. `RootEncoder` has a separate
forced-render path traversing GL/filter/encoder work. Source-side FPS reduction therefore does
**not** prove actual downstream encoder/render work fell. Trace actual codec
consumption/PTS before claiming a specific rate. Do not blindly disable fallback rendering;
preserve static-frame delivery, keyframes, freshness and A/V clocks.
- **Phase-3 fix applied**: the 2-second heartbeat now realigns `setForceRender` to the
  governor-admitted encoded cap whenever it differs from the applied value, so a T02/T03 FPS
  reduction bites the real render/encoder cadence, not just the source clock. No new
  policy/thread; governor floors, OS emergency stop, isolated slow consumers, static-frame
  delivery, keyframes and A/V clocks unchanged. Best-effort. Verified: 118 thermal/perf +
  246 pipeline pass. Source-level correction, **not** a device-thermal measurement.

### T05 — Admission is compatibility, not sustainability
`EncoderWorkloadAdmission` can admit requests even when performance-point coverage is `false`.
Individual configuration and instance hints do not prove aggregate encoder+GPU+game thermal
sustainability.

### T06 — Heavy defaults and aggregate workload
`DestinationProfile` defaults to 1440p30, approximately 12 Mbps video. Different
orientations/scenes/profiles may require independent encoders. Two independent 1440p60
outputs represent 16× the encoded pixel rate of one 720p30 — **not** 16× measured watts.
Show group count, aggregate pixels/s and total uplink; do not silently override saved settings.

### T07 — Capture/latching happens before output admission
Both native routes can acquire/latch producer frames before applying output cadence. A 30-FPS
encoding target does not necessarily reduce high-refresh projection work, callbacks or
acquisition traffic.

### T08 — Independent-path GPU handoff cost
`IsolatedEncoderSurface` uses bounded RGBA slots, fences/flush, an extra full-output draw and
GPU completion waits. This has cost but also protects healthy outputs from blocked siblings.
Do not remove synchronization or reuse textures prematurely.

### T09 — Full-output scene blur and transition passes
`DirectSceneGlRenderer` uses full-output-size blur targets/passes; transitions render two
scenes and blend. Optional local preview composes separately. Determine whether these effects
were active in the user's case (unknown — no blur setting was reported).

### T10 — Still-image/widget scheduling is over-conservative
Visible IMAGE/TIMER/CHAT/ALERT sources can force continuous cadence even when content is
unchanged. Highly relevant to a screen-share scene with still images, but extra impact may be
small while the game itself changes every frame. Use source revisions/deadlines plus a valid
repeat/keyframe floor.

### T11 — Off-air media lifetime and global invalidation
`BroadcastSceneHolder` unions programme, output scenes, transitions and editor scene. Global
active-video/revision state can invalidate unrelated outputs.
**Important qualification**: `ReferenceSceneStudio` already observes camera UI lifecycle and
clears the editor scene on disposal; the camera provider has explicit UI/broadcast gates. Do
**not** claim a proven offscreen camera leak. Narrower concern: editor video/GIF work when
composition remains attached while Activity is stopped, plus global invalidation coupling.
**Not a leading explanation** for the user's no-video/GIF session.

### T12 — CPU media conversion and GPU uploads
Video uses CPU YUV conversion to bitmap, with up to three active sources and possible 1-ms
no-output retries. Camera conversion is already bounded at roughly 15 FPS and normally a
640×480 pixel request cap; do not call it uncapped 60-FPS full-resolution capture. GIF frames
allocate periodically. Changed bitmaps use full texture uploads. These optional paths are
**unlikely causes** of this incident because the user used only still images.

### T13 — Optional local monitor duplicates composition
Native monitor has another renderer/presenter. No attached request means it avoids GPU draws;
disposal detaches it. Check actual foreground/background lifecycle rather than assert a leak.

### T14 — Packet logging
Pinned `RootEncoder` 2.8.1 `BaseSender` defaults logging on. Local RTMP sender logs
video/audio packets when enabled. The audit found a forwarding `setLogs` method, but no app
invocation disabling all initial/reconnected/extra clients. Measure actual log volume; disable
normal per-packet logs with bounded diagnostics if confirmed.

### T15 — Shared/native backlog asymmetry
Native `OutputPipeline` uses app-level bounded backlog/keyframe recovery. Shared
`MultiRtmpStream` forwards to clients without equivalent app policy. Library queues are
bounded and use pooled copies — not infinite leaks. Transport dropping occurs after encoding,
so it does not itself save upstream GPU/codec work. Wi-Fi uploads still multiply by
destination count.

### T16 — Audio work and allocations
Muted mic can still be captured/processed before zero gain. DSP stages allocate/copy arrays;
effect status and peak checks occur per callback. Mixer is paced at 10 ms — not a busy loop.
Measure before optimizing; preserve audio quality, unmute latency and sample clocks.

### T17 — Secondary UI/persistence/diagnostic overhead
Heartbeat preferences written asynchronously every two seconds. Visible UI/overlay tickers
exist. Glass redraw records per-pane wallpaper/blur. Pipeline recording adds opt-in
sampling/PSS/GC and hashes the APK once. Do not blame decorative UI for background game heat
without traces; use tools-off controls.

### T18 — Over-conservative encoder grouping
Full `DestinationProfile` is the video grouping key, including audio-only fields and exact
named/automatic encoder choice. Reproduced: audio-bitrate-only mismatch → two groups.
Determine reachability through normal UI before attributing to the user. Split audio policy
from true video picture/bitstream compatibility without merging different scenes/crops/
orientations.

## Existing protections that must not be lost

- One projection/VirtualDisplay owner per active native route
- Compatible outputs can share encoders
- Hardware surface-input AVC
- Shared AAC rather than capture per destination
- Direct-screen fast path and caches
- Bounded queues and per-output clocks
- Isolated slow consumers
- Encoded/preview governors and OS emergency stop already exist
- Native reconnect snapshots exclude reconnecting-only groups

## Phases

See `PHASES.md`. Likely incident sequence: **0 → 1 → 2 → targeted 3 → 5**.

Physical acceptance (Phase 5) must include safe repeated matched comparisons, game frame
times, receiver output, thermal trajectory and energy/power proxies with limitations. Never
disable Android thermal protection, raise thermal limits, or conceal quality reductions.
