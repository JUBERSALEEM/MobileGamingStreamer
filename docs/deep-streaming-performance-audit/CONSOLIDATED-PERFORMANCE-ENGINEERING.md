# Consolidated streaming performance engineering

## Identity and evidence boundary

Repository `JUBERSALEEM/MobileGamingStreamer`; existing branch `arena/335c0c6e-mobilegamingstreamer`. Starting HEAD **d691292080ec414d9dad7386f0240b0c79d478a5**, clean, matched remote. No restored-index discrepancy this time. Historical remote tag **v0.5.62-release.758** resolves exactly to **c778d3b27cf5d6b758753f9f317bb616a9ff5324**; its source version is 0.5.62/code73. Current candidate retains 0.5.77-debug/code88 and existing development signer. No reset/clean/checkout/rebase/force-push, signing changes or unrelated feature deletion.

The user's smooth/cooler 0.5.62 experience is the historical product reference. It is **not** a recorded instrumented baseline. No S25 Ultra, BGMI session or external receiving-platform account/device is available here. Consequently the exact physical cause of heating, sustained FPS, GPU/SoC temperatures, gameplay latency, receiver lip-sync and endurance are **NOT VERIFIED/BLOCKED**, not invented. Source-level unnecessary work can be demonstrated independently of those physical claims.

## Architecture investigation and confirmed additional work

Historical `DualOutputEngine.renderLoop` bound each codec window on the acquisition/render owner, drew the OES source once per due output, timestamped and swapped it on that same owner. No full-frame scene bitmap/handoff existed in that path. A blocked codec swap could stall shared capture/siblings.

Current source before this batch already uses direct VirtualDisplay/OES for both independent output and `ReferenceSceneSource`. The 0.5.70 software scene / 0.5.71 HWUI intermediate paths are not presumed active: old `DestinationSceneGlRenderer` remains for legacy/test compatibility, while current broadcast source calls `DirectSceneGlRenderer`. The active Source/renderer call sites, manifest and routing were inspected; existing source-contract tests continue guarding native OES routing. Historical path inventory and excerpt are retained under `evidence/consolidated-performance/`.

Confirmed source-level costs versus the historical screen-only path:

1. **General Scene composition for an opaque screen covering the entire canvas.** Before this batch `DirectSceneGlRenderer.draw/render` always resolved a plan, enabled blending, cleared and rendered a background (including a cached full-resolution CPU bitmap + uploaded texture for ordinary solid backgrounds), then covered it with the screen. Blur backgrounds could also be computed despite being fully occluded.
2. **Repeated scene geometry resolution.** `nativeScenePlan` filtered/mapped sources every draw even when geometry and source aspects had not changed.
3. **Consumer queue-wide completion.** `IsolatedEncoderSurface.consume` used per-frame `glFinish` after sampling handoff texture. The existing producer fence alone did not authorize texture reuse; blindly removing completion would be unsafe.
4. **Preview presentation on shared render owner.** A visible monitor's `eglSwapBuffers` could block encoded rendering. Catching an exception did not prevent a blocking native call.
5. **Shared-source resize defect remained.** `ReferenceSceneSource` erased pending notification on resize, renewed the wait deadline every time, and did not mark the content callback as authoritative. The earlier independent-engine repair had not fixed that separate runtime owner.
6. **Thermal policies limited preview/speculation, not actual encoded admission.** Hardware allocation/instance hints did not establish sustained gaming performance.

These are **confirmed architectural work/hazards**, not proof of their individual share of the phone's heat regression. Current safety handoff adds a texture write/read per actual encoder group relative to 0.5.62; it is retained deliberately to isolate blocked codec windows. This report does not falsely claim the exact same pass count or physical efficiency as 0.5.62.

## Implemented architecture

```text
Main/service: consent + session identity + capture lease + emergency safety
    -> one MediaProjection -> one VirtualDisplay -> OES SurfaceTexture
       independent render owner / shared Scene Handler owner
         -> drain pending buffers, acquire timestamp, health + resize deadline
         -> phase-preserving per-codec frame clock with explicit safety cap
         -> DIRECT_SCREEN: one opaque OES quad into the existing handoff/output
            no scene plan, background bitmap/upload, blur, blend or clear
         -> other scenes: cached geometry + revision-cached textures
            full fidelity media/overlays/crop/fit/rotation/blur/transitions
         -> immutable RGBA slots (independent encoder groups only)
            producer fence -> presentation worker -> sample -> completion fence
            -> timestamp -> codec-window swap -> MediaCodec drain
            -> bounded independent destination queue/generation/keyframe gate
         -> optional preview: one-frame admission + separate window worker
            blocked UI swap cannot hold shared render owner
Shared audio source / epoch / AAC -> existing per-destination audio fanout
Stop: retire producer, stop codec as needed, await workers, release native objects
      -> completion future -> release capture lease
```

