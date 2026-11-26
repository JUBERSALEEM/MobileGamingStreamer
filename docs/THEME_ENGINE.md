# Theme engine: Clay, Glass and Neumorphism

Status: source change on `arena/42b54d32-mobilegamingstreamer`. CI-compiled and
unit-tested on `c3ccd13`. Not device-verified and not visually verified. Report those results separately.

## Model

- `MgsMaterial { CLAY, GLASS, NEUMORPHISM }` (`MgsMaterialTokens.kt`) is carried on
  `MgsPalette.material`. Clay is the default, so existing installs keep the shipped look.
- `Modifier.clayMaterial(...)` (`ClayMaterial.kt`) dispatches on `palette.material`:
  - CLAY → `clayMaterialDrawn` (the original ProGlass drawing, unchanged).
  - GLASS → `glassMaterial` (`GlassMaterial.kt`).
  - NEUMORPHISM → `neumorphicMaterial` (`NeuMaterial.kt`).
- Every card, section and icon tile reaches `clayMaterial` through `clayRaisedModifier`,
  `clayInsetModifier`, `ClayButton`, `ClayOptionGroup`, `ClayNavDock`, `ClayIconBadge`
  and `ClayIconButton`. Icon glyphs use palette colours, so they follow the active theme.
- The root background (`AppShell.kt`) draws through `drawMgsRootBackground`, which
  depends on the material. Glass adds the ambient spots that glass surfaces blur.
- Persistence: `ThemePrefs.KEY_THEME_MATERIAL` (`theme_material_v1`). Missing or
  unknown values fall back to CLAY. Mode (`theme_mode_v1`) is unchanged.

## Glass

- Blur: `GraphicsLayer.renderEffect` with a `RenderEffect` blur on API 31+. The layer
  re-draws the root backdrop at the surface's window position, so the blur samples the
  same field the root shows, not the card's content. The blur is clipped to the shape.
- Below API 31: no blur. The surface is the translucent fill plus an edge rim.
- Limits:
  - Scrolling content behind a card is not blurred. Only the static ambient field is.
  - A surface inside a separate window (dialog, bottom sheet) samples that window's
    ambient field, not the main window's.
  - Compose `Modifier.blur` blurs only a node's own content, so it cannot frost what is
    behind a card. That is why the backdrop is re-drawn instead.
- Opacity values are in `GlassTokens` and pinned by `GlassContrastTest`. Light fills are
  0.66 (card), 0.78 (control), 0.84 (chip). Dark control is 0.76. Wells are 0.92. The
  light ambient spot is 0.12 and the dark spot is 0.22.

## Neumorphism

- One tone per base. The light shadow is up-left and the dark shadow is down-right,
  both drawn with framework `Paint.setShadowLayer` in `drawBehind`. One Compose
  `Modifier.shadow` gives one shadow, so it cannot produce this effect.
- Inset wells draw the same two shadows inside the shape, clipped to it, using an
  even-odd hole ring.
- Offsets and blur by rank are in `NeuTokens`. Neumorphism has no rim.

## Rules kept

- `ClayEngineStructureTest` forbids Compose `dropShadow`, `innerShadow` and
  `graphics.shadow.Shadow` in the clay sources, which now include `GlassMaterial.kt`,
  `NeuMaterial.kt` and `MgsMaterialTokens.kt`. Text is never inside a shadow or a blur.
- Layouts, the overlay pill and floating views are unchanged. Floating views are not
  re-themed.

## Not implemented

- A per-card or per-section override on top of the global style. Every surface follows
  the global choice. A per-surface override would need a confirmed design.
- The two `Color(0xFF101018)` backgrounds in `studio/canvas/SceneCanvas.kt` and
  `studio/live/LiveTransitionSection.kt` are video-preview surfaces and stay dark.

## Research sources (web, recorded at time of work)

- Stack Overflow 78740780: `RenderEffect` via `graphicsLayer` on API 31+; background
  must be transparent for blur.
- GitHub `shufajiaok/LiquidGlass`: backdrop redraw plus blur on API 31+; below 31 a
  translucent film with an edge light.
- GitHub `styropyr0/PrismalAGSL`: tiers by API level with a capability check.
- Haze docs (`chrisbanes.github.io/haze/latest/blur/`): `hazeSource`/`hazeEffect`,
  `RenderEffect` on API 31+, translucent scrim below. Considered; not added as a
  dependency in this change.
- Neumorphism references (Medium, Stack Overflow 68996525, Gist Andrew0000): two
  opposing shadows and an inset shadow for pressed states.
- Compose API (developer.android.com): `GraphicsLayer.record`, `drawLayer`,
  `rememberGraphicsLayer`, `GraphicsLayer.renderEffect` (ignored below API 31).

## Verification

- Contrast values were computed offline with the same WCAG formula before being pinned.
  Results: light glass minimum 4.52:1, dark glass minimum 4.59:1.
- CI on `c3ccd13` (commit that compiles): Development CI run 45894258152 success
  (unit tests and the unit-tests-executed check passed), Android Emulator Smoke Tests
  run 45894258150 success. The first push (`0bcde33`) failed to compile on a missing
  `positionInWindow` import; fixed in `c3ccd13`.
- Not verified: physical device, visual rendering of Glass or Neumorphism, and blur
  output on Android 12+. No screenshots were taken.
