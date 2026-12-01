# Multi-stream keyframe, quality and workload audit

## Scope and evidence

Code-reviewed shared RTMP fan-out and independent destination pipelines, source capture, scene composition, quality selectors and saved profiles. The findings below are code defects/risk factors, not proof of the cause of a particular phone's heat or receiver warning. No physical device, YouTube ingest, sustained thermal run or RTMP receiver was available during this audit.

## Findings and changes

1. **Preview rate leaked into broadcast capture.** `ScreenFrameProducer` admitted only 30fps, irrespective of a 60fps encoder request. Broadcast capture now receives the requested rate (maximum of independent outputs, bounded at 60); local preview still defaults to 30. Capture admission uses phase-preserving deadlines so 90/144Hz producer rates do not alias to lower rates. This removes a software cap; it does not prove hardware can sustain 1440p60.
2. **Frame-count GOPs can violate elapsed-time requirements.** Dual output intentionally repeats static frames at 10fps. A codec interpreting a 2-second GOP as 120 frames at nominal 60fps can then wait 12 seconds between keyframes. Both encoder paths now observe encoded PTS/keyframe flags, request an IDR at 2 seconds without an observed keyframe, and retry at most once per second. Observed gaps above 4 seconds are logged. This does not increase static rendering to 60fps just to obtain IDRs. Sync requests remain advisory to hardware; congestion can also prevent timely delivery to the server.
3. **High-refresh minimum-gap pacing lost frames.** Dual presentation used a last-frame threshold: 90Hz -> roughly 45fps and 144Hz -> roughly 48fps for a 60fps request. A separate phase-preserving clock per output now advances deadlines without catch-up bursts. Static repeat policy, shared media epoch and source transforms remain intact.
4. **Repeated GPU storage allocation.** The bitmap compositor used a single texture, redefining its storage every draw and alternating landscape/portrait dimensions. Each output now retains its own texture, bitmap and Canvas; storage is allocated once and subsequent frames use `texSubImage2D`. Terminal output cleanup frees its texture on the EGL owner. Bitmap composition and pixel uploads still exist: this is not zero-copy rendering.
5. **Hardware preflight did not guarantee hardware allocation.** The independent pipeline used a generic MIME encoder lookup. It now selects an advertised matching hardware AVC codec by name, or fails explicitly. No software fallback is introduced.
6. **Global quality controls did not update existing destination profiles.** Resolution/FPS actions now explicitly update the selected destinations' saved field and choose Custom/exact mode atomically. Other fields (orientation, scene, framing and the other quality field) and unselected destinations remain unchanged. A changed profile resets its stale manual bitrate to the profile default. Per-destination editors still edit only one destination. Live/start-in-progress edits are refused.
7. **Upgrade migration could overwrite saved FPS.** Removed the blanket rewrite of all saved profiles to 1440p30. Existing profiles are retained; only missing profiles are seeded from current defaults, with the dedicated vertical default preserved.
8. **A second downgrade after preflight.** Shared encoder prepare previously walked another fallback ladder even for an explicit validated plan. Such plans now attempt only their selected profile and explain failure. Legacy callers with no plan retain their existing fallback behavior. Auto/Performance remain opt-in modes that can select lower settings during preflight; a direct general quality edit selects Custom so that action is exact.

## Workload limitations and next steps

- One shared capture and one audio encoder are retained. Identical outputs still use the shared-video path; differing pictures/resolutions genuinely need separate encodes.
- Real 60fps capture requires more work than the former accidentally capped 30fps source. Fixing fidelity is not itself a power saving.
- At 2560x1440 ARGB, one full-size bitmap is about 14.7 MB. Two such uploads at 60fps move about 1.77 GB/s of pixel data before further copies. Removing allocation churn does not remove this bandwidth. A separately tested GPU-native scene compositor is the principal remaining architectural optimization; replacing the reference bitmap engine blindly risks pixel/transform regressions.
- Two distinct 1440p60 H.264 outputs plus a game can exceed sustained device thermal limits even when each encoder is individually advertised. No code can promise heat-free/lag-free operation. Do not quietly change resolution/FPS to conceal this.
- No new per-frame telemetry/pollers, extra capture owners or audio encoders were added. Diagnostics contain no endpoint/key/account values.

## Regression coverage

- JVM tests: 30/60fps admission and presentation over 60/90/120/144Hz inputs; no post-stall catch-up burst; static repeat floor; media-time keyframe requests/retry bounds and independent cadence; selected-destination quality changes preserve framing/scene/unselected outputs.
- Python wiring checks: requested capture FPS crosses shared/dual boundaries, both encoders use the GOP watchdog, hardware-only allocation, persistent texture updates, exact-plan prepare and non-destructive settings migration.
- Android compilation, full application/module tests and lint must pass in CI. These tests are not physical thermal or receiver acceptance.

## Required physical acceptance before calling this resolved on-device

For shared and dual outputs, test 1440p30 and 1440p60 with gameplay, static scenes, video sources, rotation, reconnection and one congested destination. Inspect each received H.264 SPS and frame timestamps, maximum delivered IDR gap (<=4s), unique source-frame rate versus encoded repeats, audio sync and per-output loss. Run sustained sessions while recording thermal status, FPS, power/temperature, memory and render/drain timing. Confirm settings survive restart and an unsupported exact configuration refuses rather than publishing a lower profile. Server transcodes/player-selected 1080p are not proof the app encoded 1080p; distinguish the ingest from playback renditions.