### Scene paths, caching and ownership

`SceneRenderStrategy` has explicit DIRECT_SCREEN, STATIC_LAYERS, DYNAMIC_LAYERS and COMPLEX classifications. Only exactly one visible SCREEN at x/y=0, w/h=1, rotation=0, whole framing, STRETCH, and no transition qualifies for direct rendering. No epsilon can erase an edge. Hidden sources do not disqualify. A fully occluded blur background can safely be omitted only on this exact opaque path. FIT/FILL, crop, transforms, overlays and transitions retain the complete renderer.

The cheap route is selected live from the immutable Scene snapshot, without reconnect, encoder recreation or audio mutation. Existing native GPU fixture checks 120 alternating source revisions on two canvas shapes; new assertions require no image/background/FBO/plan caches for the direct path and release of transition targets when returning to it.

Other paths cache geometry by output, Scene **identity**, dimensions, screen aspect and effective provider source aspects. Cached aspect keys are taken from the **resolved plan itself**, not a later provider read; dynamic aspect changes invalidate the plan. Images/media still use bitmap generation revisions. Dynamic layers are not frozen by plan caching: bitmap/content revision evaluation remains live. Opaque solid backgrounds use clear instead of a CPU raster/upload/fullscreen background draw. Other backgrounds preserve their existing visual mechanism. Blur resolution and transition quality are unchanged. Outgoing/incoming targets and their caches retire when a transition ends, not only at session shutdown.

Compatible outputs still share the existing complete immutable encoder-group key (including scene/profile/codec/bitrate/FPS/I-frame properties). Different profiles/scenes retain independent composition. No speculative sharing of incompatible outputs was introduced.

### GPU synchronization and preview isolation

Producer fence + `glFlush` orders composition before consumer access. Consumer creates a completion fence after its sampling draw, flushes, and waits in bounded native wait slices. **Only signaled completion permits lease return.** Failed/expired completion closes the mailbox before returning the lease, so it cannot be reacquired. Sync objects are destroyed in finally paths. If completion-fence creation fails, a conservative `glFinish` fallback remains; startup and teardown also retain required completion. Cleanup never deletes textures while their native owner may still use them.

Probe stages GPU_PRODUCER_WAIT, GPU_COMPLETION_WAIT and GPU_FINISH_FALLBACK separate submission/CPU completion wait and compatibility fallback from swap timing. These are wall-time measurements, not GPU utilization. A fence still waits for required GPU work; no unmeasured speedup is claimed merely from replacing `glFinish`.

Preview composition still borrows the source owner to sample OES safely. Its **window presentation** now uses a separate `IsolatedEncoderSurface`; at most one preview frame is admitted and replacement workers cannot accumulate behind an undrained retirement. Detached request/surface references stay alive until worker exit. Final cleanup waits for retirement futures before parent resources/capture lease can retire. This adds two small preview-sized RGBA textures while attached; it isolates blocking swaps, not a GPU-wide driver hang or arbitrarily expensive preview composition. A permanently stuck native call may still require Android/process-level recovery; safe resource ownership is not traded for a fake bounded destruction.

### Encoded workload safety governor

Both independent `DualOutputEngine` and shared `ReferenceSceneSource` now apply `EncodedWorkloadGovernor` to **actual frame admissions**, not just preview. It uses fresh OS thermal evidence and real consumer pressure (mailbox refusals for independent groups, swap budget pressure for shared route). Configured profile and actual admission cap remain separate from measured encoded/delivered FPS.

Conservative candidate policy, **not physically calibrated sustainable tiers**:

- NORMAL/WARNING: preserve requested admissions; require 10 seconds sustained pressure before constraining.
- Sustained pressure: cap affected encoded admissions at min(requested,30).
- Android critical status >=4: immediate min(requested,15) cap.
- Android emergency/shutdown status >=5: service performs controlled session stop with an explicit reason, rather than leaving indefinite high load.
- Recovery: fresh stable cool evidence, 120-second dwell, restore 15 FPS per step until requested target. Thermal-origin constraints cannot recover on unknown/stale status. One locally pressured group does not constrain a healthy sibling; real device-wide thermal pressure can constrain all groups.

`OutputFrameClock.setFps` rebases the admission deadline from the last actual presentation without PTS reset or catch-up bursts. Resolution, bitrate, audio settings and destination identity remain unchanged. Caps/reasons appear in the existing foreground notification and bounded session diagnostics. Opt-in redacted recording includes numeric encoder-group caps and capture-freshness state. No new frame-loop IO, polling thread, GPU temperature or fabricated utilization metrics. Thresholds require S25 Ultra/BGMI qualification before a thermal-performance approval.

### Capture health and safe failure/recovery

