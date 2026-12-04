# Broadcasting restoration — working implementation report

**State: incomplete, uncommitted source work, not a certified streaming restoration.**

Base/unchanged HEAD: `a051ead604224dd9ab011d28a726c04d57753033`, branch `arena/335c0c6e-mobilegamingstreamer`. No commit, push, APK build, workflow dispatch or release publication performed for this assignment. Existing comparison artifacts from run 46821152616 remain unchanged. Changes described below are **not in those APKs**. No physical-device or receiver measurements are available.

## 1. Regression cause / ranked hypotheses

The source-proven architectural regression risk is replacing an OES/GL capture/composition route with RGBA bitmap materialization; independent outputs then perform full-size software Canvas composition and GL texture upload per changed output. This is **confirmed extra work**, not proof that it is the primary cause of the reported pauses on a specific phone.

Ranked by source evidence, not by measured device attribution:

1. Capture -> CPU bitmap -> independent Canvas -> GPU upload bandwidth/CPU/allocation pressure. Present even in ordinary screen-only programmes. Full-frame capture bitmap publication remains at admitted capture rate. **High-confidence work exists; unmeasured causal contribution.**
2. Shared GL render thread serially performs every independent output's drawing and `eglSwapBuffers`. Downstream codec backpressure can delay siblings. Existing per-output drain/transport workers do not isolate EGL swap blocking. **Confirmed shared failure domain; no blocked-time trace.**
3. Capture/compositor pacing, resource lifetime and stale-source cases. Earlier 413ef84/add02ba reduced specific defects; no controlled device comparison proved the overall throughput. **Secondary hypotheses.**
4. Audio sample-clock/receiver pacing interaction, RTMP/network/player stalls. Exact 991923b changes audio, not video; it cannot be excluded because the symptom looks visual. **Still requires receiver-clock evidence.**

Two narrower source defects were corrected in this working tree: double-rendered outgoing scene during through-black fade, and continuous-update scheduling omitting timer/chat/alert sources. Neither is represented as the established cause of sustained screen-share stuttering.

## 2. Exact source evidence / history

Reviewed Git diffs and implementations against baseline `c89d978374b6d5eb01a917b72a05fe5fa557a606` and Scene source `68ae50e6798ef81dcd89532b50689a0b7ad96749`:

- Baseline `RtmpBroadcastService.buildVideoSource` selects the app's **custom** `capture.ScreenSource` or legacy `scene.SceneSource`. Important correction to shorthand in earlier reports: this ScreenSource is not a direct library ScreenSource. It delegates to resize-aware SceneSource, which owns VirtualDisplay/input Surface and a SceneCompositorGL thread/context. Output is a Surface backed by the library SurfaceTexture. Overlay bitmap assets may be uploaded; game frames do not first become ImageReader bitmaps.
- `82a73af4d964cca4a2e6f951c10209398db6e841` replaces that selection with unconditional `ReferenceScenes.beginProgramme` / `ReferenceSceneSource` construction. Old classes remain in the tree; normal service construction bypasses them. A UI-styling commit title does not describe this substantive source change.
- `411381d06af4fb85a29faad74991837548b47b95` is a **sibling** of 82a73af: both have parent e1dc6cb. Its reference-cutover work was later reconciled into the current history. These are not two successive independent source switches. The broadcaster's source-selection implementation in those two commits is identical. Current ancestry includes both; there are intervening reconciliation merges, including f5381c1/eb02aa0/dbda01a.
- `b06d0c342628ada712b44cf6c1dc0ff1c02af729` adds per-platform Scene assignment and routes independent outputs through ProgrammeCapture/DestinationSceneGlRenderer. The legacy OES branch remains behind `referenceContext == null`; service Scene routing supplies a reference context.
- `413ef84a026f7b59ad845a1c26e4469965ca79fc` adds per-output phase clocks, capture 30/60 propagation, exact profile controls, keyframe cadence guard and destination texture reuse. This is not a zero-copy compositor replacement.
- `add02ba93105c44a87fd28623baa5f4c63d5ac44` adds bulk RGBA packing, per-output blur caches, static screen/text caching, shared hardware-Canvas preference and animated-source scheduling. `5eeddd0` then gates native copying by actual bitmap channel layout. Those guards remain untouched.
- Current `DualOutputPlan.MAX_INDEPENDENT_PIPELINES = 2`; three differing profiles are explicitly rejected, while compatible assignments may use shared encoding. Do not infer three independent encoders from three RTMP sockets.
- Current `SceneCompositor.drawLayer` consumes Bitmap images and uses Canvas placement/crop/rotation. Current `BroadcastSceneHolder` and camera/video/animation providers expose Bitmap pictures, not EGL-shared OES texture leases. `SceneCompositorGL` instead consumes legacy SceneSourceLayout / SceneOverlaySpec. There is no complete SceneState-to-GL scene-graph bridge today.

