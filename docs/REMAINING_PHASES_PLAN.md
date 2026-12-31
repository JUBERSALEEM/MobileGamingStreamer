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

## 6a. How to diagnose a CI failure in this environment

`gh run view --log` and artifact downloads are blocked here. The
workflow already solves this: the `Run unit tests` step deliberately
re-emits compiler and test errors as GitHub annotations. Read them with:

```
gh api repos/<owner>/<repo>/actions/runs/<run-id>/jobs --jq '.jobs[]|select(.name=="validate")|.id'
gh api repos/<owner>/<repo>/check-runs/<job-id>/annotations --jq '.[]|select(.annotation_level=="failure")|.message'
```

That is what found the vararg and `message()` errors in Phase 2 after
several rounds of purely visual code review had missed them. Use it
first next time rather than reasoning about the source blind.

## 7. Status log (updated per phase)

| Phase | Status | Commit | CI | Emulator |
|---|---|---|---|---|
| 2 | built, not wired | `25ab82e` | success `45464625494` | success `45464625799` |
| 3 | integrated | `acdfe88` | success `45468795830` | success `45468795702` |
| 4 | not started | — | — | — |
| 5 | not started | — | — | — |
| 6 | not started | — | — | — |

---

# Phase 2 report

**Labels: CODE VERIFIED · UNIT TESTED · CI VERIFIED · EMULATOR VERIFIED
· dual encoding on hardware NOT VERIFIED**

## What was implemented

Five new files, **no existing file's streaming behaviour changed**:

| File | Role |
|---|---|
| `capture/PipelineLifecycle.kt` | pure state machine; independence of two outputs is a testable fact |
| `capture/DualOutputPlan.kt` | chooses shared-encoder vs dual-pipeline from real profiles; refuses unsupportable requests |
| `capture/OutputPipeline.kt` | one `MediaCodec` + one `RtmpClient` per destination, own SPS/PPS |
| `capture/OutputGlProgram.kt` | draws the shared texture into one encoder surface with a UV crop + viewport |
| `capture/DualOutputEngine.kt` | owns the single texture/EGL context and drives N pipelines |
| `test/.../DualOutputPipelineTest.kt` | 24 tests over the contract |

### The architecture
One `MediaProjection` → one `VirtualDisplay` → one `SurfaceTexture` → one
EGL context. Each frame is drawn once per pipeline into that pipeline's
own encoder surface, with that pipeline's own `OutputTransform`
(UV crop + viewport), then presented with one shared timestamp. So a
2560×1440 landscape frame and a 1080×1920 portrait frame are genuinely
different images from one capture — **not** one encode fanned out.

Audio is encoded **once** and fanned to every transport. Two AAC
encoders would sample the mic twice and drift two clocks apart. This is
documented in the engine rather than hidden, and it does not weaken
video independence.

### Defects found and fixed during the phase
Each of these would have shipped a wrong or non-building product:
1. `kotlin.math.round` ties-to-even → fixed earlier in `084ad3e`; not reintroduced.
2. `eglConfig` was nullable but EGL surface/context calls require non-null.
3. `floatBufferOf(FloatArray)` called as varargs — 8 compile errors.
4. `Rejection.message()` existed only on subtypes, not the interface.
5. EGL config lacked `EGL_WINDOW_BIT`/`EGL_RECORDABLE_ANDROID`, so
   `eglCreateWindowSurface` on a codec surface would have failed at runtime.
6. GL objects were being created on the caller's thread with no context
   current — would have produced texture id 0. Now created on the render
   thread; a 1×1 pbuffer is best-effort and its absence is not fatal.
7. `updateTexImage` was called without waiting for a frame, so the render
   loop would have exited on its first pass. Now driven by a
   frame-available handshake with a bounded wait so teardown cannot hang.
8. `stopPipeline`/`release` destroyed EGL surfaces off the GL thread.
9. The picture was drawn into the destination rect but the clear covered
   only that rect, leaving stale bars; the flip on the V axis was missing.
10. `sameRendering` vs `sameOutput`: two destinations asking for the same
    size but different framing would have been reported as a "shared
    encoder", silently discarding one destination's framing. Framing and
    crop are now part of the comparison.

### Tests executed
24 unit tests, all passing in CI run `45464625494` (`Run unit tests` +
`Verify unit tests executed`, so the suite is proven non-empty). They cover:
engine-mode selection, per-destination real dimensions/orientation, both
assignment directions, refusal of same-layout/different-output, invalid
profile naming, the two-layout ceiling, one pipeline failing/stopping/
reconnecting while the other stays live, session ending only when
nothing is left, a late callback from a stopped pipeline not being
reported as a fault, unknown ids, and honest description text.

