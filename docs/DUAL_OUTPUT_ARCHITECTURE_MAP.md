# Dual-output architecture map (historical snapshot)

> This is an older branch snapshot, not current verification evidence. In particular,
> current code has capture ownership gating, a CONNECTED/media-sent distinction,
> and later lifecycle hardening. See [PLAY_DEVICE_MULTISTREAM_ACCEPTANCE.md](PLAY_DEVICE_MULTISTREAM_ACCEPTANCE.md)
> and [PLAY_PUBLISH_AUDIT.md](PLAY_PUBLISH_AUDIT.md) for the current audit and unexecuted device gates.

Branch: `arena/42b54d32-mobilegamingstreamer`
Scope: independent multi-destination streaming (YouTube Direct and Custom RTMP
at different layouts, for example 2560×1440@60 and 1080×1920@60).

**Verification status of this document:** the code paths below are CODE
VERIFIED (read in source) and CI VERIFIED (Development CI and Emulator Smoke
green on the commit that adds this file). **Nothing here is DEVICE VERIFIED.**
The Samsung Galaxy S25 Ultra acceptance run (directive §11) has not been
performed. `docs/DUAL_ENCODER_ARCHITECTURE.md` is the earlier Phase 1 review
and is kept as history. This file describes the code as it is now.

## 1. GO LIVE call path

1. `MainActivity` GO LIVE (`registerForActivityResult`): `resolveDestinationPlan`
   calls `DestinationRouting.route(requested, liveCapabilityProbe())`.
2. A refusal (`Refusal.describe()`) sets the status line and starts nothing.
3. If the routing result is **independent** (`usesIndependentPipelines`), the
   intent carries only the v2 plan (`DestinationPlanCodec`). The shared v1
   extra is not sent.
4. If the result is **shared** (every destination has the same rendering),
   `LiveOutputPlan.build` validates the single profile. The v1 extra and scalar
   extras are sent, and the existing shared path runs.
5. `startForegroundService(ACTION_START)` → `RtmpBroadcastService.startBroadcast`.
6. `startBroadcast` registers the `MediaProjection.Callback` (onStop ends the
   session), then decodes v2. A v2 plan that is present but unreadable is
   **refused**. It never falls through to the shared path.
7. `startDualIfPlanned` runs only when the plan has independent entries. It
   returns `true` on every path after that point, so `startBroadcast` returns
   and the shared path never starts.

## 2. Capture ownership

| Path | MediaProjection | VirtualDisplay | Notes |
| --- | --- | --- | --- |
| Independent (dual) | one, from the service | **one**, created by `DualOutputEngine.createVirtualDisplay` | The shared path is not started. |
| Shared (single profile) | one | one, created by `ScreenSource` or `SceneSource` | Unchanged. |
| H.264 capture test (`ScreenCaptureService`) | its own projection | its own | **Known risk**: it is started from `MainActivity` (~846) and is not guarded against running during a live session. |

Single-owner rule for the dual path: the engine is the only creator of a
VirtualDisplay, and the service never starts `ScreenSource` after a dual start
has been accepted.

## 3. Per-destination pipeline (`OutputPipeline`, one per destination)

- **Profile:** the destination's own profile (dimensions, orientation, fps,
  quality). Nothing is copied from another destination.
- **Geometry:** `OutputTransform.resolveFor` maps the shared source into that
  output's placement (fill/fit, crop, pan). Rejections are reported, not
  rescaled.
- **Encoder:** one hardware AVC encoder per pipeline (`OutputPipeline.startEncoder`).
  Bitrate is `effectiveVideoBitrateKbps()`, VBR. Output is drained on its own
  thread.
- **Surface:** one EGL window surface per pipeline, on the shared EGL context.
- **Transport:** one RootEncoder RTMP client per pipeline (`connect(url)`).
  `release()` disconnects it.
- **Video delivery:** `client.sendVideo` runs in the drain loop. If the loop
  dies while running, `onFatal` fails that output (see §7). The loop no longer
  stops silently.

## 4. States