Session-scoped content-size authority is preserved, including in the shared source callback. Pending old buffers are drained, not erased. Shared outstanding resize waits no longer renew indefinitely; its original four-second failure budget is preserved. Independent outstanding startup/resize deadline remains ten seconds.

`CaptureFrameHealth` distinguishes STARTING, WAITING_FOR_FRESH_FRAME, RUNNING, QUIET, STALLED, STOPPING and STOPPED. Acquisition of an unchanged producer timestamp cannot prove a fresh resize frame. Ongoing duplicate acquisitions with continuing callbacks confirm no timestamp progress and produce a shared-source failure, not a fictitious independent encoder failure. Old-boundary buffers never satisfy readiness. Terminal states reject late acquisitions.

Silence alone becomes **QUIET**, not falsely healthy and not falsely a confirmed stall: SurfaceFlinger may legitimately stop producing on static content. New timestamp progress recovers QUIET to RUNNING. A confirmed timestamp stall or acquisition failure ends the shared capture with diagnostics and requires a legitimate restart; no reused projection token or forbidden second VirtualDisplay is attempted. Normal resize uses the existing VD. Projection revocation and explicit session start/stop continue through existing generation/lease owners. Automatic fresh-consent recovery without the user is intentionally not claimed or attempted.

## Calculated memory/work comparison (NOT measured device memory)

Let R=width*height*4 bytes. Owned handoff storage remains **2R per actual independent encoder group**. Plain screen general composition previously could also retain one R CPU background bitmap and one R uploaded background texture per output. Exact direct eligibility removes those and the covered background draw. For that configuration the explicitly owned handoff/background subset changes from **4R to 2R**; this excludes codec/native/driver memory and is not a measured PSS reduction.

| Canvas | R | Two handoff textures | Covered background CPU+GPU removed when eligible |
|---|---:|---:|---:|
| 1920x1080 | 8,294,400 bytes | 16,588,800 bytes | 16,588,800 bytes |
| 2560x1440 | 14,745,600 bytes | 29,491,200 bytes | 29,491,200 bytes |

Each active full-resolution blur target adds R. Whole-scene transition uses two R targets, with possible per-scene blur intermediates. Those transition resources now retire on transition completion. Gradients/imported backgrounds still retain their configured caches when visible; imported media sizes are provider-dependent. Capture BufferQueue, codec buffers, EGL window buffers and driver overhead are **unmeasured**, not zero. Attached preview adds 2*previewWidth*previewHeight*4 bytes in its handoff pool. No output quality reduction is hidden in these calculations.

## Local verification before consolidated CI

- `python tools/jvm-harness/run-pipeline.py`: **241 pass / 0 fail**, 32 classes; includes new scoped wait, capture state, governor and adaptive clock rules. Actual pure Kotlin behavior, not Android stubs presented as native execution.
- `python -B -m unittest discover -s scripts -p 'test_*.py'`: **138 pass / 0 fail**, including six new integration guards. It also invokes **110 pass / 0 fail** overlapping performance-policy cases; do not sum unique coverage.
- New Scene strategy tests: four cases, scheduled for full Gradle unit execution (not claimed locally executed).
- Existing seven mandatory native tests remain mandatory. Added **EncodedProjectionFreshnessTest** as an eighth mandatory identity, with **no skip path**. It uses real consent/MediaProjection/OES, production renderer/presentation, two actual AVC encoders at different canvas dimensions, actual decoder images, red/green/red phase checks, actual orientation requests/content-size callbacks and strictly monotonic decoded PTS. Software codecs are allowed **only in this test**, not as a production fallback. It is not RTMP receiver, audio or sustained hardware-throughput evidence.
- Existing asymmetric blocked-presentation/native pixel test, source revision/transition tests and destination lifecycle tests retained; no assertions removed to pass. Existing source assertion spelling was preserved when restructuring preview request-change checks.
- Workflow YAML and all embedded bash blocks pass local syntax checks. `git diff --check` passes. No signing/version/configuration override, disabled Scene feature or production test color hook: synthetic color control exists only in `src/debug`.

## Consolidated qualification and delivery

All planned source changes were batched before committing/pushing and before any new CI invocation. The one final candidate workflow will execute compile/unit/lint/signature/install/native tests and upload exact-source APK/evidence. It now verifies a non-destructive update over the prior immutable verified debug APK, checking both prior binary hash and preservation of an application-data sentinel. No baseline build is repeated. The development signer fingerprint is enforced. No independent overlapping evidence-build workflow is needed.

**Final consolidated CI: SUCCESS** — [47194360821](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47194360821), exact runtime source **c731748ac012f390d0ac2e5639acf93f30ff1287**, source tree **fb59f315365d04187d3cda840a2732bf510c13fd**. Read-only archived extraction [47197686306](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47197686306) SUCCESS; no rebuild. Structured exact annotations are preserved in `evidence/consolidated-performance/final-exact-evidence.json`.

