# Continuous scene-video playback repair

## Diagnosed causes

The carried reference provider sought with MediaMetadataRetriever for each bitmap, serialized all clips on a single worker, and scheduled another 83 ms wait **after** extraction. Its theoretical ceiling was below 12fps. Clearing frames on missed extraction and retries introduced visible black/stuck intervals. The host home monitor waited 250ms between frames. Independent-output composition also waited up to 50ms for screen-capture callbacks, even when a scene video was moving.

## Changes

* Per-source MediaExtractor + MediaCodec sequential byte-buffer decoding; no per-frame seeking. Silent source behavior unchanged.
* Source PTS on a monotonic clock controls presentation, bounded to 60fps; late frames are discarded instead of accumulating a playback queue. Source fps and device throughput remain limits.
* EOS-only loop seek/flush with continuous timeline offsets. Keep the previous bitmap during loop restart and the final bitmap for non-looping clips. Flush is not claimed to be mathematically gapless on every codec/container.
* One pending codec output; maximum three sources and 1280px frame edge retained. Cropped/padded YUV planes, 90/180/270 orientation and SDR BT.601/709 limited/full range conversion supported. Reuse scratch pixel storage. Published bitmaps remain immutable because renderer lifetime is shared; no unsafe recycle.
* Source teardown stays on its own worker. An old removed URI actor cannot clear a replacement actor's frame. No repeated retriever retries or second audio player.
* Moving home monitor targets 60Hz minus render time, rather than a post-render 250ms wait. Static monitor retains low-frequency refresh.
* Independent-output loop wakes at 8ms while video is active, without treating video arrival as a new screen texture or weakening the first-real-capture gate. Active video remains due at output pacing even when a revision arrived slightly before the previous encoder deadline.
* Scene home now has an adaptive gallery, real low-resolution composition thumbnails and wrapping actions instead of horizontal off-screen action rows. Existing editor/capture/save callbacks remain intact.

## Evidence and limits

* Provider compiles against Android API35 using Kotlin compiler2.4.21 and a minimal Compose State interface shim. This checks Android method signatures and Kotlin types, **not full app/Compose compilation**.
* Executed 1,011 pure-JVM clock/loop/range assertions, including 600 consecutive 60fps timestamps with microsecond rounding and 1,000 arithmetic loop iterations. These are not video playback or physical-device soak evidence.
* Added JUnit regression sources for timeline pacing and YUV ranges/matrix. Full Gradle JUnit execution still pending.
* 99 existing Python tests pass; 606 Kotlin sources have no duplicate imports; all39 reference-editor callbacks remain bound; provenance audit passes60 unchanged files plus5 documented adaptations.
* Kotlin parser accepts changed provider/host/dual-output files. Full app build not run: sandbox lacks Android SDK and Gradle; broad pre-existing recovery work has deliberately not been committed/pushed merely to run CI.
* Fresh reference branch API request returned403 and pinned public archive request404. Exact current remote home-layout parity cannot be certified. The gallery is a host improvement, not a claim of an exact upstream home-screen port.
* No physical decoder/loop-boundary/frame-rate/thermal or receiver evidence yet. CPU YUV conversion and bitmap upload still cost work; 1280px/three clips can be expensive. This is not a zero-copy GPU pipeline, guaranteed60fps, HDR colour-management claim, or a2K60 proof.

## Required device follow-up

Build the integrated branch, play 24/30/60fps AVC and HEVC landscape/portrait/rotated clips through short and long loop boundaries; inspect colour, timestamp cadence, decoder errors, GC and CPU/thermal behavior. Repeat with screen static, dual landscape+portrait outputs, editor toggles, source removal/re-addition and background/foreground. Confirm receiver playback separately from the local monitor. Compare scene-home screenshots against an accessible reference commit before asserting exact UI parity.


## Integrated verification follow-up

[Run46701303901](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46701303901) passed integrated production/instrumentation compilation, full app/reference unit suites, native UI renders and Android lint. This supersedes the initial source-only compilation limitation above, but does not establish physical video loop-boundary smoothness, receiver playback or60fps throughput. No APK release occurred.
