# Video regression investigation — evidence before further production changes

## Status / acceptance

Investigation in progress. The user identifies `991923b^` as working on their device; that is the field reference, not an independently measured result in this environment. No physical phone, receiver trace, Perfetto trace or 10-minute A/B/C dataset is attached. Consequently an exact on-device primary cause and restored performance are **not yet established**. Earlier optimization commits and successful builds must not be presented as that proof.

Current dedicated working branch: `arena/335c0c6e-mobilegamingstreamer`. Baseline commits remain unchanged. No branch switch or history rewrite is required.

## Regression boundary

- Known-good source: `c89d978374b6d5eb01a917b72a05fe5fa557a606`.
- Boundary: `991923b5f80098af789688065aeb511a41c773f8`, parent exactly the above.
- The complete boundary diff changes nine files: CHANGELOG.md, app/build.gradle.kts, StudioStatus.kt, capture/Pcm16FrameReservoir.kt (new), capture/ProcessedMixAudioSource.kt, capture/Pcm16FrameReservoirTest.kt (new), capture/PhaseNStructureTest.kt, docs/releases/v0.5.56.md (new), scripts/test_audio_noise_hardening.py.
- **No video capture, Scene, encoder or permission implementation changes in that commit.** It replaces packet-pair PCM mixing with sample-duration 10ms ticks, 30ms startup buffering, sample-derived timestamps and late-tick skipping; queue depth goes from 4 to 8. A/V timing must therefore remain a hypothesis to measure, not be excluded merely because the symptoms are visual. The audio callback does not call the video renderer or acquire its locks.
- `e1dc6cb`: changes overall dual lifecycle confirmation. Not a replacement video data path.
- `82a73af`: despite its surface-styling commit message, introduces the reference scene-engine module and unconditionally selects ReferenceSceneSource in the broadcaster, replacing the previous ScreenSource/SceneSource policy and fallback. This is the major **source-proven architecture boundary** after 991923b.
- `80a2244`: reference capture pixel-budget adaptation affects source dimensions.
- `b06d0c3`, `076507c`, `0814c2a`, `9c2c6f5`: per-output scene IDs/snapshots, independent composition, transition targeting and startup freeze/lifetime changes.
- `dbda01a`: sequential media decoding and related source/render pacing changes.
- `413ef84`, `868e306`, `ee5a7f6`: capture 30/60fps propagation, phase clocks, keyframe watchdog and exact planned settings. These can correct settings/cadence defects, not prove throughput.
- `add02ba`, `5eeddd0`: per-output blur caches, guarded bulk RGBA copy, hardware Canvas preference, static texture reuse and independent animated-source scheduling. Native colour tests caught and corrected a raw-copy byte-order assumption. These reduce specific work; no on-device throughput result accompanied them.

## Before vs After / comparison table

| Area | Known-good implementation | Current implementation | Behavioural difference | Risk |
|---|---|---|---|---|
| Source selection | VideoSourcePolicy selects library ScreenSource or legacy SceneSource; explicit fallback | buildVideoSource always returns ReferenceSceneSource | Ordinary broadcast now traverses reference composition too | High: different data path, not just UI |
| Shared capture | VirtualDisplay -> OES SurfaceTexture; legacy SceneSource uses SceneCompositorGL | ProgrammeCapture -> ScreenFrameProducer -> RGBA ImageReader -> immutable Bitmap -> registry | Introduces CPU materialization before composition | Work verified; cost unmeasured |
| Independent capture | One OES texture feeds distinct EGL encoder surfaces | referenceContext enables ProgrammeCapture + DestinationSceneGlRenderer | Bitmap scene composition and texture upload per output | Possible render bottleneck; unmeasured |
| Scene effects | GL rendering with prepared overlays | ProgrammeRenderer / reference Canvas compositor | Different cache and drawing work, including blur | Per-output cache fix exists; benefit unmeasured |
| Audio clock | Recorder packet timestamps, bounded monotonic merge | 10ms PCM sample clock, bounded startup/skip | A/V timeline changed at boundary | Measure audio/video offset and packet intervals |
| Video time | Shared library clock; dual media clock | Shared library surface clock; dual SessionMediaClock | Shared vs dual have different timestamp ownership | Inspect actual PTS; do not assume slow motion is GPU load |
| Permissions | Main broadcast consent + service-owned projection | Startup/Scene handoff parks local preview before service ownership | Consent location changes, not itself evidence of two owners | CaptureOwnership and lease runtime counts needed |
| FPS | Capture/display-driven GL path | Reference capture admission + scene scheduling + encoder rate | Multiple independently observable rates | Labels are not FPS measurements |
| Frame memory | OES source, GL overlays | New immutable capture bitmap per publication; reusable composed output bitmap | Avoids overwrite, increases allocation/copy traffic | GC/bandwidth hypothesis |
| Transport | Encoder drain -> bounded client queues | Shared fan-out; independent per-output backlog/keyframe gate | Congestion may intentionally withhold delta frames | Count withheld/dropped separately from capture/render |

## Actual Pipeline