- Android app **2810**, Scene engine **231**, RTMP **67** tests: zero failures/errors/skips. Chat **80 executions / 20 repetitions**, zero failures/skips. Unit/lint step SUCCESS.
- API35 x86_64 SwiftShader instrumentation: **8 mandatory PASS**, zero FAIL, exactly **3 existing hardware-capacity SKIP**. These are not physical hardware throughput passes. Real encoded/decoded red/green/red pixels and monotonically increasing decoded PTS passed on both small canvases through orientation requests. This does not test external RTMP AV or endurance.
- APK filename: `candidate-evidence/MobileGamingStreamer-0.5.77-debug-c731748ac012-debug.apk` in [artifact 15770206301](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/47194360821/artifacts/15770206301).
- Package `com.jubersaleem.mobilegamingstreamer.debug`; version **0.5.77-debug**, code **88**.
- APK SHA-256 **c588ad523572cb3edf36520867092398d73adc9afbb7c1149a8b96d38e155f22**.
- APK v2 signature verified; unchanged certificate SHA-256 **9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b**.
- Non-destructive update over exact previously verified 3d7f98f APK succeeded, application-data sentinel preserved, no uninstall/clear-data. Launch Status ok and live PID verified.
- CI records build-start timestamp `2026-12-03T20:17:51Z`, JDK17 / Gradle8.13. This is the runner's recorded clock, not a statement changing the session date.
- Compilation needed three explicitly documented corrected-source attempts before this success. None ran in parallel, no failed attempt was relabeled a pass, no assertion or mandatory identity was dropped. Read-only evidence jobs were necessary because artifact-storage access from this sandbox returned EOF; they did not build APKs.
- This report/evidence follow-up changes documentation only; it does not alter the qualified runtime or justify another build.

## Qualification boundary and device procedure

The code batch is an engineering candidate, not a demonstrated cure for Samsung/BGMI heat. No physical frame delivery, heat reduction, 60 FPS, 2K60 sustainability, gameplay responsiveness or endurance result is claimed. External RTMP receivers/audio playback and the full asymmetric codec/network/context-loss/driver-hang matrix are not comprehensively certified by the local decoder fixture. A matching configured profile/codec allocation is not a sustainable-profile approval.

Install the exact same-signed candidate over the existing debug app without clearing data. On a cool S25 Ultra record exact model, One UI/Android, app hash, ambient conditions, network and selected output/scene/preview settings. Compare c778d3b baseline and candidate with identical BGMI sessions and receiver settings: game-only; one 1080p30/60; two 1080p30/60; then 1440p30 and only qualified higher tiers. Repeat screen-only/static/dynamic/complex scenes and preview on/off. Capture phone-only bounded redacted diagnostics plus receiver decoded FPS/AV observations. Record cold and stabilized intervals, 30/60/120-minute sessions, secondary-only disconnect/reconnect and orientation/minimize/revocation cases. Do not keep heating an already-overheated device. Actual safety cap/restoration must be visible and audio must stay continuous. No PC/ADB burden is assumed for the owner.

**Release approval remains BLOCKED on physical/receiver/endurance evidence ; the final consolidated CI is green.** Outstanding test-matrix gaps must remain visible; a green finite fixture is not universal reliability certification.

### First consolidated compile correction

Run 47190695222 (26b877f) failed `:app:compileDebugKotlin`: the new app-side plan cache called `SceneLayer.contentAspectFor`, whose existing visibility was internal to scene-engine. No APK/native success from this run. The correction exposes this existing pure geometry formula as the public shared renderer contract, rather than duplicating crop mathematics or disabling cache assertions. Direct run-log/artifact downloads from this sandbox returned storage-host EOF. Read-only extraction 47191550194 exposed the exact compiler error from preserved build.log; its later binary-identity step correctly had no APK to read. It did not rebuild. The next batched corrected candidate is a new source qualification, not an infrastructure retry or overlapping run.

Run 47191794868 (35693c0) compiled production but failed instrumentation compilation: wildcard imports of both Scene model packages left `SceneLayer` unresolved in the new fixture. Replaced the debug probe wildcard with its two explicit Activity/Service imports. Read-only extraction 47192955384 retrieved the precise preserved error without rebuilding. No native/APK qualification was claimed from this failed run. This second genuine compiler correction requires a new exact-source qualification; no old APK is relabeled.

Run 47193208897 (a9b3023) also stopped at instrumentation compile: the import disambiguation inadvertently omitted the existing `scene.ProjectionConsentProbe` helper. Read-only extraction 47194274533 confirmed this exact unresolved symbol. Added its explicit import and reviewed remaining fixture symbols. These compile iterations are real defects in the new fixture, not infrastructure retries or successful native evidence; the earlier correction should have included this helper.
