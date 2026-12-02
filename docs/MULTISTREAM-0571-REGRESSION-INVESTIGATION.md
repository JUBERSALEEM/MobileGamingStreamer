# 0.5.71 rejected: renewed FPS regression investigation

## Subsequent implementation: 0.5.72 test APK

The investigation below is the historical pre-implementation record. Native OES
capture and GL Scene composition have now replaced the broadcast screen
ImageReader/Bitmap/HWUI path in both independent and shared-encoder routes.
The local broadcast monitor uses a GPU surface rather than screen readback.
Non-screen media/widget providers still supply Bitmaps with revision-cached GPU
uploads; this is not a claim that every source is zero-copy.

Built source: `d4cbe1de72135a8f5f3c38e7d3c1d9f81c328eb5`, version 0.5.72/code83.
Verification-only run 46927740543 passed before packaging run 46928745575.
Build, lint, 2702 app + 222 Scene + 67 transport unit cases passed. API34 emulator
install/launch and 22 native cases passed, including 120 changing OES pictures,
dual orientation/1440p, transition and sibling-retirement pixels. These are
correctness checks, not capture/codec/receiver throughput measurements.
Published exact bytes through run46930594921, tag `v0.5.72-debug.818`.
SHA-256: `74f1735cc5670ac45996bb20afbb9ad76ff363f64b048dcc33e7ddec1dabfeae`.

**Physical 60 FPS, identical-condition 0.5.62 comparison, per-stage physical
rates/intervals/drops/backpressure, receiver playback and 20–30 minute multi-output
acceptance remain NOT VERIFIED.** Separate codec/transport workers remain; encoder
surface submissions still share the EGL worker, so do not claim complete GPU
backpressure isolation or absence of serial stalls from these tests.

---

## Historical investigation verdict

**NOT FIXED. Real-world 60 FPS NOT VERIFIED.** User reports approximately
10–20 FPS in 0.5.71, visibly worse than 0.5.62. Previous compilation, emulator
GPU pixel checks and deterministic clock tests did not establish device/receiver
throughput, and do not override that observation.

Baseline source: `c778d3b27cf5d6b758753f9f317bb616a9ff5324` (0.5.62).
Rejected APK source: `909f576052655a8f5d172e1d17e6a9e90fdef55b` (0.5.71).
UI changes in `03bdbad` are preserved and paused, not a video correction.
New investigation changes are intentionally uncommitted, per user instruction.

## Source trace (not measured physical results)

| Boundary | 0.5.62 independent outputs | 0.5.71 independent outputs | Finding / measurement needed |
|---|---|---|---|
| Screen producer | VirtualDisplay to SurfaceTexture/OES | ProgrammeCapture / ScreenFrameProducer ImageReader RGBA | New reader/acquisition/conversion boundary; compare actual arrivals/acquisitions/publishes |
| Acquisition/ownership | EGL owner latches producer texture | acquireLatestImage; cadence admission; allocate Bitmap; stride packing; copyPixelsFromBuffer; close Image in finally | Correct image-close structure does not establish affordable copy/allocation rate |
| Source lifetime | Texture held by SurfaceTexture | Bitmap snapshots held by registry and prepared Scene frame keys | Allocations and HWUI uploads remain even after removal of output CPU raster |
| Scene composition | Direct OES placement/output transform | ProgrammeRenderer resolves full Scene plans/source revisions; SceneCompositor draws Hardware Canvas | Retains layers/transitions; requires timing preparation, acquisition, recording and post separately |
| GPU availability | Direct SurfaceTexture updateTexImage | Extra Surface/HWUI BufferQueue plus one-pending SceneBufferGate; async listener marks ready; render thread latches | Callback is availability, not completed GPU execution; latch can wait on fences |
| Context ownership | One EGL render thread, serial destinations | Same EGL owner; separate HWUI producer and callback thread; per-output OES consumer | No application-created shared GL context in new class; Android BufferQueue owns fence sync; do not insert glFinish as a speculative fix |
| Scheduling | Capture callback / per-output minimum gap / static repeats | Capture notification / OutputFrameClock / pending-scene and animation admission / bounded deadline waits | Clock tests do not measure actual HWUI or encoder cadence; distinguish repeated Scene samples from new keys |
| Encoder input | Per-output EGL surface, presentation timestamp then swap | Same, but Scene draw/latch precedes swap, serial on one render worker | A slow draw/latch/swap can delay sibling presentation despite separate drain workers; measure each call |
| Timestamps | Session-relative monotonic video time | Same SessionMediaClock convention | PTS measured before serial output work; monotonic does not mean evenly delivered or fresh |
| Codec output | Per-output codec drain worker | Per-output drain worker with 10ms dequeue timeout and frame lease | Measure drain wait separately from send/queue admission and swap backpressure |
| Independent transport | Per-client RTMP queues/backlog/keyframe gating | Same policy, local packetiser and delivery observations | Distinguish withheld frames, backlog drops, queue size and successful socket writes |
| Shared encoder fan-out | Sequential calls to primary/secondary/extras | Same calls; added instrumentation/keyframe observation | Audited actual RootEncoder 2.8.1 BaseSender: synchronous clone into pooled owned byte array before queue.trySend; clone uses duplicate(), position(0), copies to limit. No source position consumption by this clone. Not evidence of device throughput or of every metadata path |
| Packetisation/delivery | RTMP library | Vendored RtmpSender/H264Packet plus DeliveryStats | H264 converts timestamp us→ms; sender serialises per-client writes. Successful write != receiver decoded frame. DeliveryStats include config packets, so packet FPS must not be called decoded picture FPS |
| Stop/failure isolation | Per-output retirement | Per-output retirement and own transport generations | Source structure/tests do not close actual multi-destination stop/failure playback acceptance |

