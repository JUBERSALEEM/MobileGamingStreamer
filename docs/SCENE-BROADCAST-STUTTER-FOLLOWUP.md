# Scene-broadcast stop/start regression follow-up

The prior cadence/keyframe changes did not establish that 2–10 FPS scene broadcasting was fixed. This follow-up addresses additional source-level bottlenecks; physical acceptance remains outstanding.

## Additional changes

- Common four-byte RGBA ImageReader planes now use row-aware bulk ByteBuffer packing and native Bitmap.copyPixelsFromBuffer rather than per-pixel Kotlin channel conversion followed by Bitmap.setPixels. Source position/limit remain intact; shortened final-row padding is supported. Unusual pixel strides retain the existing explicit conversion. Published bitmaps remain independently owned (no unsafe recycling/pool reuse). Scratch buffers are producer-owned and cleared on shutdown.
- Independent destination targets own their own ProgrammeRenderer/SceneCompositor. Previously one compositor's blur cache alternated between portrait and landscape geometry, invalidating the cache on almost every draw and defeating its bounded refresh period. Texture reuse alone did not fix that. Target retirement now releases its own compositor cache.
- Shared scene surface rendering prefers Surface.lockHardwareCanvas with a one-way acquisition fallback to software for unsupported surfaces. Drawing failures are not retried into a partially posted frame. This removes one CPU rasterization path; it is not a GPU-native rewrite of the entire capture/scene engine.
- Dual-output camera, video, animated-image candidates and scene transitions receive their own output-clock rendering opportunities even when the screen-share source is static. Previously capture-only wakeups could reduce these independently animated sources to the 10fps repeat floor. Static screen-only scenes retain the low-power repeat behavior. IMAGE is conservatively treated as potentially animated.

## Validation in this workspace

- Compiled and executed the actual pure Kotlin RGBA packer with 97 assertions spanning contiguous/padded rows, nonzero offsets, shortened final rows, reused scratch and truncated input rejection: PASS.
- Python source/wiring suite: 110 tests PASS.
- Duplicate imports: checked successfully; no duplicates found.
- Pinned scene-source provenance: 60 exact files and 5 documented adaptations PASS; the capture adaptation records the new bulk-copy path.
- Added JUnit packing cases and a native Robolectric Bitmap pixel-order test. The first native test caught a BGRA backend mismatch; a one-time native layout probe now guards the fast path, retaining explicit ARGB conversion where required.
- CI run 46801573832, source 5eeddd0: Android production/instrumentation-source compilation, application and scene-module tests (including native bitmap colour checks), actual UI rendering and Android lint all PASS. https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46801573832

## Remaining acceptance / architectural limitations

Do not call the stop/start issue completely resolved without sustained real-device tests at the requested resolutions and both 30/60fps, including portrait+landscape blurred backgrounds, static screen with moving camera/video, transitions, rotation, and receiver-side timestamps/IDR gaps. Capture still publishes immutable bitmaps, dual scenes still rasterize to bitmap canvases and upload pixels, and encoder input swaps can block on overloaded hardware. Thus this patch removes concrete avoidable work but does not guarantee 60fps, lag-free or heat-free dual output. A GPU-native compositor is a separate, pixel-tested architecture project, not claimed here.

No device benchmark or thermal reduction is inferred from the pure packer checks. The successful follow-up CI certifies compilation/tests/lint, not receiver-side or physical-device performance. Workspace restoration was reconciled with the existing remote branch; the restored snapshot was retained in a recovery stash. Only the scene follow-up changes are included in the follow-up commit.

Static screen/text output repeats also reuse their last composed texture instead of re-rasterizing/uploading identical pixels. Scene edits, capture sequence/staleness changes and all transitions invalidate it. Camera/video/image/widget sources are deliberately excluded from this reuse to avoid freezing asynchronous providers.