## 3. Old versus new architecture

```mermaid
flowchart TD
  P[Service-owned MediaProjection]
  P -->|baseline shared route| V[VirtualDisplay to SceneSource input Surface]
  V --> O[OES SurfaceTexture / legacy SceneCompositorGL]
  O --> L[Library SurfaceTexture / encoder GL]
  L --> E[Encoder to RTMP sockets]
  P -->|current shared route| R[VirtualDisplay to RGBA ImageReader]
  R --> B[Packed pixels / new Bitmap / registry]
  B --> C[ProgrammeRenderer to hardware Canvas when available]
  C --> L
  B -->|current independent route| D[Per-output software Canvas Bitmap]
  D --> U[Per-output texture upload / EGL encoder surface]
  U --> I[Per-output codec drain / RTMP queue]
```

Lifecycle: the service owns projection consent; either shared ReferenceSceneSource or independent ProgrammeCapture owns capture, not both. Capture producer serializes resize/drain/stop. ProgrammeRenderer owns only its compositor cache, not provider bitmaps. Destination targets/textures remain EGL-owner confined. Independent codec drain/transport workers are separate, but capture and the EGL render worker are shared. ProgrammeCapture.activeEpoch suppresses old callbacks; it is not itself teardown of an older producer. No runtime evidence of duplicate active capture has been collected.

## 4. Final architecture / exact unimplemented work

**There is no completed final GPU-native Scene architecture in this patch.** The active paths remain those above. It would be unsafe to label a raw-screen bypass as a complete Scene fix.

A viable next architectural implementation is one VirtualDisplay -> OES capture owner -> SceneRenderPlan-compatible GL scene graph -> reusable composed FBO(s) -> per-profile encoder final passes. Static Bitmap assets should be uploaded by source revision; camera/video need explicit GPU frame/source lifetime adapters. This is technically feasible in principle, but **not implemented here**. Specific work still required:

- Preserve current SceneRenderPlan crop/fit/rotation/z-order/background/transition semantics in GL, not legacy overlay-spec approximations.
- Define texture leases, GL-context sharing, fences and teardown for screen/camera/video. Current providers' Bitmap API cannot simply return a texture ID to an unrelated EGL context.
- Keep local preview and programme ownership coherent without a second MediaProjection/VirtualDisplay or capture recreation on a scene edit (Android 14 restriction).
- Implement and verify blur/transparent-background/transition parity, source removal and resizing, and per-output placement.
- Address encoder-surface blocking/failure isolation before claiming slow-output independence. Adding workers without correct shared-context fencing is not a safe fix.
- Lift the two-independent-output limit only with end-to-end planner/status/diagnostic/hardware-resource validation; do not silently lower quality.

These are engineering gaps, not a claim that the old foundation is inherently incompatible. No major unverified pipeline replacement was made.

## 5. Production source changes implemented in the working tree

1. `ProgrammeRenderer.prepare/drawPrepared`: freeze one frame's resolved plans and source Bitmap references; record Bitmap identity **and generationId**, geometry/background and transition in the key. Drawing consumes the same snapshot that cache comparison inspected. Clears borrowed current-frame references in finally. Frame carries actual prepared screen capture time for age reporting.
2. `DestinationSceneGlRenderer`: reuse composed texture pixels while actual source revisions are unchanged, rather than forcing full-size software draw/upload for every IMAGE/CAMERA/VIDEO programme output tick. Decode completion, animated/new camera frames, in-place timer updates, source removal, dimensions, Scene edits and transition progress invalidate the key. Every due encoder still gets its final draw; no FPS/profile changes. Preserve time-budgeted BLUR refresh conservatively instead of freezing a deferred blur update. This does **not** eliminate capture bitmaps or moving-screen composition.
3. Through-black transitions draw the outgoing scene once at its specified alpha, not first at full opacity and again at reduced alpha. Zero outgoing/incoming alpha now permits the midpoint to be black.
4. Independent scheduling treats TIMER/CHAT/ALERT as continuously updateable alongside CAMERA/VIDEO/IMAGE. Static screen capture must not reduce these to the repeat floor.
5. Independent per-destination status now supplies measured bitrate and reconnect count instead of leaving OutputStatus defaults at zero. Fixed an inaccurate no-CPU-copy class comment for the reference route.
6. Phone diagnostics described below. No PCM mixer, capture pixel format, capture admission, bitrate/resolution/FPS selection or transport lifecycle rewrite.

## 6. Preserved Scene capabilities

