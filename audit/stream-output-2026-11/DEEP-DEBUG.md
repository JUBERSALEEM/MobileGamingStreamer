# Deep-debug continuation — incident remains OPEN

Baseline `53d27e991a6e8d77a8904adb33190fe268cf888f`. No application, dependency declaration or workflow changes. This continuation adds executable investigation probes, not a rendering fix. The requested exact device-specific cause of the tiny gameplay patch is **not yet established**; this document must not be described as a completed diagnosis.

**Subsequent implementation and Android execution:** see [REPAIR-VALIDATION.md](REPAIR-VALIDATION.md). The baseline below predates the v0.5.57 repair and the now-passing emulator MediaProjection/pixel gates; it is retained as the investigation history, not the latest execution status.

## 1. New numerical evidence from the actual screenshot

Ran `debug/pixel_forensics.py` against the original **3120×1440** Chrome screenshot, not an illustration or a guessed recreation. Results are in `debug/pixel-results.json`, including the image hash.

* The nonblack gameplay component is **214×214**, at screenshot coordinates **(1276,725)**. Detector threshold 30, within a fixed search ROI selected for this supplied image.
* Matching an unobstructed left strip of this patch against the background game gives normalized correlation **0.9470**, at **0.1475×** scale.
* The fitted correspondence is consistent with roughly the **top-left 1440×1440 source region**, not the full 3120×1440 landscape scene merely reduced to a small rectangle. The numerical estimate is about `(0,-7,1451,1451)`; JPEG edges, sampling, possible movement and manually selected strip mean these are approximate—not exact source crop metadata.
* Thus there are **two visible failures to explain**: missing source content and too-small visible coverage. Fixing a width/height label or the bitmap flip does not explain both.
* The overlay and game appear separately in the composed frame. This supports separate treatment of bitmap inversion and capture coverage, but does not tell us which intermediate frame first became wrong.

Limits: this is screenshot-space evidence. Black areas do not reveal the actual encoded frame boundaries; receiver dimensions, actual active profile, build SHA on the phone and EGL window size cannot be reconstructed from black pixels. It does not override the user's identification of the landscape stream. Matching the background game is not proof that both game images came from the same instant.

No screenshot copies, private stream frames or generated visual replacements were added to Git.

## 2. Executed production geometry—not a reimplementation

Compiled and ran the repository's **actual** `OutputTransform.kt`, `CaptureTextureTransform.kt` and `DestinationProfile.kt` using Kotlin compiler 1.9.23 bundled in kotlin-jupyter-kernel 0.12.0.322, with jdk4py 21.0.8.2. Dependency artifacts were installed under `/tmp`, not into the repository or application's dependency graph.

`debug/GeometryProbe.kt` runs **34,992 cases** over normal phone/output dimensions, both aspect directions, 0/90/180/270 rotation, all three scaling modes, and nine pan/tilt values per axis.

Result: every FIT destination fills at least one output axis (within rounding); every FILL/CROP destination fills both. No tiny-both-axes viewport was returned. Source rectangles remained bounded.

Concrete production results for **3120×1440 input**:

| Output | Mode | Source crop `(left,top,width,height)` | Output viewport `(left,top,width,height)` |
|---|---|---|---|
| 2560×1440 landscape | FIT | 0,0,3120,1440 | 0,129,2560,1182 |
| 2560×1440 landscape | FILL | 280,0,2560,1440 | 0,0,2560,1440 |
| 1440×2560 portrait | FIT | 0,0,3120,1440 | 0,948,1440,664 |
| 1440×2560 portrait | FILL | 1155,0,810,1440 | 0,0,1440,2560 |

These results rule out **ordinary single-stage FIT/FILL math, with a full valid source and correctly sized render target**, as the entire explanation for the supplied tiny square. They do not rule out wrong input facts, existing black pixels in the input, wrong EGL target size, a stale transform or another render stage.