Per output (`PipelineLifecycle`): `IDLE → STARTING → LIVE`, and `FAILED` or
`STOPPED`.

- `STARTING`: encoder and/or transport coming up. Not delivering media.
- `LIVE`: set only in `onConnectionSuccess`, after the transport connects.
  The service publishes LIVE only when **every** output is LIVE (`allLive`).

**Gap:** the directive asks for separate states for *capture initialised,
encoder initialised, RTMP connected, media produced, packets delivered* and
*destination confirmed*. The code has only STARTING and LIVE per output, plus
the frame counter. The missing states are **not implemented**. See §9.

## 5. Audio

- One `AudioSource` and one `AudioEncoder` (AAC, 48 kHz, 128 kbps) are shared by
  all outputs. Both outputs therefore share one audio timeline.
- The same encoded buffer is sent to each LIVE output. The library clones it
  per sender (per the comment in RootEncoder 2.8.1; not re-verified in the
  library source).
- **Decision:** one AAC encoder feeds all outputs. This is safe only because
  every output uses the same audio parameters. A future per-output audio
  setting would need separate encoders.
- **Failures:** if the source or encoder cannot start, the whole session is
  refused (no silent video-only stream). A send error to a LIVE output fails that
  output and is reported. A send error before the transport is LIVE is logged,
  not treated as a fault.

## 6. Routing rules (`DestinationRouting`)

- All destinations share one rendering: **shared** path, one encoder.
- Otherwise: **independent**, one pipeline per destination.
- The ceiling counts **encoders** (destinations), not distinct profiles, because
  every destination on the independent path has its own encoder. The ceiling is
  `DualOutputPlan.MAX_INDEPENDENT_PIPELINES = 2`.
- Refusals name the destination and the cause: `NoDestinations`,
  `MissingEndpoint`, `InvalidProfile`, `UnsupportedOutput` (this device cannot
  encode that size or fps), `TooManyOutputs`.
- No downgrade, no hidden fallback profile, and no silent sharing.

## 7. Failure and rollback policy

- **Before all outputs are LIVE:** the session is all-or-nothing. Any output
  failure, or the 25 s startup deadline (`STARTUP_TIMEOUT_MS`), stops the whole
  session. The message names the outputs that did not connect.
- **After all outputs are LIVE:** one output failing is isolated. The session
  continues while another output is LIVE, and the status reports the count
  (`Partly live (n of m)`). The session ends when no output is active.
- **Engine start failure:** `DualOutputEngine.start` refuses unless every output
  got its encoder. The refusal names each output and its cause
  (`refusalSummary()`). Everything created is released.
- **Teardown:** one-shot (`released` guard). Order: VirtualDisplay, render
  thread join, pipeline encoders and sockets, audio, capture surface and
  texture, then EGL.
- **Refused starts do not arm the STOP latch**, so the user's immediate retry
  is not swallowed.

## 8. Code that is not on the independent path

- `DualOutputPlan.decide` has **no production caller**. It is used only by
  tests. It duplicates the routing rules and **must be deleted with its tests**
  so that the planner has one source of truth. This is open.
- `MultiRtmpStream`, `DualRtmpStreamClient` and `ExtraOutputSlot` serve the
  shared single-profile path (library fan-out on one encoder). They are not used
  on the independent path.
- `H264SurfaceEncoder` is used only by the capability probe and the capture test.
- `LiveOutputPlanCodec` (v1) is sent only on the shared path.

## 9. Open items and risks (not closed)

1. **Device acceptance not run.** No S25 Ultra evidence exists. Whether the
   device can run two encoders at 2560×1440@60 and 1080×1920@60 at once is
   unverified.
2. **Missing lifecycle states** from directive §4 (see §4 above).
3. **Dead planner** `DualOutputPlan.decide` (see §8).
4. **H.264 capture test** can run alongside a live session (see §2).
5. **Thread safety:** the engine's `state` is written from the render, audio and
   encoder callback threads. This follows an existing pattern and is not yet
   synchronised.
6. **Unverified in this sandbox:** no gradle, adb or emulator locally. Every
   compile and test result comes from CI.