0.5.71's GPU patch removed the full-output software Bitmap/upload boundary,
**not** the ImageReader→CPU Bitmap→HWUI source upload boundary. At a hypothetical
1440×2560×60 capture, fresh Bitmap payload alone is 884,736,000 bytes/s before
stride packing, other copies, GPU uploads, dual compositions or GC. This is a
calculated cost, not measured bandwidth or a proven explanation of 10–20 FPS.

The slowest stage and the 0.5.62 A/B delta remain **unmeasured**. No rollback to
raw screen, resolution/FPS reduction, freshness weakening or feature disabling
has been made. A direct-OES restoration must support Scene semantics rather
than bypassing them, with explicit ownership for every source and output.

## Local instrumentation additions (not a correction release)

The existing opt-in bounded probe now separates Surface acquisition, Canvas
recording, unlock/post, buffer-ready callback, texture latch, GL sample command
submission, EGL binding and timestamp call. Existing swap, codec output, transport
queue/drop observations remain. GL command submission duration is **not GPU
execution duration**. Buffer-ready callback counts are not capture or output FPS.
No fake BufferQueue depth is emitted; private platform queue depth is unknown.

`SCENE_SAMPLE_FRESH` means the latched FrameKey differs from the last sampled key;
`SCENE_SAMPLE_REPEAT` means the same key was sampled again. Neither proves unique
pixel content or receiver playback. Encoder-input events still mean successful
surface submissions, not new source pictures or encoded outputs.

No payloads, endpoints, account names, credentials or per-frame logging are added.
The probe remains opt-in; disabled operation takes the existing early return.

## Outstanding acceptance gates

- Identify the bottleneck with correlated device stage timings, not source cost
  estimates. Compare identical device/game/resolution/FPS/orientation/destinations.
- Implement a causally justified correction and regression tests for that failure.
- Verify production/instrumentation compilation, tests and native boundaries before
  packaging. New local instrumentation has source checks only, not Android compile.
- Obtain authorisation before any further commit/push. Do not dispatch the current
  workflow casually: its review-evidence step itself commits and pushes.
- Build/version/sign installable corrected APK; report exact source and SHA-256.
  **No corrected artifact exists yet.**
- Measure capture, fresh composition, input-surface submissions, encoded pictures
  and per-destination successful picture writes separately. Include interval
  p50/p95/p99/max, drops/withheld frames, queues and blocking time. Missing != zero.
- Run actual S25 Ultra receiver comparison and sustained 20–30 minute multi-output
  test, including stop/fail-one/observe-sibling. Hardware/receiver access unavailable
  to this workspace. These results must come from real device/receiver evidence.

All physical measurement fields remain **NOT MEASURED**, not configured 60 FPS.
