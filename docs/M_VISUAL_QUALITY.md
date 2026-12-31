# Phase M — Visual Quality Enhancement (Enhanced SDR)

Date: 2026-11-23. Status: IMPLEMENTED — NOT device-verified. This
document is the M2–M6 evidence record: pipeline audit, placement
decision, shader spec, color audit, comparison methodology, and
measurement plan. M7 acceptance stays open until the S25 gates pass.

## M1 — Preserved technical controls (audit, no changes)

| Control | Implementation | Touched |
|---|---|---|
| Resolution / FPS / orientation selection | `VideoProfileSelector`, `VideoCapabilityGate` | No |
| Bitrate policy + clamps | `BitratePolicy` (service is clamp authority) | No |
| I-frame interval 1–4s | `EncoderConfig`, workspace selector | No |
| Capability probe + pre-flight gating | `EncoderCapabilityProbe` | No |
| Hardware AVC + fallback ladder | Service prepare loop, `VideoSourceFallbackPolicy` | No |
| Health telemetry + diagnostics | `StreamHealthMonitor`, `StreamTelemetry`, `StreamSessionDiagnostics` | Additive consts only |
| Surface recovery (advisory) | `SurfaceRecoveryPolicy` | No |
| 720p/1080p/1440p profiles | Profile table + ladder | No |

Defaults unchanged. Standard SDR mode installs no extra grade filter; output
crispness comes from the single-pass `PixelClarity` compositor kernel.

## M2 — Pipeline audit and placement decision

Actual frame path (audited):

```
MediaProjection
  → ScreenSource (fallback) ──────────────────────────────┐
  → SceneSource → SceneCompositorGL (own EGL context:      │
      screen passthrough + scene overlay quads) ───────────┤
      → library SurfaceTexture                             │
        → RootEncoder GL chain (MainRender + filter chain) │
          → MediaCodec H.264 → RtmpClient → RTMP           ▼
```

Enhancement point: **position 0 of the RootEncoder filter chain**
(`GlInterface.setFilter`), via one custom `BaseFilterRender`
subclass (`capture/EnhancedSdrFilterRender`). One fullscreen GPU
pass; no CPU image processing anywhere in the real-time path; no
capture-architecture change; MediaProjection permission and
lifecycle untouched; runtime-togglable without re-consent.

Documented trade-off: the chain runs AFTER the compositor output,
so the grade sees the composited frame (game + overlays) rather
than the game image alone. Grading inside `SceneCompositorGL`
would split the ScreenSource fallback path (no enhancement there)
and touch the latch-rendezvous compositor. Mitigation: the grade
is curve-only plus small-radius, halo-clamped luminance
sharpness; flat UI colors and text barely move. Overlay/text
readability is an explicit M5/M7 device gate — if it fails there,
the placement gets revisited with device evidence.

Single application is structural: at most one filter instance is
ever installed (`VisualQualityPolicy.usesFilter`), and mode
switches replace — never stack — that one filter.

### Shader spec (GLSL ES 1.00, one pass)

Stages, in order: brightness lift → pivot-0.5 contrast →
saturation + vibrance (BT.709 luma `0.2126/0.7152/0.0722`;
vibrance weights dull pixels only) → per-channel gamma power →
4-tap luminance unsharp (`±0.08` halo clamp) → final clamp.
Neutral settings are a pixel no-op (modulo float precision).
Alpha out is 1.0. RenderMode ALL: preview shows the grade
(WYSIWYG for the M5 screenshot comparisons).

### Noise reduction verdict (M2 item 8)

NOT implemented. A 3x3 neighborhood cannot do meaningful NR, and
a real (bilateral/temporal) NR pass risks detail loss and GPU
cost with no device evidence either way. Revisit only if M5
comparisons show noise the grade cannot fix.

## M3 — Modes, ranges, persistence

| Mode | Behavior |
|---|---|
| Standard SDR | No filter. Default. Backward compatible. |
| Enhanced SDR | Fixed grade: brightness +0.02, contrast 1.07, saturation 1.08, vibrance 0.25, gamma 1.00, sharpness 0.25. |
| Custom | Same pass, user sliders (neutral until touched). |