### What is NOT verified, and why
The engine is **deliberately not wired into the service**. It must own
the single `VirtualDisplay`, which RootEncoder's `ScreenSource` owns
today; only one may own capture. Switching that ownership is a
service-lifecycle change that cannot be validated without a device, and
the session plan does not yet carry per-destination endpoints (Phase 3
work). Leaving it unwired keeps single-destination streaming on the
proven path — the alternative was a half-switched path that could break
streaming for everyone.

Outstanding, all **NOT VERIFIED**:
- two hardware encoders opening and running simultaneously;
- that `eglCreateWindowSurface` succeeds on both codec surfaces;
- sustained fps, bitrate and thermal behaviour with two encoders;
- A/V sync across the shared audio and two transports;
- actual received resolution at each server (the only real proof of
  independent output).

Phase 3 (destination assignment + endpoints in the plan) is what makes
wiring possible; that is the next phase.


---

# Phase 3 report

**Labels: CODE VERIFIED · UNIT TESTED · CI VERIFIED · EMULATOR VERIFIED
· dual encoding on hardware NOT VERIFIED**

## What changed

| File | Change |
|---|---|
| `capture/DestinationRouting.kt` | **new** — binds destination → endpoint → route; decides shared vs independent |
| `destinations/DestinationPlanCodec.kt` | **new** — plan `v2`: endpoints + routes + framing per destination |
| `capture/DualOutputEngine.kt` | now takes the `MediaProjection` and creates the session's single `VirtualDisplay` |
| `capture/RtmpBroadcastService.kt` | `startDualIfPlanned()`, engine teardown, dual-aware stop latch / revocation / mic-mute |
| `MainActivity.kt` | emits plan `v2` beside `v1` from the same outputs and URL resolution |
| 2 test files | 32 new tests across routing and the codec |

## The one capture owner

`startDualIfPlanned()` returns **true only** when the engine has taken
capture and is delivering; it returns **false** for every other case so
the caller falls through to the untouched shared path. For a dual
session `display` (RootEncoder) stays null for the whole session, so the
two capture owners are structurally exclusive rather than merely
sequenced. The engine creates the single `VirtualDisplay`; `ScreenSource`
never runs.

## Independence is all-or-nothing, and that is deliberate

The two paths have different capture owners. Running one destination on
each would mean two owners of one capture session — exactly what must
never happen. So if the device cannot encode **every** distinct output,
the whole session uses the shared encoder and reports
`Degradation.CapabilityFallback`. Nothing is silently dropped, and
`sharedProfile` reports the resolution actually being sent rather than
the one each destination asked for.

## Defects found and fixed

1. `DestinationRouting` initially routed one destination INDEPENDENT and
   another SHARED when the device refused one size — incoherent, two
   capture owners. Now all-or-nothing.
2. The "too many independent outputs" refusal was **unreachable** (two
   orientations ⇒ at most two groups). Removed rather than left as dead
   code, with the reasoning recorded at the call site.
3. `EncoderCapabilityProbe` is an `object`, not a class — `EncoderCapabilityProbe()` would not compile.
4. The P2 stop latch treated a dual session as "no live session" and
   would have vetoed the **next** GO LIVE.
5. `onDestroy` did not release the engine, leaking a `VirtualDisplay`,
   encoders, EGL surfaces and sockets on a system kill.
6. My own comment in the projection callback contained the word
   `stopBroadcast`, which the source-scanning continuity guard matches
   literally.
7. `snapFps(45)` is 30, not 60 — my test asserted the wrong ladder.

## Secret handling

Plan `v2` carries stream keys, so it is the one payload here that must
never be logged: `Entry.describeSafe()` / `Decoded.describeSafe()` are
the only log-safe forms, and `BoundOutput.toString()` is overridden so an
accidental interpolation cannot print a URL. Tests assert that no
description contains `rtmp://` or a key fragment.

## Not verified

- two hardware encoders actually opening and running together;
- `eglCreateWindowSurface` succeeding on both codec surfaces;
- each server receiving its own resolution (the only real proof);
- sustained fps / thermal behaviour / A-V sync over long sessions.

Every one of these needs the physical device.

---

## Current transport workstream (2026-12-15) — Phase 02 RTMP hardening

This dated addendum is **separate from the historical Phase 2 dual-output-engine report above**; it does not revise that phase's device gates. Phase 03 has not been started. See [`PHASE02_RTMP_TRANSPORT_HARDENING.md`](PHASE02_RTMP_TRANSPORT_HARDENING.md) for exact changes, commands, results, and limitations.

**Local Phase 02 validation: PASS.** RTMP upstream-manifest verification, focused TLS/tunnel/policy JVM assertions, the 135-class capture contract suite (1,074 passed), audio DSP (55 passed), Python discovery (304 Python tests plus 805 nested Kotlin tests), duplicate-import scan, and whitespace check passed. No Android build, CI, physical device, external ingest endpoint, or receiver was used; those gates remain NOT VERIFIED.
