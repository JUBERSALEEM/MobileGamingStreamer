# Multistream regression:0.5.62 comparison and correction

## Identities and boundaries

Known-good as reported by user:0.5.62, source `c778d3b27cf5d6b758753f9f317bb616a9ff5324`. Current complaint baseline0.5.70, builtsource `dcaf219bb0daa9870d3e105c1950b2c5e7c35eb1`, latestdocs0cadb2d. No device report supplied; no invented device profiling/receiver proof. Existing complete source restored by index-tree equality against remote before fast-forwarding branch ref; no lost dirty work.

## Source-confirmed regressions, not a network guess

1. BaselineDualOutputEngine captures one VirtualDisplay to OES texture, draws a quad per encoder with independent transforms and swaps. No ImageReader/CPU full-output Bitmap/GLUtils upload in its renderer. Current service unconditionally passes referenceContext, selecting ProgrammeCapture(ImageReaderbitmap) and DestinationSceneGlRenderer for ALL independent Scenes/orientations. The latter allocated Bitmap(outputWidth,outputHeight), attached a **software** Canvas(bitmap), redrew it when moving screen changes FrameKey, then texSubImage2D'ed that full canvas for each output on the shared rendering thread. A cache does not help a movinggame, because every captured bitmap has a new revision. At2*1440*2560*4*60 the output upload payload alone is1,769,472,000bytes/s, excluding CPU composition/capture/HWUI and driver copies. Serial work couples latency of both orientations. Source cost proof, not measured phone bandwidth.
2.0.5.70 OutputFrameClock discards `hasNewFrame` if a notification arrives before nextDue-slack; the caller already clears the global notification. At a following due-time idle wake it sees no new frame and applies the100ms static repeat floor. Fresh capture can therefore be skipped despite an immediately available latest frame. Regression is deterministically reproduced by15ms earlyarrival followed by16.667ms due wake; old code returnsfalse at both. The fixed8ms wake also quantizes independently timed outputs, adding avoidable presentation jitter.
3. No evidence warrants changing codecs, bitrate, resolution, orientation, Scene source features, clocks/PCM ownership or the independent2/shared3caps. RootEncoder versions/RTMP health fixes are retained.

## Applied corrections

- Frame clocks retain per-output pending freshness until a due presentation and expose a bounded near-deadline wake delay. Latest frames are coalesced, never queued or burst-replayed. Sibling clocks remain independent.
- Retain ProgrammeRenderer/SceneRenderPlan/SceneCompositor authority for background,layer order,crop,rotation,media,animation,timers,camera and transitions. Replace only the costly **destination raster target**: lockHardwareCanvas→GPU SurfaceTexture BufferQueue→OES sample into encoder. No full-outputCPU Bitmap, Canvas(bitmap), texImage2D or texSubImage2D in DestinationSceneGlRenderer. Use the actual SurfaceTexture transform rather than a hand-coded bitmap flip.
- One pendingScene buffer per output; no blocking event wait on the GL worker, no second pendingproducer submission. Repeat only a completed image while a newer one is pending; never send uninitialized texture. Pendingtimeout2s is explicit isolated failure, not infinite staleLIVE. Scene/GPU exceptions now fail just that destination rather than escaping the whole rendering loop.
- One small callbackHandlerThread for both destinations, not UI-main delivery or per-frame/per-output threads; callback lifecycle released with owner. Output resize retires old consumer/Surface/texture/compositor on EGLowner; stale callbacks touch only old target. Existing capture ownership unchanged.

## Scope / honest remaining risk

The capture-side ImageReader→Bitmap and HWUI source bitmap uploads remain. This correction removes the much larger per-output software raster/fullcanvas upload roundtrip, but does **not** claim to restore a fullyzero-copy0.5.62capture path. Encoder EGLswaps still share a GLworker as in0.5.62; actual codec-driver blocking must be measured separately if it remains. HardwareCanvas/nativepixels and moving-source dualencoder/receiver tests are required; deterministic logic tests alone cannot certify60fps onS25Ultra. No APK is built before verification-only compile/test/lint gates pass. Full physical acceptance remains pending, not described as fixedcompletely without evidence.

## Verification-first gate

Existing workflow verification-only run46889789370 **SUCCESS** at3936119: production and instrumentation Kotlin compile, application+Scene tests, screenshot/Scene regression tests and Android lint passed; release-build/install jobs SKIPPED, noAPK packaging. Local206focusedJVM/24classes and117Pythonchecks PASS. Cross-check against compiled production source after adding the stricter alternating-jitter regression/test-count update: zero production-source difference.

A side-by-side JVM run executes600arrival+deadline pairs over10s. Alternating arrivalphase0/-1.8ms against60fpsdeadlines: exact0.5.70OutputFrameClock yields300presentations; correctedOutputFrameClock yields600. The0.5.62OutputFramePacing file is byte-identical to the retained legacy policy (gitdiffempty) and accepts the14.87/18.47msinput gaps; no hardware results are inferred. Persist alternating-jitter regression in OutputClockIsolationTest. Native suite now requires21tests (existing20plusDestinationSceneGpuTest); do not accept a run that silently omits the new hardwareboundary test.
