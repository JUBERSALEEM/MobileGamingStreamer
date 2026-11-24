# Independent Destinations + Single-Row Dashboard — Implementation Plan

Status: **implemented and CI-verified** at commit `c22c20a` (see §3-4).

This document records what the repository *actually* does today (verified by
reading source, not from prior reports) and the plan that follows from it.

---

## 1. Verified current architecture

### 1.1 One encoder, fanned out to many RTMP clients

`capture/MultiRtmpStream.kt` states its own contract in its header comment:

> "ONE capture session, ONE video encoder, ONE audio encoder, and TWO
> independent RTMP outputs fed the same encoded packets."

Confirmed in the implementation:

- `getVideoDataImp(videoBuffer, info)` sends **the same** `ByteBuffer` to
  `primaryClient.sendVideo`, `secondaryClient.sendVideo`, and every
  `extraClients` entry.
- `onVideoInfoImp(sps, pps, vps)` sends the same SPS/PPS/VPS to every client —
  i.e. every destination receives the *same* resolution and codec profile.
- `startStreamImp(endPoint)` reads `super.getVideoResolution()` **once** and
  pushes it to the primary client only.

Upstream confirmation — RootEncoder 2.8.1 `library/base/StreamBase.kt`:

```kotlin
private val videoEncoder by lazy { VideoEncoder(getVideoData) }
private val audioEncoder by lazy { AudioEncoder(getAacData) }
private val glInterface = GlStreamInterface(context)
```

`StreamBase.prepareVideo(width, height, bitrate, fps, ...)` sets
`glInterface.setEncoderSize(...)` and prepares **that one** `videoEncoder`.
There is no second stream encoder in this class.

**Consequence (decisive):** the application today cannot send two destinations
different resolutions, frame rates, bitrates or orientations. "Two RTMP
connections" is supported; "two independently encoded outputs" is not.

### 1.2 What *is* per-session configurable today

`capture/VideoCapabilityGate.kt` already contains:

```kotlin
internal fun profileDimensions(quality: String, portrait: Boolean): Pair<Int, Int>
```

which returns `1080p` → landscape `1920x1080` / portrait `1080x1920`,
`1440p` → `2560x1440` / `1440x2560`. So **a genuine portrait session at
1080x1920 is already reachable** when portrait is the session orientation —
this is not a stub.

`RtmpBroadcastService` reads `EXTRA_QUALITY`, `EXTRA_FPS`, `EXTRA_ORIENTATION`
(intent extras) and calls `prepareVideo(...)` once on the shared stream.

### 1.3 Destination configuration today

`StreamDestination.kt` models selection as a **single global** enum
(`NONE`/`YOUTUBE`/`MANUAL_RTMP`/`DUAL`) plus one global quality/fps/orientation
in `MainActivity` state (`quality`, `fps`, `orientation`).

`destinations/CustomDestinations.kt` carries *many* custom destinations
(id, name, serverUrl, vault key) — but they are **configuration records only**:
they carry no video/audio profile fields at all.

So Part B is genuinely absent, not merely awkward: there is no per-destination
video/audio profile anywhere in the model.

### 1.4 Data sources available for the dashboard (all genuine)

| Statistic | Source | Notes |
|---|---|---|
| Concurrent viewers | `direct/DirectStats.kt` → `liveStreamingDetails.concurrentViewers` | nullable; "counting…" when unpublished |
| Total views | `direct/DirectStats.kt` → `statistics.viewCount` | nullable |
| Message count | **none today** | `chat/ChatBus.kt` keeps a *bounded ring* (`takeLast(...)`), so message-list size is **not** a valid counter |
| Duration | **none today** | no confirmed-live timestamp is retained |
| LIVE | `directLiveConfirmed` / lifecycle `live` | authoritative, already correct |

---

## 2. What this plan will and will not claim

### Will implement

1. **`DestinationProfile`** — a real per-destination video/audio profile
   (orientation, resolution, fps, video bitrate/codec/encoder, audio
   codec/bitrate/sample rate/channels, scaling/crop), with stable destination
   ids, independent persistence, and migration from the legacy single global
   config.
2. **Per-destination validation** using the existing capability gate — invalid
   or unsupported profiles are rejected *before* streaming, per destination.
