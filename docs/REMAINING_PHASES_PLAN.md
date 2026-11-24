# Remaining Phases (2–6) — Execution Plan and Status

Date opened: 2026-11-24
Branch: `arena/6bf9f13d-mobilegamingstreamer`
Baseline at plan time: `084ad3e` (Stage 0 + Stage 1 complete, CI + emulator green)

This document is the cumulative status record. It is updated as each
phase lands, so a later session can resume without re-deriving context.

---

## 0. Verified starting state (checked, not assumed)

| Item | Evidence |
|---|---|
| Branch | `arena/6bf9f13d-mobilegamingstreamer` |
| HEAD | `084ad3e` — **identical to `origin/...`** (verified with `git ls-remote` before touching anything) |
| Working tree | clean |
| Commits | `8f5dad4` (transform core), `aa0bcff` (per-destination profiles + consumed plan), `de11704`, `098fa8d`, `084ad3e` (fixes) — all present in `git log`, not just reported |
| `OutputTransform.edgeRound` | `floor(value + 0.5)` (half-up) — the `084ad3e` fix is really in the source |
| Service consumes plan | `LiveOutputPlanCodec.decode(...)` at `RtmpBroadcastService.kt:1769` |
| Activity encodes plan | `LiveOutputPlanCodec.encode(plan)` at `MainActivity.kt:682` |
| Editor persists profiles | `DestinationProfileCodec.put(...)` / `.encode(profiles)` in `MainActivity.kt` |

Nothing was reset, discarded or force-pushed. The checkout genuinely
contains the previous work.

## 1. Feasibility re-check for Phase 2 (the decision that gates everything)

| Claim | Evidence in this repo / library at tag 2.8.1 |
|---|---|
| One `createVirtualDisplay` per `MediaProjection` on API 34+ | Android documented contract; app already obeys it (`ScreenSource` XOR `SceneSource`) |
| The broadcast transport can be driven with externally-encoded frames | `MultiRtmpStream` already calls `RtmpClient.sendVideo/sendAudio/setVideoInfo` directly (`MultiRtmpStream.kt:249–296`) |
| A hardware surface-input H.264 encoder already exists here | `capture/H264SurfaceEncoder.kt` (diagnostic; encodes and discards) |
| Capability probing already exists | `EncoderCapabilityProbe.listSurfaceAvcEncoders()` / `isComboSupported()` |
| Multiple EGL window surfaces can share one context (so one shared texture can be drawn to N encoder surfaces with *different* transforms) | RootEncoder `GlStreamInterface` does exactly this for encoder + record + preview surfaces, and `SurfaceManager.eglSetup(surface, sharedContext)` shares the context |
| A pure transform already exists to drive those different transforms | `capture/OutputTransform.kt` (Phase 1/Stage 1) |

**Conclusion: Phase 2 is implementable.** The one thing that cannot be
established without hardware is whether two simultaneous hardware
encoders can be sustained on the S25 Ultra. That stays **NOT VERIFIED**.

---

## 2. Phase 2 — genuine independent dual-output pipelines

### Design

```
MediaProjection (ONE consent, ONE session)
    └── VirtualDisplay ──► SurfaceTexture (owned by SharedFrameSource)
                                │  one EGL context, one shared texture
                                ▼
                       DualOutputEngine.renderLoop()
                                │  for each pipeline:
                                │    makeCurrent(pipeline.eglSurface)
                                │    draw shared texture with THAT pipeline's
                                │    OutputTransform (crop UV + viewport)
                                │    setPresentationTime(sharedPts)
                                │    swapBuffers()
                                ▼
              ┌─────────────────┴──────────────────┐
        OutputPipeline A                   OutputPipeline B
        own MediaCodec 2560x1440           own MediaCodec 1080x1920
        own drain thread                   own drain thread
        own RtmpClient                     own RtmpClient
```

Audio: encode **once**, fan the AAC access units and `AudioSpecificConfig`
out to both clients with one shared PTS base.

### What is genuinely testable here without hardware
- pipeline lifecycle state machine (start/stop/reconnect/fail independently),
- one destination failing must not stop the other,
- per-destination dimensions/orientation from the profile,
- capability gating (refuse, never silently downgrade),
- the decision of when the dual engine is used versus the proven
  `MultiRtmpStream` path (identical profiles keep the old path).

### What is NOT verifiable without a device
- that two hardware encoders open simultaneously,
- measured fps/bitrate/thermal behaviour when they do,
- A/V sync across two encoders,
- whether real GL composition into two surfaces holds frame rate.

### Acceptance criteria mapping
| Requirement | How it is met |
|---|---|
| No second MediaProjection | one projection; `DualOutputEngine` never calls `createVirtualDisplay` |
| Independent encoders/transports | one `MediaCodec` + one `RtmpClient` per pipeline |
| Own dimensions/orientation | from `DestinationProfile.dimensions()` per pipeline |
| Independent failure | per-pipeline `RtmpClient` + isolated failure handling |
| Preserve single-destination path | single/identical-profile sessions keep `MultiRtmpStream` |

---

## 3. Phase 3 — destination assignment and compatibility

Model: a **LayoutPattern** (`LANDSCAPE`, `PORTRAIT`) that each enabled
destination is assigned to, in either direction (YouTube→Landscape /
RTMP→Portrait, or the reverse). The assigned pattern's profile is what
the pipeline is prepared with, and the runtime plan is built from it.
Compatibility validation before GO LIVE; the UI shows exactly what the
engine will do.

## 4. Phase 4 — Settings, platform management, floating dashboard

- Settings becomes the home of platform connection and enablement, with
  three separate concepts kept distinct: *connected*, *enabled as a
  destination*, *selected for this stream*.
- Facebook/Twitch appear as **Coming soon** with disabled toggles.
- Landscape/Portrait assignment UI.
- Floating pill: real app icon, reliable expand/collapse, free dragging
  anywhere with saved position, safe boundaries, rotation handling.

## 5. Phase 5 — regression and reliability

Regression tests for every new behaviour, existing streaming paths,
persistence/migration, pipeline lifecycle and failure handling,
dashboard state/position logic, platform connection/enablement states.
Full CI + emulator.

## 6. Phase 6 — physical-device acceptance

Produce the complete S25 Ultra checklist. Nothing there may be marked
passed without real device evidence; I cannot run a device, so every item
stays **NOT VERIFIED** with its exact evidence requirement.

---

## 7. Status log (updated per phase)

| Phase | Status | Commit | CI | Emulator |
|---|---|---|---|---|
| 2 | in progress | — | — | — |
| 3 | not started | — | — | — |
| 4 | not started | — | — | — |
| 5 | not started | — | — | — |
| 6 | not started | — | — | — |
