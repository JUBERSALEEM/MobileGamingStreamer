# Dual Independent-Output Streaming — Architecture Review

Date: 2026-11-24
Status: **PHASE 1 DELIVERABLE — REVIEW ONLY. NO IMPLEMENTATION.**
Branch: `arena/6bf9f13d-mobilegamingstreamer` @ `958826b`
Scope: can this app produce **two simultaneously live, independently
transformed and independently encoded** video outputs — YouTube Direct
landscape 2560×1440@60 **and** Custom RTMP portrait 1080×1920@60 — from a
**single** screen-capture session?

Classification key used throughout: CODE VERIFIED (read in source),
UNIT TESTED, INTEGRATION TESTED, CI VERIFIED, EMULATOR VERIFIED,
PHYSICAL DEVICE VERIFIED, NOT VERIFIED, BLOCKED.

> **Headline answer.** The current engine **cannot** do this, and that is
> currently reported honestly. The fix is **not** an extension of the
> existing `StreamBase` subclass (Option A) and **not** a second capture
> pipeline (an early form of Option C). It is **Option C-restricted**:
> **one** `MediaProjection` → **one** `VirtualDisplay` → **one** shared
> frame producer → **two wholly independent** legacy-RTMP output pipelines,
> each with its own EGL/GL transform and its own `MediaCodec`. Even the
> Android-14 native `VirtualDisplay` multi-surface mirror is rejected,
> because it produces two *copies of one rendition*, not two renditions.
> Whether the S25 Ultra sustains this is **NOT VERIFIED** and must be
> proven on the physical device before any claim.

---

## 1. Verified current architecture

Everything in this section was read from source in this repository or from
RootEncoder at **tag `2.8.1`** (the version the app actually resolves). No
claim here rests on a config model or a unit test existing.

### 1.1 The capture chain is a single, unshared rendition

```
MainActivity (MediaProjection consent)
        │  projection token (single use)
        ▼
RtmpBroadcastService.buildVideoSource()                  capture/RtmpBroadcastService.kt:1183
        ├── ScreenSource(this, projection)      (default)          :1190
        └── SceneSource(this, projection, …)    (scene editor)     :1192
                        │
                        ▼  exactly ONE createVirtualDisplay per session
        ScreenSource  → library-owned VirtualDisplay          (external)
        SceneSource   → scene/SceneSource.kt:166 createVirtualDisplay
                        │  virtual display renders into the GL input SurfaceTexture
                        ▼
        RootEncoder GlStreamInterface.draw()
                        │
                        ├── surfaceManagerEncoder       → videoEncoder.inputSurface
                        └── surfaceManagerEncoderRecord → videoEncoderRecord.inputSurface
                        ▼
        MediaCodec H.264 (single stream rendition, optionally one record rendition)
```

Code-verified facts:

| # | Fact | Evidence |
|---|---|---|
| F1 | Exactly **one** `createVirtualDisplay` runs per session; `ScreenSource` and `SceneSource` are mutually exclusive (`buildVideoSource` returns one or the other). | `RtmpBroadcastService.kt:1183–1203`; `SceneSource.kt:165–171` |
| F2 | The app targets **SDK 36** (`compileSdk 36`, `targetSdk 36`, `minSdk 29`). | `app/build.gradle.kts:10,14,15` |
| F3 | Foreground service types and the `FOREGROUND_SERVICE_MEDIA_PROJECTION` permission are already declared. | `AndroidManifest.xml:5,39,61` |
| F4 | There is **no** bitmap / `ImageReader` / `PixelCopy` capture path in the live-broadcast chain. Scene text is composited on the GPU by `SceneCompositorGL`; bitmaps exist only for still-image layers (`SceneImageLoader.decodeBitmap`), not per frame. | `SceneSource.kt:113–115`; `SceneCompositorGL.kt` |
| F5 | The scene path already renders into **one** EGL output surface (`eglSurface` created from a single `outputSurface`). It is a real GL compositor, not a bitmap compositor. | `SceneCompositorGL.kt:118,134,494` |

### 1.2 The existing "multistream" is one rendition fanned into N sockets

`MultiRtmpStream` extends RootEncoder's `StreamBase`. Code-verified:

| # | Fact | Evidence |
|---|---|---|
| F6 | One encoded video buffer is written to every client verbatim; per-client failures are swallowed so one dead output cannot stop another. | `MultiRtmpStream.kt:280–296` (`getVideoDataImp`) |
| F7 | One SPS/PPS/VPS triple is written to every client. | `MultiRtmpStream.kt:269–278` (`onVideoInfoImp`) |
| F8 | One encoded audio buffer is written to every client. | `MultiRtmpStream.kt:249–…` (`getAudioDataImp`) |
| F9 | The primary is sized/started by `startStreamImp`; the secondary attaches to the **already running** encoder and is given the *same* resolution and fps. | `MultiRtmpStream.kt:215–229`, `:89–104` |
| F10 | The secondary can be detached without touching the primary or the encoder. | `MultiRtmpStream.kt:105–110` (`stopSecondaryStream`) |