3. **Single-destination application** — when exactly one destination is
   selected, its profile genuinely drives the encoder, including real portrait
   (`1080x1920`) output.
4. **Explicit multi-destination compatibility gate** — when several
   destinations are selected with *different* video profiles, the session
   refuses to start with a specific diagnostic quoting the reason (one shared
   encoder). This is deliberately loud rather than silently sending everyone
   YouTube's profile. Matching profiles are allowed (today's behaviour).
5. **Single-row floating dashboard** per the reference: one horizontal pill,
   real values, honest unavailable states, no fabricated zeroes.
6. **Genuine message counter and confirmed-live duration** — new, correctly
   sourced, not derived from the bounded ring or the encoder start.

### Will NOT claim

- **Simultaneous 1440p60 landscape + 1080p60 portrait.** This requires two
  independent `VideoEncoder` instances plus two GL transforms. RootEncoder
  2.8.1 `StreamBase` owns exactly one of each, and the app's `MultiRtmpStream`
  reuses `getVideoDataImp` for every client. Implementing it means replacing
  the engine's encoder ownership — a high-risk change to the one component
  that is currently verified working on the S25 Ultra at 2K60. Per Part A
  ("do not replace a working component") and Part G ("do not sacrifice the
  existing verified YouTube 1440p60 functionality"), this is reported as a
  **BLOCKED** requirement with source evidence, and the safest phased path is
  proposed rather than a rushed engine rewrite.

---

## 3. What shipped (verified)

| Item | Status | Evidence |
|---|---|---|
| `DestinationProfile` + `DestinationProfileRules` | DONE | 15 unit tests (independence, dimensions, limits, validation) |
| Versioned persistence + legacy migration | DONE | 11 unit tests (round-trip, corrupt blobs, migration) |
| `MultiOutputCompatibility` + `LiveOutputPlan` | DONE | 17 unit tests (refusal names both destinations + field) |
| Encoder driven by the plan | DONE | `MainActivity` passes `plan.qualityIntent()/fpsIntent()/orientationIntent()`; structural pins |
| YouTube CDN declaration from the YouTube profile | DONE | `CdnProfile.of(it.quality, snapFps(it.fps))` |
| Single-row dashboard (model/metrics/view) | DONE | 20 unit tests (honest dashes, duration gating, sizing budget) |
| Genuine message counter | DONE | 7 unit tests (survives the 100-message ring cap) |
| Authoritative duration | DONE | `actualStartMs` from `actualStartTime`, latched |
| CI + emulator | GREEN | 25/25 steps; emulator boot/install/launch/instrumentation |

## 4. Known limitations (reported, not hidden)

1. **Simultaneous DIFFERENT outputs — BLOCKED by the engine.**
   `StreamBase` owns exactly one `VideoEncoder` and one `glInterface`;
   `MultiRtmpStream.getVideoDataImp` forwards the same encoded buffer
   to every client, and `onVideoInfoImp` sends every client the same
   SPS/PPS. Two destinations at the same profile work today (and still
   do); two *different* profiles cannot. The safest path is a separate
   phased project: a second `VideoEncoder` + GL transform inside a new
   engine subclass, gated behind capability checks and device
   verification, without touching the verified 2K60 primary path.
2. **Preview thumbnail — placeholder only.** `ScreenCaptureService`
   renders MediaProjection straight into the encoder's input Surface
   (`createVirtualDisplay(..., encoderSurface, ...)`); no bitmap is ever
   produced. A real thumbnail needs a second output surface plus a
   periodic pixel copy, which is exactly the "significant additional
   capture burden" the brief warns against. The pill shows an honest
   placeholder rather than a fake gaming image.
3. **Physical device acceptance (A–F) — DEVICE TEST REQUIRED.** Nothing
   in this environment has run on the S25 Ultra.

---

## 5. Phases

| Phase | Content | Risk |
|---|---|---|
| P1 | `DestinationProfile` + persistence + migration (pure Kotlin) | low |
| P2 | Capability validation + multi-destination compatibility gate | low |
| P3 | Apply single-destination profile to the encoder; wire the gate into GO LIVE | medium |
| P4 | Metric sources: message counter, confirmed-live duration | low |
| P5 | Single-row floating dashboard | medium (UI only) |
| P6 | Tests + CI + device checklist | — |

Each phase is independently reviewable and leaves the app buildable.