Also exercised actual `CaptureTextureTransform.compose` with an asymmetric crop and a vertical producer flip. The fixture maps the expected UV corners correctly. This rules out an unconditional crop/producer multiplication-order mistake in that fixture—not every possible device matrix or capture state.

Full output: `debug/geometry-results.txt`. Source hashes: `debug/source-hashes.txt`.

## 3. Exact bitmap inversion mechanism

Read the actual `QUAD_TEX_COORDS` constant and actual `SceneTextLayerLayout.ndcQuad` vertex ordering in the probe. The bottom edge samples `v=0`, Android bitmap's uploaded top row; the top edge samples `v=1`, the uploaded bottom row. The overlay shader passes UV through unchanged. No compensating bitmap transform is applied at draw/upload.

This is a concrete mapping defect and matches upside-down text. The production game quad has independent OES sampling through its producer matrix; changing shared OES UVs to cure bitmap text would be an unjustified second bug risk. No fix applied in this investigation.

## 4. Newly reproduced lifecycle defect: false “fully released”

The probe also compiles the production `SceneCompositorController.kt`, `SceneFrameHandoff.kt` and `SceneSourceLifecycle.kt`.

Fault injection supplies an EGL release action that returns without freeing its resource, representing an unsuccessful GL-thread rendezvous. The **actual production `SceneTeardownLedger`** then:

1. Reports `isComplete == true` although the resource is still allocated.
2. Suppresses that action on the next cleanup attempt.

This is not just an artificial callback contract violation: the Android adapter has exactly this behavior on a real timeout/failure:

* `SceneCompositorGL.releaseEgl:287–289` ignores `runOnGlThread`'s Boolean.
* `runOnGlThread:451–475` can return false, including after a timeout, without proving destruction occurred.
* `SceneReleaseGuard.release:187–191` marks released **before** action execution; it records an attempt, not completion.
* `SceneSource.teardown:285+` returns Unit to that ledger without exposing the timeout.
* `quitThread:295–307` removes pending callbacks and drops worker/handler references, so a queued cleanup can be removed after its caller already waited unsuccessfully.

**Deterministic failing schedule:** GL thread blocked in asset/decode/driver work → releaseInput queued but wait expires → releaseEgl queued but wait expires → quitThread removes queued cleanup → ledger says complete → future teardown skips it. The test reproduces the ledger mismatch; no actual Android driver stall was induced here.

This establishes a resource/lifecycle correctness problem. It does **not** establish that this schedule caused the tiny gameplay patch.

## 5. Resize race: exact code interleaving, not a device-occurrence claim

`SceneSource.start` performs these operations on different threads:

```text
caller                         GL callback thread
registerCallback
createVirtualDisplay begins
                               onCapturedContentResize(W,H)
                               virtualDisplay == null → return
createVirtualDisplay returns
virtualDisplay = display
                               no retained W,H exists to replay
```

The callback is attached to the GL handler, not the caller; it may be delivered while the caller is inside framework display creation. The assignment is after the framework call returns. `virtualDisplay` is also a plain cross-thread field in this class. Therefore the null-return path cannot serve as a reliable initial-size handshake.

This is a real lost-notification window. Its occurrence in the photographed session is not measured. It becomes particularly important for app-window capture or startup orientation changes where physical display metrics are not the selected content dimensions.

The independent engine uses a mailbox and registers on main; service startup currently also runs on main, so do not blindly copy the scene-race claim to that path without analyzing its distinct ordering.

## 6. Two tempting diagnoses checked and rejected/downgraded

### GL start is not simply fire-and-forget

RootEncoder `GlStreamInterface.start` calls `executor.secureSubmit`. The helper at `common/.../Extensions.kt:129–134` does `submit { code() }.get(timeout, MILLISECONDS)`. Default timeout is five seconds; exceptions are swallowed. Normal startup therefore waits. A timeout/failure remains a concern, but the appearance of a lambda does **not** prove an unconditional startup race. Do not add a blind sleep as a remedy.