```mermaid
sequenceDiagram
    participant UI as MainActivity/startup review
    participant Local as LocalSceneDesignerService
    participant S as RtmpBroadcastService
    participant P as MediaProjection
    participant C as ProgrammeCapture/ScreenFrameProducer
    participant R as ScreenCaptureRegistry
    participant Shared as ReferenceSceneSource worker
    participant Comp as ProgrammeRenderer/SceneCompositor
    participant GL as RootEncoder GL / DualOutputEngine GL
    participant Enc as MediaCodec video encoder(s)
    participant Net as RTMP client queue/sender
    UI->>Local: park local capture before broadcast handoff
    UI->>S: consent result + reviewed output/scene plan
    S->>P: getMediaProjection; acquire capture ownership
    alt shared output / identical destination pictures
        S->>Shared: build/init/start ReferenceSceneSource
        Shared->>C: ProgrammeCapture.start (unconditional)
    else independent outputs
        S->>GL: startDualIfPlanned; referenceContext supplied
        GL->>C: ProgrammeCapture.start (one shared reader)
    end
    C->>P: createVirtualDisplay onto RGBA ImageReader
    loop producer callback on capture HandlerThread
        C->>C: acquireLatestImage; cadence admission; copy pixels
        C->>R: publish immutable Bitmap + sequence/capture timestamp
        C->>C: close Image in finally
    end
    alt shared output
        loop ReferenceSceneSource HandlerThread tick
            Shared->>R: read latest frame / staleness check
            Shared->>Comp: draw scene to Canvas on consumer Surface
            Comp->>GL: unlockCanvasAndPost -> consumer SurfaceTexture
            GL->>Enc: draw to encoder input (library owns this stage)
        end
    else independent outputs
        R-->>GL: frameAvailable callback/wakeup
        loop due destination on one GL owner
            GL->>R: read newest bitmap
            GL->>Comp: draw destination to bitmap Canvas
            Comp->>GL: texSubImage2D / retained static texture
            GL->>Enc: presentation time + eglSwapBuffers per output
        end
    end
    Enc->>Net: drain encoded AVC -> sendVideo enqueue
    Net->>Net: network sender writes packets (separate thread)
    Note over S,Net: AAC encoded once and fanned out separately; audio mixer not shown as a video stage
    Note over Local,R: Local capture must be parked, not run in parallel. Runtime counts are required to prove it.
```

Legacy SceneSource/SceneCompositorGL remain in source but are not the currently selected shared broadcast source. Diagnostic ScreenCaptureService is not automatically the encoder owner. Merely finding a class named ScreenCaptureService is not proof it runs in parallel.

## Hypothesis audit (not confirmed root causes)

| Category | Source evidence | Still required |
|---|---|---|
| Duplicate capture | ProgrammeCapture starts one producer per owner; activeEpoch suppresses old callbacks but does not stop an old owner. CaptureOwnership and local-preview parking exist. Capture starts even for scenes without SCREEN/BLUR. | Count live producers/displays/readers during handoff/restart; no claim of observed duplication |
| Scheduling | Shared source schedules 1000/fps integer-ms ticks after drawing; dual clock has a static repeat floor. Requested and measured FPS differ. | Per-stage event cadence/blocked durations, including static+camera scenes |
| Rendering | CPU bitmap acquisition; Canvas drawing; dual texture upload; sequential encoder swaps all exist. | P95 processing/surface-acquire/swap times and GC trace on affected phone |
| Ownership | Published capture bitmap is independent; Image is closed in finally; reader teardown serialized behind producer work. | Observe lifecycle/resource counters through stop/restart and rotation |
| Timestamps | Sample-derived audio timestamps since boundary; dual video subtracts session epoch; shared video timestamps are inside RootEncoder. | Encoded PTS intervals, audio/video PTS correlation and received packets |
| Backpressure | Independent sends are enqueue calls; drain uses 10ms dequeue timeout. EGL swap can block GL owner. Intentional drop-until-keyframe policy exists. | Queue depths, withheld frames, drain waits and per-output swaps measured independently |
| Lifecycle | Generation guards and capture leases exist; producer stop posts cleanup asynchronously. | Active counts and frame proof per session; generation guards alone do not prove resource release |
| Geometry | Current scenes have aspect-based layout; capture pixel budget and resize are independent from encoder canvas. | Record actual reader/encoder geometry, resize count and repeatability |

## Root Cause

**Not yet confirmed for the reported device.** The exact architectural change is identified (`82a73af`, source selection and bitmap capture integration), but attributing 2–10 FPS to it requires stage timings. The source-proven changes above are not substitute measurements. Previous fixes address source caps/cache churn but do not isolate capture acquisition vs render vs encoder/transport delay, and cannot establish whether an audio-clock issue produces perceived slow motion.

No additional production routing/compositor replacement is justified until these measurements distinguish the hypotheses. The next safe change is opt-in bounded stage instrumentation, not another speculative optimization. Physical A/B/C acceptance remains mandatory.

## Diagnostics added (no new routing/performance policy change)