No source kinds, editor/import routes, layer ordering, crop/fit/rotation, camera-facing selection, media providers, existing backgrounds or Scene transitions were removed. Existing render plan and compositor remain the pixel authority; cache keys use their resolved plans and actual supplied images. Existing text/card implementation is retained, not replaced by a static preview. This is source preservation, **not new native/physical parity verification**. It is not a claim that all requested new graphic/opacity controls already exist in the editor.

## 7. Capture/rendering and phone diagnostics

Existing diagnostics are extended rather than adding frame-loop logging. Settings -> Diagnostics now includes an explicitly enabled recording card:

- Start/Stop recording; survives page navigation while the foreground broadcast process lives.
- Five-second windows, maximum 120 samples / 600 seconds; worker shut down and probe disabled on stop/error/limit. New recording replaces prior in-memory data. Process death loses unexported data, which the UI states.
- Per-stage current statistics, per-destination numeric-slot status/bitrate/reconnects, requested size/FPS/bitrate, independent codec-verified dimensions where available, lane mapping, route and session-epoch/status-age markers. Requested FPS is not relabelled measured input FPS; shared codec dimensions remain unavailable in this report.
- P50/P95/P99/avg/max stage costs, explicit preparation versus Canvas draw, frame age, PTS intervals/nonincreasing count, queues, allocation estimate and tracked resources. Sampling is bounded, not an exact whole-session event ledger.
- Process cumulative CPU time, PSS, available cumulative ART GC counters and Android thermal status. Thermal status is not proof of frequency throttling; GC counters are not pause percentiles.
- Installed base-APK SHA256 computed once off the UI/frame threads for mapping to exact build attestation. Report honestly marks source SHA unavailable instead of guessing from a version name. Split APK identity is not fully attested by a base hash alone.
- Save JSON via Android document picker; share JSON via an unexported, read-grant-only FileProvider restricted to one cache subdirectory/file. Revoke old URI grants before overwriting the share cache. No general storage permission.
- Schema exports no endpoint, stream key, label/source URI, auth data, logcat, free-text transport errors, scene pixels or account data. Invalid destination states collapse to unavailable. Only numeric/enum output status and system/app identity are admitted.

Not available (explicitly null/not claimed): VirtualDisplay producer FPS, acquireLatestImage internal replacement count, shared library internal encoder-input FPS, actual wire-transmission FPS and receiver-rendered FPS. Codec output is never relabelled receiver playback. No phone UI flow is in the old A/B/C artifacts; a verified new build is needed before the user can use it.

## 8. Multistream behaviour

Compatible outputs retain shared encoding and independent RTMP sockets. Differing profiles retain two independent encoder pipelines, profiles, drain/backlog/reconnect state. Three shared destinations were not removed. Three independent destinations are **not implemented** by the current planner. No ceiling increase, silent fallback or invented hardware-capacity result.

The pure lifecycle/backlog/pacing tests establish model contracts, not live EGL isolation. One blocked encoder-surface swap can delay all independent outputs on the shared GL thread. Reference capture/projection failure is also a shared failure domain. Actual transport writes/receiver stalls still need device/receiver observations.

## 9. Audio/video timing

PCM mixer/reservoir/sample clock and audio fan-out are unchanged. Existing audio timing/DSP tests are included in focused local verification. The video session epoch, phase-preserving per-output clocks and no-catch-up pacing remain unchanged. PTS diagnostic fields are encoded/source-side evidence only. No A/V lip-sync or drift acceptance can be inferred without receiver-clock/visual-audio markers.

## 10. Tests actually executed

- `python -m unittest discover -s scripts -p 'test_*.py' -q`: **113 passed**, including three new phone-diagnostic source/privacy wiring guards. These are source/integration guards, not UI/streaming execution.
- `python tools/jvm-harness/run-pipeline.py`: **158 passed, 0 failed, 16 test classes**. Executes real pure Kotlin production rules for geometry, capture ownership, frame/PTS pacing, bounded backlog, sample clock/reservoir, audio DSP/noise reduction, lifecycle and bounded diagnostic rings. Includes new 1/2/3-clock rate isolation, stall/no-burst and saturated-backlog sibling-model tests. Existing local assertion/reflective-runner bridge is used; wildcard assertion imports are expanded in scratch copies only. No Android/GL behaviour is stubbed and presented as executed streaming. Compiler comes from locally installed kotlin-jupyter-kernel/jdk4py, not the project's Android Gradle toolchain.
- Source integrity: 60 exact upstream files / five documented adaptations pass. No upstream pinned-file changes in this patch. Duplicate-import and diff-whitespace checks pass.
- The broad legacy JVM harness was attempted and **failed before tests** because StudioThemeResolver reaches excluded Compose palette types. The focused runner avoids claiming that unrelated harness is green.
- Added, **NOT RUN here**: ProgrammePreparedFrameTest native pixels/cache invalidation/removal/timer/both orientations/through-black tests (five tests); PipelineRecordingTest Android JSON/allowlist/bounded recording/restart tests (three tests). Existing probe tests extended with percentile ordering and executed in focused runner.
- Isolated Kotlin API compilation of `PipelineRecording.kt` + `VideoPipelineProbe.kt` against API-35 Android classes and the locally bundled coroutines classpath: **passed**. Platform jar obtained via GitHub Reginer/aosp-android-jar blob `4eb4b54d96953be09a2a8032e50b5b076a13d98e` (42,758,652 bytes). This checks recorder platform calls, not the Compose UI, service, native rendering, APK packaging or runtime behaviour, and is not the project's Gradle dependency set.
- Android app/module compilation, lint and native Robolectric execution of the changed Android/Compose sources: **NOT RUN**. This workspace has no Android SDK/dependency set; network access excludes the Google/Maven repositories needed to provision it. No commit/push permission was given, so remote CI cannot consume these working-tree edits. Earlier CI success does not verify these edits.