### Balanced default-EGL-display ownership is not proven destructive on Android

The earlier V09 concern was too broad. Examined Android-derived platform EGL source:

https://github.com/LineageOS/android_frameworks_native/blob/19863e8c37f3168899a2b2db6e191ce1df66b6d2/opengl/libs/EGL/egl_display.cpp

`initialize:261+` increments `refs`. `terminate:435+` explicitly states display termination is ref-counted on Android and returns while `refs > 0`. This is a platform-derived implementation reference, not a dump of the user's Samsung library. It is enough to reject the generic assertion that one balanced compositor `eglTerminate` necessarily destroys another Android renderer. **V09 is withdrawn as a fault diagnosis.** Separate leaks/unbalanced counts/late cleanup need their own evidence.

RootEncoder version inspected: 2.8.1, tag commit `cca548ab7942ab50d34dede272d5da90d46c6b67`.

## 7. Remaining failure boundary and the measurement needed

The primary scene game shader uses identity MVP and a fullscreen quad. Its UV matrix can select/stretch source pixels, but cannot shrink the quad's destination positions. The pure placement function above also cannot create the observed tiny rectangle under normal input/target assumptions. The leading boundaries now are:

1. **The texture already contains the tiny/black/cropped image** because capture content/display/surface facts disagree, including an unhandled resize epoch.
2. **Compositor viewport units disagree with the actual native EGL surface size**, clipping/scaling correctly computed rectangles into a different render target.
3. **The composed image becomes wrong at the RootEncoder consumer/second-render stage**, including real producer crop state, FBO dimensions, or encoder viewport state.

These are alternatives, not three confirmed causes. Simply changing all dimensions to landscape or disabling overlays is not a discriminating experiment.

Minimum instrumented failing-session record:

| Boundary | Required measurement | What it discriminates |
|---|---|---|
| Capture | callback W/H + sequence/time; initial W/H; VD resize operations; capture SurfaceTexture producer matrix/timestamp; sparse normalized texture frame | Already wrong before composition vs compositor fault |
| Scene output | layout W/H, capture viewport and crop, GL viewport/scissor/FBO, **eglQuerySurface W/H**; composed-frame sample before swap | Logical canvas vs actual render target; precise first bad frame |
| Library input/output | consumer transform; camera/FBO sizes; portrait/forced flags and encoder viewport; sampled intermediate frame | Second-stage crop or scaling |
| Receiver | decoded pixels and format, session/geometry epoch association | Renderer problem vs receiver/stream-association problem |

Prefer the deterministic asymmetric test source; retain actual private content only with explicit consent. All ordinary logs must be redacted. Measurements should be bounded and session-scoped, not a new permanent poller or per-frame readback bottleneck.

**Execution constraint:** this workspace has no attached Android device, `adb`, running Android emulator, captured intermediate frames, or logs from the failing session. Desktop Kotlin and screenshot analysis cannot observe the missing native surface/producer facts. An instrumented run on the affected path is required to distinguish the remaining boundaries. Asking for another screenshot would not supply these facts, so this investigation does not request one.

## Reproduction of these host checks

* JVM probe: `debug/run_geometry_probe.sh`, set `JAVA_BIN`, `KOTLIN_COMPILER_JAR`, `KOTLIN_STDLIB_JAR`; compile output goes to a temporary directory and is removed. It directly compiles the named production files.
* Screenshot probe: install `numpy==2.4.6` and `opencv-python-headless==5.1.0.95` if matching the audit environment; execute `python debug/pixel_forensics.py /path/to/original/Chrome.jpg`. Version pins should be checked against installed versions if reproducing; JPEG/interpolation implementations can slightly change correlation. No screenshot is bundled.
* No Android GPU tests, receiver decode, CI build or physical cycles were run. The checks above narrow the investigation and reproduce specific code defects; they do not close the tiny-image incident.
