# All-Rung Broadcast Clarity Optimization (720p / 1080p / 2K)

## User request
"Enhance clarity with clear quality broadcasting implemented for all 720p, 1080p, 2K"
plus reduction of intermittent 1–2 s video freezes, without regressing the
thermal, orientation and portrait-flashing work.

## Diagnosis
Static audit showed the app already renders at the physical display resolution
(`WindowManager.defaultDisplay.getRealMetrics`), uses `GL_LINEAR` texture
filtering and conditional `highp` fragment shaders, and supports 2560×1440
("2K") output. The visible quality ceiling was therefore **bitrate starvation**,
not resolution:

- `DestinationProfileRules.defaultVideoKbps` was 25–33 % below
  `BitratePolicy.defaultBitrate` on every rung, so dual-output/plan/startup
  paths started at 3.5/5.25 Mbps (720p), 6/9 Mbps (1080p) and 12/18 Mbps (2K).
- `BitratePolicy.GLOBAL_MAX_BPS` was 18 Mbps, silently clamping any higher
  user-selected target even though `DestinationProfileRules.MAX_VIDEO_KBPS`
  allows 25 Mbps.
- A 2-second default I-frame interval and a 2-second `KeyframeCadence` target
  meant transport/backlog recovery could wait up to ~2 s for the next IDR — the
  exact duration of the reported brief freezes — and fast-motion P-frame drift
  accumulated for two seconds at every rung.
- `VideoBacklogPolicy` jumped straight from "send everything" to "withhold all
  video and force an IDR", turning a brief socket queue buildup into a visible
  stall.

## Applied changes
### 1. Clarity-first bitrate table on all three rungs (min / default / max Mbps)

| Rung | Before (BitratePolicy) | Before (ProfileRules default) | After (both agree) |
| --- | --- | --- | --- |
| 720p30 | 2 / 4 / 6 | 3.5 | 2 / **6** / **10** |
| 720p60 | 3 / 6 / 9 | 5.25 | 3 / **9** / **14** |
| 1080p30 | 4 / 8 / 12 | 6 | 4 / **10** / **18** |
| 1080p60 | 6 / 12 / 16 | 9 | 6 / **16** / **22** |
| 1440p30 | 10 / 14 / 16 | 12 | 10 / **18** / **22** |
| 1440p60 | 10 / 18 / 18 | 18 | 12 / **22** / **25** |

- `BitratePolicy.GLOBAL_MAX_BPS` raised 18 → 25 Mbps to match
  `DestinationProfileRules.MAX_VIDEO_KBPS`; presets now include 10, 22 and 25.
- **Minimum floors are deliberately unchanged** so low-uplink adaptive budgets
  and conservative startup estimates still fit; only defaults and ceilings rose.
- `DestinationProfileRules.defaultVideoKbps` now equals
  `BitratePolicy.defaultBitrate(kbps)` on every rung, so dual-output, plan
  codec, startup and classic selector paths agree on one target.
- `H264SurfaceEncoder` fallback rate raised 5/8 → 8/12 Mbps.
- `VisualQualityPolicy.ENHANCED` grade sharpened slightly (contrast 1.07 → 1.10,
  saturation 1.08 → 1.10, vibrance .25 → .28, sharpness .25 → .35); STANDARD
  remains neutral and ENHANCED is selectable for all rungs.
- `SustainableAbrPolicy` still caps at `min(requested, range.max, GLOBAL_MAX)`
  and only steps down under measured socket pressure, so weaker uplinks remain
  protected.

### 2. Shorter GOP and gentler backlog shedding (all rungs)
- `EncoderConfig.DEFAULT_IFRAME_SECONDS`: 2 → **1 s**;
  `KeyframeCadence.TARGET_US`: 2 s → **1 s** (`WARNING_GAP_US` stays 4 s).
  Reconnect/backlog recovery now needs at most ~1 s of IDR wait instead of 2 s,
  and motion clarity improves from more frequent reference frames.
- `VideoBacklogPolicy` adds a soft high-water mark (75 % of the hard mark):
  when a queue starts building, 1 in 4 video frames is shed without forcing an
  IDR or touching audio; full withholding + keyframe resync is reserved for the
  hard mark. This trades a barely perceptible frame rate dip for avoiding a
  1–2 s hard video freeze.

## Verification
- Local Python wiring suite: 466 collected, 457 pass; the same 9 JVM-harness
  modules that require a local JDK/Kotlin compiler are skipped here as in the
  baseline (no local JVM/SDK/emulator in this sandbox).
- Static consistency simulation verified the Kotlin tables against updated JVM
  test expectations (bitrate defaults, clamp/preset/guidance/step-down, upload
  demands, admission budgets, 1 s cadence).
- **CI / release verification: NOT RUN** — the user explicitly asked not to run
  CI until requested. Previous green baseline for the thermal work remains
  `c202bbd` (CI `51883761351`, release `51884739528`).
- Physical-device clarity and freeze qualification remains **pending**: actual
  perceptual "2K" sharpness and receiver-side stall elimination depend on the
  device's MediaCodec behavior, uplink and destination ingest, which cannot be
  confirmed statically.

## Pixel-crispness pass (follow-up: "looks blurry even after bitrate boost")
Further audit found the real pixel-path cause of softness, independent of bitrate:

- `OutputGlProgram` (independent dual-output draw) was a single `texture2D`
  bilinear fetch with **no sharpening**, and `RtmpBroadcastService` blocks the
  optional visual-quality filter for independent outputs.
- `DirectSceneGlRenderer` also sampled the capture OES texture with plain
  `GL_LINEAR`. Because Android's MediaProjection VirtualDisplay mirrors the
  phone's physical panel (often 1080p-class), drawing that capture into a
  2560×1440 canvas is a **bilinear upscale** — inherently soft 2K regardless of
  22 Mbps encoding.
- Classic single-display mode defaulted to `VisualQualityMode.STANDARD` (no
  filter), so it had no crispness either.

### Fix (bitrate ceiling unchanged at 25 Mbps)
- Added pure kernel `PixelClarity` (`UNSHARP_STRENGTH = 0.45`,
  `RADIUS_OUTPUT_PX = 1.5`, `LUMA_DELTA_CLAMP = 0.06`) with JVM unit tests.
- `OutputGlProgram.fragmentShader`: halo-clamped BT.709 luma unsharp mask on
  the **output pixel grid** (`texelStep(destWidth/destHeight)`), applied to
  every independent 720p/1080p/2K output.
- `DirectSceneGlRenderer`: same unsharp pass, **OES screen draws only**, skipped
  for blurred backgrounds; overlays, media and transitions stay unchanged.
- `RtmpBroadcastService.applyVisualQuality`: installs the single
  `EnhancedSdrFilterRender` with a `PixelClarity.sharpnessFloor(0.45)` even in
  STANDARD mode; ENHANCED/CUSTOM grades above the floor are preserved.
- Static wiring guards: `scripts/test_pixel_clarity_wiring.py` (5 tests).

Perceptual improvement still requires device confirmation (panel resolution,
game render resolution, destination re-encode), but the app-side bilinear
softness and filter gap are now closed at every rung.