So today: **N destinations = 1 encode + N identical sends.** Resolution,
fps, bitrate, orientation and codec are necessarily identical for every
destination. This is exactly what the deliverable must stop pretending is
independence — and today it does not pretend: differing profiles are
refused (§1.5).

### 1.3 RootEncoder 2.8.1 cannot be configured into two renditions

Read from `pedroSG94/RootEncoder` at **tag `2.8.1`**, not `master`.

| # | Fact | Evidence (tag 2.8.1) |
|---|---|---|
| F11 | `StreamBase` owns **one** `videoEncoder`, **one** `audioEncoder`, **one** `glInterface`, and `startStream(endPoint)` takes **one** URL. | `StreamBase.kt` — `videoEncoder by lazy`, `audioEncoder by lazy`, `glInterface = GlStreamInterface(context)`, `fun startStream(endPoint: String)` |
| F12 | `prepareVideo` *does* prepare a second encoder (`videoEncoderRecord`, a "record" rendition) — **but** it throws `IllegalArgumentException` unless the record aspect ratio **equals** the stream aspect ratio. | `StreamBase.kt` `prepareVideo(...)`: `if (recordWidth/recordHeight != width/height) throw IllegalArgumentException("The aspect ratio of record and stream resolution must be the same")` |
| F13 | …and that second encoder's output is routed **only** to the local record controller, never to an RTMP client. | `StreamBase.kt` `getVideoDataRecord` → `recordController.recordVideo(...)` only |
| F14 | In `GlStreamInterface.draw()`, the encoder surface and the record surface are rendered with the **same** `orientation`, `isPortrait`, `streamOrientation`, flips and `streamViewPort`. Only `w`/`h` differ. | `GlStreamInterface.kt` `draw()` — `mainRender.drawScreenEncoder(w, h, orientation, streamOrientation, isStreamVerticalFlip, isStreamHorizontalFlip, streamViewPort)` for **both** surfaces |
| F15 | `MainRender` stores a **single** `width`/`height` and a single `ScreenRender`; there is no per-output render target. | `MainRender.kt` `initGl(...)`, `screenRender.setStreamSize(...)` |
| F16 | `getSurfaceTexture()` is exposed **only** when the video source is `NoVideoSource` — the library's own supported seam for feeding externally rendered frames. | `StreamBase.kt`: `if (videoSource !is NoVideoSource) throw IllegalStateException("getSurfaceTexture only available with VideoManager.Source.DISABLED")` |
| F17 | `NoVideoSource.start(surfaceTexture)` simply adopts the external texture and runs — it does not capture anything. | `NoVideoSource.kt` `start(...)`, `isRunning()` |

**Consequence (F11–F15):** one `StreamBase` can never emit two renditions
that differ in aspect ratio/orientation, and therefore never two that
differ in portrait vs landscape. The "different record resolution" API is
aspect-locked, transform-shared, and record-only. It is a decoy for this
feature and must not be used to fake it.

**Consequence (F16–F17):** `StreamBase` *can* nonetheless be driven as a
**pure encoder+transport** unit fed by a texture we render ourselves.
That is the hinge the whole recommendation turns on.

### 1.4 Android's own capture rules make "just capture twice" impossible