`VideoPipelineProbe` is disabled by default. Explicit ADB service-dump commands enable/reset or disable it. Collection uses fixed enums, lanes and 1024-sample rings with a five-second window. Durations are sampled independently per stage and output, not combined into a generic FPS. Sorting happens on a frozen snapshot outside the producer lock. No frame-loop logging, filesystem writes or extra poller threads are introduced. Event truncation is explicit. Source-frame FPS, source posts, independent EGL swaps, codec output and transport enqueue are different measures.

Captured stages: ImageReader acquisition, admitted copy, registry callback publication, admission throttles, source tick, scene composition, Canvas acquisition/post, texture upload, render waits, independent successful EGL encoder-input swaps, encoder dequeue waits, encoded video PTS, independent transport withholding/drop/enqueue, PCM output and shared encoded AAC PTS. Producer/reader/VirtualDisplay/shared-worker/dual-worker counts track resource ownership, including disabled sampling. Counts are app-reference-producer scope; legacy OES/lib internals are not counted. Explicit allocation estimates cover capture bitmaps only; ART cumulative GC counters are separate.

Shared RootEncoder internal GL encoder-input FPS and drain wait remain **unavailable**, rather than falsely treating a source Canvas post as encoder consumption. Receiver delivery and ImageReader's internal discarded-old-image count are also **unavailable**. Those need library/Perfetto/receiver instrumentation. Dequeue idle waits are not interpreted as codec processing latency. These limitations prevent a claim that Phase D/G is complete.

With the diagnostic APK installed, start broadcasting normally, then on an ADB-connected host:

```sh
# Debug APK package; use base package for an instrumented release APK.
adb shell dumpsys activity service com.jubersaleem.mobilegamingstreamer.debug/com.jubersaleem.mobilegamingstreamer.capture.RtmpBroadcastService pipeline-probe enable
python3 scripts/collect_video_pipeline_probe.py --seconds 600 --output measurements/current-landscape.txt
adb shell dumpsys activity service com.jubersaleem.mobilegamingstreamer.debug/com.jubersaleem.mobilegamingstreamer.capture.RtmpBroadcastService pipeline-probe disable
```

The collector writes only allowlisted numeric/fixed-stage diagnostic lines, is time/size bounded and disables collection in finally. It never starts a broadcast or bypasses consent. Repeat independently for portrait, multilayer, blur, rotation and start/stop/restart. Do not run two comparison APKs broadcasting simultaneously. Capture matched Perfetto traces and receiver PTS/IDR/output dimensions for baseline/current/after on the same phone and network. Compare requested profiles explicitly because a saved profile/Auto mode can differ across installs. Enable/disable overhead must itself be compared on-device.

## Performance Measurements (A/B/C)

| Metric | A: c89d978 known-good | B: current released 0.5.67 | C: diagnostic instrumentation |
|---|---|---|---|
| Device capture / render / input / encoded FPS | Not measured here | User reports 2–10 FPS symptoms; stage not identified | Not measured on phone |
| Drops / P95 / frame age / blocked time | Not measured | Not measured | Probe implemented; no phone samples collected |
| CPU / memory / GC / temperature | Not measured | Not measured | ART dump support; physical measurements pending |
| Received timestamp / A/V offset consistency | Not measured | Not measured | Encoded-side probes only; receiver samples pending |
| 10-minute matched-device test | Not performed | Not performed here | Not performed |

No fabricated numeric A/B/C result or restoration claim is made. The diagnostic build is **not** designated a fixed version.

## Verification / remaining work

Run Android compilation/module tests/lint and build a diagnostic APK. Unit tests exercise disabled collection, bounded rings, per-stage/output isolation, PTS regressions, nullable/unavailable fields and resource counts across resets. These test the measurement implementation, not streaming smoothness. The accepted smallest production correction must be chosen **after** measured primary-stage attribution. No Scene function has been removed or bypassed in this investigation.

### Executed verification results

Diagnostic source commit: `5f53a0c2370cb464be4156e8a42a15c8b1e78d54`.

- Local: 110 Python tests passed; 627 Kotlin files checked with zero duplicate imports; upstream integrity and whitespace checks passed.
- Android verify-only run [46815015936](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46815015936): **SUCCESS**. Production/instrumentation Kotlin compilation, application/reference tests, native review rendering and Android lint passed.
- Debug packaging run 46814869169 failed in signing-identity verification before tests/packaging; no APK was produced by that run. Remote full log retrieval was blocked by outbound storage access, so the specific signing-check failure is not diagnosed.
- Release diagnostic run [46816053246](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46816053246): **SUCCESS**, including tests, real compositor pixel probes, lint, APK build, pinned-signature verification, packaging checks, emulator install/launch and compositor verification. Diagnostic APK: `MobileGamingStreamer-0.5.67-release.apk`, 61,563,642 bytes; workflow artifact `MobileGamingStreamer-Arena-release.apk` (artifact ID 15574355369). This is a separate diagnostic build of version 0.5.67, not the older published release bytes and not a new performance-fixed release. The historical release remains untouched.
- For this release diagnostic APK, collector must use `--package com.jubersaleem.mobilegamingstreamer` (not the debug default).
- No physical broadcast, receiver trace, thermal profile or numerical same-device A/B/C has been performed. Emulator install/pixel verification is not a performance acceptance result.
