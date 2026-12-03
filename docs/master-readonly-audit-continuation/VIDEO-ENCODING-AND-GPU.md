# Video encoding and GPU composition

**Status: PARTIAL. Hardware selection source-confirmed; actual codec/throughput/thermal/packaged behavior unverified.**

## Codec and clock paths

OutputPipeline.startEncoder enumerates EncoderCapabilityProbe hardware AVC surface encoders, validates size/rate and creates named MediaCodec; no createEncoderByType fallback in independent path. Shared service forceCodecType(HARDWARE,FIRST_COMPATIBLE_FOUND): first video, second audio. Pinned upstream VideoEncoder.chooseEncoder HARDWARE selects hardware list; AudioEncoder first-compatible can choose platform software AAC. **Software AAC is not software H264 fallback.** Exact common/library binary still required.

OutputFrameClock keeps per-output phase/pending frame, max1ms early slack, skips missed deadlines instead of hot catch-up. ConfiguredFPS not actual encoded/sent/receiverFPS. Dual render callback counts passes with any presentation. Request30+60 needs separate lane measurements.

## Frame operation graph

Dual drawPipeline -> DirectSceneGlRenderer.draw -> nativeScenePlan -> bind/clear/background -> layers -> EGL presentation/swap. Screen remains OES, no screen bitmap/readback here; media/widgets/background bitmaps can still rasterize/upload. Bitmap generationId caches upload, not every frame reupload.

Non-transition uses single scene render. Transition allocates/retains full-size outgoing/incoming RGBA targets, renders both scenes, composites alpha into encoder canvas. Each transition subscene can independently request blur targets. Earlier simple3-target calculation was illustrative, NOT maximum: out/in, their blur targets and old normal blur may coexist until release. Need enumerate buffer keys for actual scenes before memory claim.

BLUR uses horizontal9-tap OES to output-size target then vertical9-tap sample to final plus dim/tint/foreground. About18background samples/output pixel excluding overdraw/cache.1440p60=221.184M output pixels/s; two outputs442.368M before passes. RGBA payload14.06MiB/target at2560×1440, excluding codec/gralloc/driver alignment. None are watts/cycles/temperature measurements.

## Reuse opportunities, with correctness conditions

Cache nativeScenePlan by scene revision/output dimensions/source aspect/transforms/animation/widget deadlines. Re-present final FBO for unchanged source to maintain codec repeats while avoiding layer composition; adds memory/blit, benchmark. Draft preview may differ scene/framing/time from programme, so reusable only exact compatibility. Existing direct draw produces encoder window, not universal final texture.

Static blur source can reuse until source pixels/matrix/background parameters change; moving BGMI invalidates every frame. Downsampled blur alters fidelity, not automatically quality-preserving; explicit approval/pixel criterion needed. Release obsolete transition targets only after GL ownership/fence guarantee. Shared image cache can't recycle bitmap while other output uses it; usedByOutput retention protects that but allocates sets/flatten each draw.

## Verification

Pixel tests for BGMI edges/Stretch/FIT/FILL/portrait/producer matrix and transitions/blur/tint/alpha; codec configure refusal, SPS/PPS+CSD/keyframe timing, mixed90/120/144Hz pacing, preview detach and EGL failure. Real receiver checks exact resolution/IDR/actualFPS;30/60min game traces. eglSwapBuffers can block even if enqueue does not. Supported GPU counters only; CPU swap wait proxy isn't GPU utilization. No sustainable flagship/low-tier capability claim from hardware codec name or emulator pixels.