| # | Fact | Evidence |
|---|---|---|
| F18 | On **Android 14+ (API 34+)**, `MediaProjection#createVirtualDisplay` may be called **once per `MediaProjection` instance**, and each consent `Intent` may be passed to `getMediaProjection` **once**. A second call throws `SecurityException`. | [Android 14 behaviour changes](https://developer.android.com/about/versions/14/behavior-changes-14); [Media projection guide](https://developer.android.com/media/grow/media-projection) |
| F19 | With `targetSdk 36` this is in force on the S25 Ultra. Two capture sessions would require two user consent prompts and two foreground-service capture sessions. | F2, F3, F18 |
| F20 | The **only** supported way to change a live capture's target is `VirtualDisplay#resize` + `VirtualDisplay#setSurface` (or `setSurface` alone) — never a second `createVirtualDisplay`. | F18 (same sources) |

**Consequence:** "Option B = two independent MediaCodec pipelines" is only
viable if **both** read from **one** capture. Independence has to live
*downstream* of the virtual display, not at the projection.

### 1.5 The destination model is real, but mostly not wired to pixels

| # | Fact | Evidence |
|---|---|---|
| F21 | `DestinationProfile` carries orientation, quality, fps, bitrate, codecs, encoder name, audio settings, scaling, crop pan/tilt — a genuine independent-output model. | `destinations/DestinationProfile.kt` |
| F22 | `MultiOutputCompatibility.check` classifies a selection as `Compatible(shared)` / `NoDestinations` / `Incompatible(aLabel, bLabel, difference)`; the message **names both destinations and the differing field** and says the build encodes everything from one encoder. | `MultiOutputCompatibility.kt:33,38,47,67–96` |
| F23 | `LiveOutputPlan.build` refuses an invalid profile, refuses differing profiles, and picks exactly **one** `encoderProfile`. | `LiveOutputPlan.kt:49–…` |
| F24 | GO LIVE calls `resolveOutputPlan`; on refusal it sets an actionable status message and returns `null`, blocking the broadcast. | `MainActivity.kt:1700–1722` |
| F25 | **No UI writes the profile blob.** `DestinationProfileCodec.PREFS_KEY` is *read* (`MainActivity.kt:1671`) and passed through `migrateLegacySession`, but `DestinationProfileCodec.encode` has **no caller** anywhere in `app/src/main`. | grep of `app/src/main/java` |
| F26 | Therefore today every destination's profile is derived from the **one global** quality/fps/orientation picker, so all selected destinations are always `Compatible` and the `Incompatible` path is effectively unreachable from the UI. | F24, F25 |
| F27 | `RtmpBroadcastService.EXTRA_OUTPUT_PLAN` is declared and `putExtra`-ed but **never read** by the service. The plan does not yet alter encoder preparation. | `RtmpBroadcastService.kt:3418`, `MainActivity.kt:678` |
| F28 | **Portrait is already genuinely portrait** where it is honoured: `profileDimensions("1440p", portrait=false)` → `2560×1440`; `profileDimensions("1080p", portrait=true)` → `1080×1920`; `prepareVideo` is then called with those real dimensions. | `VideoCapabilityGate.kt:20–30`; `RtmpBroadcastService.kt:1891–1894` |

Honest verdict on §1.5: the **model and the refusal logic are real and
tested**; the **per-destination editing UI is absent**, and the **plan does
not yet reach the encoder**. Any report of "independent destinations" at
HEAD must say precisely this.

### 1.6 Two existing seams that a real implementation can build on

| # | Fact | Evidence |
|---|---|---|
| F29 | A standalone hardware H.264 **surface-input** encoder already exists and works on-device as a *diagnostic* (encoded frames are counted and discarded; it never transports). It selects an encoder via `EncoderCapabilityProbe` and drains output on its own thread. | `capture/H264SurfaceEncoder.kt:17–155`; `capture/ScreenCaptureService.kt:75–95`; entry point `MainActivity.kt:798–804` ("H.264 capture test running") |
| F30 | `EncoderCapabilityProbe.listSurfaceAvcEncoders()` enumerates **hardware**, surface-capable AVC encoders, and `isComboSupported` answers size+rate support. This is the correct primitive for an explicit capability check. | `EncoderCapabilityProbe.kt:33–66` |
| F31 | A real **GL compositor** already renders a scene graph through its own EGL context and one output surface. | `SceneCompositorGL.kt:198–…`, F5 |
| F32 | The legacy RTMP transport (`com.pedro.rtmp.rtmp.RtmpClient`) is usable **directly**, independently of `StreamBase`. The app already does this — it creates clients directly. | `MultiRtmpStream.kt:17,60,61,135` |

F29–F32 mean the two hardest pieces (surface-input encoder + GL compositor
+ transport) **already exist separately in this codebase**. Phase 2 is
assembly of proven parts plus new plumbing — not a from-scratch encoder.

---

## 2. Target and non-goals

**Target.** One capture session; YouTube Direct (landscape 2560×1440@60)
and one Custom RTMP destination (portrait 1080×1920@60) live at the same
time, each with its own transform, encoder configuration, bitrate, and
lifecycle.

**Explicit non-goals / prohibitions carried into every phase.**

- No second `createVirtualDisplay` (F18). No second consent prompt per
  broadcast for a dual-output session.
- No bitmap / `ImageReader` / `PixelCopy` / `glReadPixels` frame path
  (F4 keeps us GPU-only). No GPU readback in the steady state.
- No shared mutable encoder configuration. Each output owns its
  `MediaFormat`, encoder, EGL surface and client.
- No silent downgrade. If the device cannot hold both, GO LIVE refuses
  with a named limitation (F22/F23 style), it does not quietly drop to
  1080p or 30 fps.
- No claim of success from a config model, a unit test, an emulator run or
  a compile. Only §8's device gates convert anything to
  PHYSICAL DEVICE VERIFIED.
- No change to app ID, package identity, signing, OAuth scopes/credentials,
  or existing permissions (F3 already suffices).
- Do not use `prepareVideo(recordWidth=…)` (F12–F14) as a vehicle for the
  second output.

---

## 3. The three options

### Option A — Extend RootEncoder / subclass `StreamBase` twice

Add a "dual rendition" capability on top of RootEncoder: per-output GL
render target and per-output encoder inside one `StreamBase`, or two
`StreamBase` instances sharing one source.

**What is genuinely possible:** two `StreamBase`-derived instances each
created with `NoVideoSource`, each prepared with different
width/height/fps/bitrate, each started with its own URL, each fed from our
own GL renderer via `getSurfaceTexture()` (F16, F17). The library even
starts the encoders for us (F11 is a limitation for *renditions*, not for
*instances*).

**Why it still fails as the recommendation:**

1. **The GL layer is the blocker, not the encoder.** We would have to
   bypass `GlStreamInterface`/`MainRender` entirely to get two different
   transforms, because `draw()` renders both surfaces with identical
   orientation/viewport and `MainRender` has one size (F14, F15). Once we
   have bypassed the renderer and are feeding `SurfaceTexture`s ourselves,
   the library contributes only "encoder + RTMP client" — which is exactly
   what Option C assembles explicitly, with far clearer ownership.
2. **Two `StreamBase` instances double the audio path.** Each would run
   its own `AudioEncoder` thread and its own `audioSource.init(...)` (F11);
   with a microphone source that means competing capture on the same
   source, or a second source registering on top of the first. Mitigating
   it means feeding one instance `NoAudioSource` and re-injecting
   already-encoded AAC — at which point the library is a transport again.
3. **Fighting upstream.** `StreamBase` is `abstract` with abstract
   `startStreamImp/stopStreamImp/onVideoInfoImp/getVideoDataImp/
   getAudioDataImp`; the supported extension point is *one* streaming
   protocol, which we already override (`MultiRtmpStream`). A dual-rendition
   `StreamBase` is a fork of library internals, sensitive to every
   RootEncoder upgrade.
4. **`prepareVideo` cannot be reused for the second rendition** (F12–F14),
   so the "just use the record encoder" shortcut is unavailable and the
   aspect/transform limitation stands.

**Assessment against the required criteria**

| Criterion | Option A |
|---|---|
| MediaProjection restrictions | Fine — no extra capture; but nothing gained either (F18) |
| EGL / GL Surface handling | **Fails.** Must replace `GlStreamInterface` anyway (F14, F15) |
| Timestamp / PTS accuracy | Good if we stamp our own (`setPresentationTime`), but we must own it either way |
| Encoder profile/res/FPS independence | Achievable per instance; aspect-lock only blocks the record-encoder shortcut |
| Audio sync | **Weak.** Two `AudioEncoder`s and two sources; risks duplicate capture |
| HW encoder availability + session limits | Same exposure as C — unknown until tested |
| Memory / GPU / thermal / battery | Two EGL contexts **plus** two library GL stacks (each with its own photo/preview/record managers) — worst of the three |
| S25 Ultra capability | Unproven either way |
| Cleanup / lifecycle | Murkiest: library `release()`, lazy encoders, and our bypassed renderer must agree |
| One destination disconnecting | Good, already proven in `MultiRtmpStream` (F6, F10) — the one real advantage |
| Reconnect while other stays live | Good (`startSecondaryStream` pattern, F9, F10) |
| YouTube Direct compatibility | Unchanged/no gain |

### Option B — Separate `MediaCodec` pipeline per destination

Two independent encoders, conceptually one per destination, each with its
own configuration.

**Why it fails as stated:** without a shared upstream it implies **two
captures**, and two captures are **prohibited** on API 34+ (F18, F19). You
cannot open a second virtual display on the same token, and a second
consent-driven session would mean two OS capture prompts for one GO LIVE,
two foreground-service capture sessions, and two screen-scrape reads of the
same panel — a doubled GPU/bandwidth cost for strictly less independence
than one capture with two downstream pipelines.

If "Option B" is redefined as "one capture, two `MediaCodec` encoders" then
it *is* Option C, minus the shared-frame-source discipline and minus the
independent transforms. The useful part of B (its own `MediaFormat`, own
drain thread, own transport) is adopted inside C.

**Assessment against the required criteria**

| Criterion | Option B (literal) |
|---|---|
| MediaProjection restrictions | **BLOCKED.** Second `createVirtualDisplay` throws `SecurityException` (F18) |
| EGL / GL Surface handling | Two complete capture→GL stacks; double resources |
| Timestamp / PTS accuracy | Two unsynchronised clock origins; audio would have to be duplicated |
| Encoder profile/res/FPS independence | Genuinely independent — the only real strength |
| Audio sync | **Fails.** Two audio captures on one source, or an AAC fan-out with two PTS bases |
| HW encoder availability + session limits | Two simultaneous sessions per app process; limits unknown |
| Memory / GPU / thermal / battery | Worst: two virtual displays, two GL stacks, two encoders |
| S25 Ultra capability | Unproven |
| Cleanup / lifecycle | Two capture sessions to revoke; a user "Stop sharing" prompt per session |
| One destination disconnecting | Easy (fully separate) |
| Reconnect while other stays live | Easy |
| YouTube Direct compatibility | Two consent prompts breaks the single-GO-LIVE contract |

### Option C — Shared capture, independent GL output pipelines

**One** capture session; **one** frame producer; **two** wholly independent
output pipelines downstream, each = own EGL surface on own encoder's input
`Surface` + own GL transform + own `MediaCodec` + own RTMP client. Both
transports are driven directly by our own code (F32), not by
`StreamBase`.

```
MediaProjection (ONE consent, ONE session)          ← F18/F19
        │  createVirtualDisplay(...) ONCE           ← F20 for any later change
        ▼
 ┌──────────────────────────────────────────────┐
 │ SharedFrameSource                            │
 │  • owns the VirtualDisplay + its target      │
 │  • exposes ONE externally-rendered frame     │
 │    producer: EGL context + SurfaceTexture    │
 │  • pulls frames on its own thread, stamps    │
 │    ONE monotonic PTS base                    │
 └──────────────────────────────────────────────┘
        │  frames (texture id + shared PTS)
        ├───────────────────────┬──────────────────────────────
        ▼                       ▼
 ┌───────────────┐      ┌───────────────┐
 │ OutputPipeline A      │ OutputPipeline B          │
 │ LANDSCAPE     │      │ PORTRAIT                  │
 │ 2560×1440@60  │      │ 1080×1920@60              │
 │ • own EGL ctx │      │ • own EGL ctx             │
 │ • own transform      │ • own transform (rotate   │
 │   (fit/fill/crop)    │   90°, real pixels)       │
 │ • own MediaCodec     │ • own MediaCodec          │
 │ • own MediaFormat    │ • own MediaFormat         │
 │ • own drain thread   │ • own drain thread        │
 └───────┬───────┘      └───────┬───────────────────┘
         ▼                      ▼
   RtmpClient A            RtmpClient B             ← F32
   (YouTube Direct)        (Custom RTMP)
         │                      │
   lifecycle A             lifecycle B              ← independent
```

**CPU-side audio:** encode AAC **once**, then fan out the encoded access
units and the `AudioSpecificConfig` to both clients with a **single**,
shared PTS base. Audio is the one thing that *should* be shared: it is
already identical for both outputs (same mic, same sample rate, same
bitrate per `sameOutput`), and duplicating the microphone would be a
correctness bug, not independence.

**Assessment against the required criteria**

| Criterion | Option C |
|---|---|
| MediaProjection restrictions | **Compliant.** One consent, one session, one `createVirtualDisplay`; later changes use `resize`/`setSurface` (F18, F20) |
| EGL / GL Surface handling | Two EGL contexts + two window surfaces on two encoder input `Surface`s; both contexts are ours, transforms are ours (F31 shows this is already done in-app) |
| Timestamp / PTS accuracy | **One** PTS base from the frame producer + one audio clock; each encoder gets `setPresentationTime` with that same base ⇒ both outputs and audio share a clock by construction |
| Encoder profile/res/FPS independence | **Full.** Separate `MediaFormat` per output; fps independence is per-encoder (each may be 60, or one 30) |
| Audio sync | Strong: single audio encode, single clock, duplicated AAC with identical PTS |
| HW encoder availability + session limits | **The real risk.** Needs the explicit capability check (§6) and a device gate (§8) |
| Memory / GPU / thermal / battery | Two 60 fps GL passes + two encoders. Extra GPU ≈ 2560×1440 + 1080×1920 per frame vs one 2560×1440 today — material but bounded; no readbacks, no bitmaps |
| S25 Ultra capability | **NOT VERIFIED — device gate required** |
| Cleanup / lifecycle | Deterministic: one capture to revoke; each pipeline tears down its own EGL surface/encoder/client |
| One destination disconnecting | Each pipeline owns its client; a failure is reported to that output only, the other keeps encoding |
| Reconnect while other stays live | The disconnected pipeline can rebuild its client (and, if needed, re-prepare its encoder) without touching the other |
| YouTube Direct compatibility | Preserved: output A keeps the existing direct lifecycle, declaration from its own profile, `EXTRA_STATUS_LIVE_START` latch |

---

## 4. Recommendation

**Recommend Option C, in a restricted form: shared capture, independent
GL+encoder+transport pipelines, with a single shared audio encode.**

Reasons, in priority order:

1. **It is the only option that is legal on API 34+** (F18/F19). Option B
   as literally stated cannot be built on this device.
2. **It is the only option that gives real, per-output transforms.** Option
   A cannot, because the library's draw path applies one orientation and
   one viewport to every encoder surface (F14, F15). Portrait must be real
   pixels (1080×1920), never a rotated label (F28 shows the app already
   honours this where it can).
3. **It minimises new, unproven machinery.** Option C reuses three things
   that already exist in this repository: the surface-input encoder pattern
   and capability probe (F29, F30), the GL compositor approach (F31), and
   the direct `RtmpClient` transport already used for the secondary output
   (F32). Phase 2 is assembly and plumbing, not encoder invention.
4. **It keeps the audio path honest with the least risk.** One AAC encode
   and one clock removes duplicate-microphone and drift bugs by
   construction rather than by tuning.
5. **It degrades in a controlled, reportable way.** If two encoders cannot
   be sustained, the *same* architecture runs one pipeline — that is
   exactly today's behaviour, reached deliberately instead of silently.
6. **It does not fork the library.** We stop depending on
   `GlStreamInterface`/`StreamBase` for the video path, so RootEncoder
   upgrades stop being able to silently change our output semantics. We
   keep using it for what it does well today via the existing
   `MultiRtmpStream` path until C supersedes it per §7.

**What is explicitly rejected and why**

- *The native `VirtualDisplay` multi-surface mirror* (one virtual display,
  two surfaces attached via `setSurface`, a natural-looking cheap "one
  capture, two outputs"). Rejected: `setSurface` moves **one** output to a
  **different** surface; it does not deliver the same frame to two
  surfaces *and* it cannot apply two different transforms. Two surfaces =
  two copies of one rendition, which is precisely the misleading model the
  directive forbids. If a future need is "same rendition to two
  destinations", the existing `MultiRtmpStream` fan-out is the correct,
  cheaper answer.
- *`prepareVideo(recordWidth/recordHeight)`*: aspect-locked (F12),
  transform-shared (F14), record-only (F13). Unusable for this feature.
- *Bitmap/`ImageReader`/`glReadPixels` hand-off between pipelines*:
  adds CPU copies and stalls, violates the no-bitmap constraint, and is
  unnecessary with two EGL context.

---

## 5. Exact classes and files

### To create

| File | Purpose |
|---|---|
| `capture/DualOutputEngine.kt` | Session orchestrator: owns the single capture, the two `OutputPipeline`s, the shared audio encode, and the plan→engine mapping. Single start/stop/cleanup authority. |
| `capture/SharedFrameSource.kt` | Owns the one `VirtualDisplay` target and the frame producer (EGL context + `SurfaceTexture` + frame-available loop) that both pipelines consume. Emits one monotonic PTS base. |
| `capture/OutputPipeline.kt` | One independent output: own EGL context/surface, own transform (orientation, fit/fill/crop), own `MediaCodec`, own drain thread, own `RtmpClient` + lifecycle. |
| `capture/OutputTransform.kt` | Pure Kotlin: profile → source crop/pan/tilt + destination rect + rotation, independently per output. Unit-testable with no Android. |
| `capture/EglCore.kt` | Small EGL helper: context creation, window-surface creation from an encoder `Surface`, `makeCurrent`, `swapBuffers`, teardown. (Extract/borrow from `SceneCompositorGL`'s existing EGL setup.) |
| `capture/AacFanout.kt` | One `AudioEncoder` → N clients, single PTS base, per-client failure isolation. |
| `capture/DualEncoderCapability.kt` | Android thin layer over `EncoderCapabilityProbe`: can the device open **both** target `MediaFormat`s at once? Explicit pass/fail answer for GO LIVE. |
| `app/src/test/.../capture/OutputTransformTest.kt` | Pure transform math: 2560×1440 landscape ↔ 1080×1920 portrait, crop/fill, aspect preservation. |
| `app/src/test/.../capture/DualOutputPlanTest.kt` | Plan → pipeline assignment; refusal semantics; shared-audio invariants; live-reconfig rules. |

### To modify

| File | Change |
|---|---|
| `capture/RtmpBroadcastService.kt` (3541 lines) | Choose engine: `DualOutputEngine` when the plan needs ≥2 distinct renditions; keep `MultiRtmpStream` for identical profiles. **Read** `EXTRA_OUTPUT_PLAN` (fixes F27) instead of only writing it. Wire per-output status/lifecycle to the existing primary/secondary telemetry slots. |
| `MainActivity.kt` | Emit a structured plan extra (not just `plan.describe()`); run `DualEncoderCapability` at GO LIVE and surface the real limitation on refusal; add per-destination editing UI (fixes F25) so the `Incompatible` path becomes reachable and users can genuinely configure portrait there and landscape here. |
| `destinations/LiveOutputPlan.kt` | Stop collapsing to a single `encoderProfile` *when* outputs differ; carry `List<Pair<label, DestinationProfile>>` through to the engine; keep the refuse-don't-merge rule for profiles that are genuinely unsupportable even dual. |
| `destinations/MultiOutputCompatibility.kt` | Keep `Compatible`/`Incompatible`; add a `DualCapable` classification for differing profiles that the engine **can** honour, and keep `Incompatible` for those it cannot (e.g. >1440p, unsupported codec). Update the refusal text: it currently asserts "this build encodes all destinations from one encoder", which becomes false. |
| `capture/VideoCapabilityGate.kt` | Add a dual-combination probe result alongside the single-combo map. |
| `capture/MultiRtmpStream.kt` | Retain unchanged as the shared-rendition path; no independence claim attached. |
| `overlay/LiveDashboardModel.kt` + `LiveDashboardView.kt` | Per-output health so the row can show two destinations truthfully (still one continuous row per the dashboard spec). |
| `docs/INDEPENDENT_DESTINATIONS_PLAN.md`, `CHANGELOG.md` | Status + limits update once Phase 2 lands. |

### Deliberately untouched

`app/build.gradle.kts` identity/signing, OAuth scopes and Google Cloud
config, existing permissions, `AndroidManifest.xml` service types (F3
already correct), YouTube Direct API/provisioning, `ChatBus`/`DirectStats`
data sources, app ID/package name.

---

## 6. Resource and performance risks

| Risk | Why it matters here | Mitigation |
|---|---|---|
| **Two simultaneous hardware AVC sessions** | Some SoCs/encoder IP expose one instance per codec or serialize sessions; the second `configure()` may fail or the first may degrade. | Explicit `DualEncoderCapability` check at GO LIVE from `EncoderCapabilityProbe` (F30); refuse with a named limitation rather than downgrade. Device gate D1. |
| **GPU fill-rate** | Two full 60 fps passes (≈3.7 MP + ≈2.1 MP per frame) vs one today; plus scaling/crop. | No readbacks/bitmaps (F4); let each pipeline scale in the GL blit (free vs a second pass); measure with device gate D2. |
| **Encoder instance memory** | Each `MediaCodec` surface-input session holds input buffers + surface + codec resources; two 60 fps 1440p/1080p sessions are the largest allocation in the app. | One capture (not two) halves the surface-graph cost versus Option B; teardown on motion/thermal signals; measure `dumpsys media.codec` on device. |
| **Thermal / throttle** | Sustained dual 60 fps on a phone in a game will throttle and can drop frames silently. | Report measured fps per output (the dashboard already has the slot); do not mask dropped frames; keep 30 fps as an *opt-in downgrade the user chooses*, never automatic. |
| **Battery** | Two encoders + two network stacks + two GL contexts. | Accept for live use; no claim of parity with single-output. |
| **Memory copies / PTS drift** | The classic dual-pipeline bug: two clock origins ⇒ A/V desync and RTMP timestamp jumps. | One PTS base from `SharedFrameSource`, one audio clock, `setPresentationTime` with the shared base; assert on device (D3). |
| **Thread count** | Frame producer + 2 drain threads + 2 RTMP writers + 1 audio drain. | Bounded, named threads; no per-frame allocation; no `Handler` per frame. |
| **Network contention** | Two RTMP uploads share one radio; portrait 1080p60 + 1440p60 may exceed the link. | Report per-output bitrate/health; fail one output without killing the other (already the pattern, F6/F10). |

---

## 7. Android and hardware limitations (stated plainly)

1. **One `MediaProjection` = one `createVirtualDisplay`** on API 34+
   (F18). Any design needing two captures is out.
2. **Changing the capture target mid-session** must use
   `VirtualDisplay#resize` + `setSurface` (F20) — never a second display, or
   the app crashes with `SecurityException`.
3. **A fresh consent token per capture session.** Reusing the consent
   `Intent` throws (F18). This affects reconnect flows: reconnecting an
   *output* must not re-request projection; reconnecting the *capture* does.
4. **`foregroundServiceType="mediaProjection"` + the matching permission**
   are mandatory and already present (F3). No manifest change needed —
   and none is permitted.
5. **Simultaneous hardware encoder instances are not guaranteed by any
   public Android API.** `MediaCodecInfo` can report per-codec
   capabilities, but concurrent-instance behaviour is vendor-dependent.
   There is no reliable pre-flight API for "can I open two at once"; the
   only proof is an attempt plus a device test.
6. **`areSizeAndRateSupported` is necessary, not sufficient.** It reports
   per-codec size/rate support, not aggregate throughput or
   concurrent-session limits.
7. **Orientation must be real pixels.** 1080×1920 comes from the profile
   (F28); a 1920×1080 stream with a rotated flag is a defect, and this
   document forbids it.
8. **Device-specific:** the S25 Ultra's SoC, encoder block count and
   thermal budget are **NOT VERIFIED** for dual 1440p60 + 1080p60. Until
   §8 passes, every report must say so.

---

## 8. Staged implementation and test plan

No stage may begin before the previous stage's evidence exists. Each stage
ends with: run audits → inspect diff → check regressions → commit only that
stage → report exact commit.

### Stage 0 — Kill the misleading seams (small, safe)

- Read `EXTRA_OUTPUT_PLAN` in `RtmpBroadcastService` (F27) or delete the
  dead extra; do not ship a plan that is written and ignored.
- Make the refusal text in `MultiOutputCompatibility` accurate for the
  current engine, and add a **visible** per-destination profile editor
  (F25) so the `Incompatible` path is reachable and the user can actually
  set portrait for RTMP.
- Tests: refusal reached from the UI; plan extra round-trips; no claim of
  independence in any string while only one encoder exists.
- **Gate:** CI green, no behaviour change to the working 1440p60 path.

### Stage 1 — Pure layer (no Android)

- `OutputTransform.kt` (profile → crop/rotation/destination rect),
  plan→pipeline assignment, shared-audio invariants, live-reconfig rules.
- Tests: landscape 2560×1440 and portrait 1080×1920 mapping; fit/fill/crop;
  a 90° rotation yields transposed dimensions; per-output independence of
  fps/bitrate; audio is shared and never duplicated.
- **Gate:** unit tests + CI.

### Stage 2 — Single-pipeline engine behind a flag (proves the plumbing)

- `EglCore` + `SharedFrameSource` + **one** `OutputPipeline`, taking over
  from `MultiRtmpStream` for a single destination. Behaviour must be
  indistinguishable from today's 1440p60 YouTube path.
- **Gate:** CI + emulator + **device**: PTS continuity, A/V sync, real
  portrait pixels, single-output regression.

### Stage 3 — Second pipeline, identical rendition

- Two pipelines, both 1440p60 landscape. Proves dual encoding works before
  dual transforms complicate the picture.
- **Gate:** device: both live simultaneously, `DualEncoderCapability`
  verdict recorded, dropped-frame rate per output.

### Stage 4 — Independent transforms (the actual goal)

- Portrait 1080×1920 on B while A stays 2560×1440 landscape; independent
  fps/bitrate.
- **Gate:** device acceptance A–F (§9).

### Stage 5 — Lifecycle matrix

- One output stops → the other keeps streaming; one reconnects → the other
  never drops; capture revoked → both stop cleanly and the consent flow is
  re-requested exactly once.

### Stage 6 — Dashboard + docs truth pass

- Per-output health in the single row; update
  `INDEPENDENT_DESTINATIONS_PLAN.md` and this document with measured
  numbers.

### Regression protection (every stage)

`python3 scripts/check_duplicate_imports.py` and
`python3 scripts/verify_release_readiness.py` locally; CI is the only
compiler. Structural tests must pin: exactly one `createVirtualDisplay`
per session; no second consent request in a dual session; no
bitmap/readback in the video path; each pipeline owns its own
`MediaFormat`; audio encoded once; one output's failure path never calls
the other's stop.

### Device acceptance (S25 Ultra) — required before any success claim

| Gate | Scenario | Pass condition |
|---|---|---|
| D1 | Both profiles concurrently | Both encoders open; `DualEncoderCapability` says supported and is right |
| D2 | 10-minute dual 1440p60 + 1080p60 | Measured fps and bitrate per output; no silent degradation |
| D3 | A/V sync | Lip-sync stable; no cumulative drift |
| D4 | Real portrait | 1080×1920 genuine pixels on the receiving platform, correct metadata |
| D5 | One stops | Other keeps streaming; failure reported only to the stopped output |
| D6 | One reconnects | Other never drops; reconnecting output resumes without a new consent prompt |
| D7 | Thermal | Throttle behaviour observed and reported, not masked |

**Current status of all of D1–D7: NOT VERIFIED.** No dual-encoder claim is
permitted until they pass on hardware.

---

## 9. Claim boundaries for this document

- **CODE VERIFIED:** F1–F17, F21–F32 (repository source and RootEncoder
  `2.8.1`).
- **EXTERNAL VERIFIED (documentation):** F18–F20 (Android developers
  MediaProjection guidance for API 34+).
- **UNIT TESTED (pre-existing):** `DestinationProfile`, codec/persistence,
  compatibility, plan, dashboard model/layout.
- **NOT VERIFIED:** any dual-pipeline behaviour; S25 Ultra capability;
  dual-encoder concurrency; measured GPU/thermal cost.
- **BLOCKED (by this review, deliberately):** independent differing-profile
  outputs at HEAD — refused by `LiveOutputPlan`/`MultiOutputCompatibility`
  and unimplemented in the engine.
- **PHYSICAL DEVICE VERIFIED:** nothing in this document. None of it is
  claimed to run.

> Standing verdict to carry forward: **the S25 Ultra is not claimed to run
> two simultaneous encoders.** That claim becomes available only after
> D1–D7 pass on the physical device.