Custom ranges (safe, clamped service-side too): brightness
±0.15, contrast 0.80–1.30, saturation 0–1.80, vibrance 0–1,
gamma 0.80–1.25, sharpness 0–1. Reset-to-defaults button
included. Mode + custom persist in `mgs_preferences`
(`visual_quality_mode`, `visual_quality_custom`); corrupt
values fall back to Standard/neutral. UI uses plain words —
no shader parameters exposed. Mode switches apply live to a
running stream; pre-start switches apply at prepare.

## M4 — Color audit and SDR/HDR verdict

| Stage | Finding |
|---|---|
| Input | MediaProjection screen frames: SDR (sRGB-ish working space). |
| Grade | Curves inside the working space; NO color-space conversion claimed or performed. |
| Encoder | 8-bit H.264 (MediaCodec default aspects; players assume BT.709 for HD). |
| Container/transport | FLV/RTMP AVC path: SDR-only in practice. |
| Destinations | YouTube ingest + generic RTMP: accept SDR; HDR ingest needs a different pipeline. |

HDR verdict: NO-GO stands (extends the M5 no-go). Genuine HDR
needs an HDR source (not available from MediaProjection SDR
frames), 10-bit/PQ or HLG encoder support, and an HDR ingest
path — none present or testable. Enhanced SDR is advertised
only as Enhanced SDR, never as HDR (pinned: no `HDR` string in
any Kotlin source). Do not implement HDR without the full
source→encoder→destination chain proven on device.

## M5 — Comparison methodology (device gate)

1. Fix the fixture: one game, one level/segment, static camera
   moment; identical profile (1080p30), bitrate, I-frame, scene.
2. Capture A: Stream page preview screenshots per mode
   (Standard / Enhanced / Custom-touched) — the preview shows
   the graded frame.
3. Capture B: three short unlisted streams (same fixture,
   back-to-back), then compare the recorded VODs.
4. Score each pair on: color accuracy, contrast, shadow
   detail, highlight detail, sharpness, text clarity, UI
   readability, compression artifacts, frame consistency.
5. Ship the screenshots/frame pairs as M7 evidence. No claim
   of "better" without them.

## M6 — Performance plan and fallback

Measure on the S25 (30-min runs per mode): GPU load (Gapid /
Perfetto), CPU (Studio profiler), memory (Android Studio +
`dumpsys meminfo`), frame time + dropped frames (fps listener,
per-sender drop counters), battery (%/30 min, Battery
Historian), skin temperature, A/V sync (clap/shot alignment in
the VOD). Enhanced must not destabilize the stream.

Fallback (implemented): any GL failure clears the chain back
to Standard, records `visual_quality_fallback` with the
reason, and the SELECTED mode is left untouched and honestly
reported — quality is never silently reduced and the mode is
never silently changed. If a device cannot sustain the pass
(M6 data), Standard remains one tap away, live, without
re-consent.

## M7 — Acceptance status

| Criterion | Status |
|---|---|
| Standard SDR functional (legacy path) | Code done; device gate open |
| Enhanced shows a demonstrable difference | M5 comparisons pending (device) |
| Custom controls work and persist | Code done (harness-pinned); device gate open |
| Correct color output | Shader audited; VOD verification pending |
| Overlays remain readable | Device gate open |
| No new drops / A/V issues | M6 measurements pending (device) |
| Profiles keep working | Ladder untouched; matrix gate open |
| Physical-device verification documented | OPEN — required |

## N-cycle validation (no redesign)

The N multistream implementation did not redesign Enhanced SDR:

- `git diff c737124..abf9800` touches no visual/filter/render
  sources: no changes to the Enhanced SDR filter, visual-quality
  policy/settings, encoder-config path, GLSL, or Standard legacy
  wiring. Standard remains the no-filter legacy path.
- `VisualQualityTest` still passes in the 1332/0 harness: mode
  mapping, neutral behavior, clamping, persistence, and mode
  parsing remain pinned.
- `PhaseMStructureTest.sdrStaysTheOnlyAdvertisedMode` still passes:
  no `HDR` string occurs in shipped Kotlin sources, resources, or
  the manifest. HDR remains NO-GO; Enhanced SDR is not HDR.
- The visual service/UI seams remain present
  (`applyVisualQuality`, `EnhancedSdrFilterRender`), and N only
  added neighboring session/dashboard state around them.

This validates preservation and policy, not visual quality. M14
remains open: only device comparison and documented S25 acceptance
can prove Standard function, Enhanced difference, color
correctness, overlay readability, and performance.