## 11. Remaining physical validation / phone workflow

No physical phone or controlled receiver is attached; no physical FPS, A/V or thermal data was generated. No user PC/ADB is required by the new source UI. After Android/native verification and an installable build, the user can start a real broadcast, open Settings -> Diagnostics -> Start, return to the game for ten minutes, then save/share JSON. Repeat matched screen-only, screen+camera, screen+media/text, multi-layer, landscape/portrait and destination-count sessions. Use the same device/game/settings/network. Receiver-rendered FPS still requires independent receiver/player evidence; the phone report cannot manufacture it.

Existing A/B/C artifacts can still be used for visual/receiver comparisons. They have no phone recorder UI; extracting internal counters from them still requires a host/ADB, so do not instruct this user to use ADB as a prerequisite. New diagnostics are not retroactively added to historical A. A corrected architecture must be tested under the same physical workload before any restoration claim.

## 12. Known risks / acceptance matrix

New source changes are pending Android compilation/native tests. Prepared-frame keys retain bounded strong references per destination, including Bitmap generation for mutable timer cards; they do not establish general cross-thread immutability of providers. Sampling overhead and native graphics/device parity remain unmeasured. GPU capture/composition replacement and independent surface backpressure isolation remain unfinished.

| Criterion | Implemented | Automated test passed | Physically verified | Blocked / not implemented |
|---|---|---|---|---|
| A Ordinary Screen Share smooth | Existing path retained; smoothness not established | Pure capture/pacing/geometry only | No | Physical evidence; GPU foundation restoration not implemented |
| B Scene Screen Share smooth | Existing Scene plus revision cache implemented in source | Pure rules only; new native tests not run | No | Android/native/device gates |
| C Screen + camera | Existing providers preserved | Not newly runtime-tested | No | Native/device composition and lifetime coverage |
| D Screen + images/graphics/text | Existing providers preserved; revision cache includes all pictures | Source guards; new native tests not run | No | Native/device pixel/cache coverage |
| E Multiple layers without unacceptable degradation | Existing plan/z-order retained | No throughput acceptance test | No | GPU-native replacement and device measurement |
| F Portrait / landscape | Existing output transform retained | Pure geometry tests passed; new native parity test pending | No | Changed Android/native output verification |
| G One/two/three destinations | Shared route retained; up to two independent | 1/2/3 clock and backlog **model** tests passed | No | Three independent encoders not implemented; real routes unverified |
| H Independent profiles | Existing two-pipeline profiles retained | Pure transform/pacing tests passed | No | Three-profile support not implemented |
| I A/V synchronized | Existing audio/video clocks retained | Pure audio/PTS rules passed | No | Receiver timing evidence |
| J No slow motion/freezes | Not established | No valid physical acceptance substitute | No | Primary bottleneck still unmeasured; main moving-frame roundtrip remains |
| K Reliable start/stop/reconnect | Existing lifecycle retained | Pure ownership/lifecycle tests passed | No | Android source removal/restart/reconnect tests/device coverage |
| L Diagnostics identify failing stage | Phone recording/export and per-stage percentiles implemented in source | Probe tests/source guards passed; Android export tests not run | No | Missing internal producer/library/receiver stages; new APK verification |

## 13. Ready for the user to broadcast?

**Not certified ready, and the requested complete GPU-native restoration is not delivered.** This is a substantive working-tree implementation (cache/correctness/status/phone diagnostics/tests), not a finished performance fix. Do not replace this statement with build-success language. No commit/push has been made. The remaining source implementation and Android/native test gates must be resolved before packaging; physical receiver comparison is then required for production-quality acceptance.
