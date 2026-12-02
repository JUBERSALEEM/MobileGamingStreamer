> **Renewal candidate:** the active native draw path has been rebuilt from the
> supplied three-engine HTML specification. See [UI-STUDIO-RENEWAL.md](UI-STUDIO-RENEWAL.md)
> for current implementation and limits. The historical token/renderer description
> below documents the previous engine and is not proof of the new visuals.

# Theme engine: Clay, Glass and Neumorphism

Status: source change on `arena/42b54d32-mobilegamingstreamer`. Compiled and
unit-tested by Development CI and the emulator smoke run on `0ef5da7`. Not
device-verified and not visually verified. Report those separately.

## Structure (three layers)

1. **Primitives.** `MgsPalette` (colours), `GlassTokens`, `NeuTokens`
   (`MgsMaterialTokens.kt`): opacities, blur radius, shadow offsets and blur, and
   border alphas. These are the only numbers the drawing code uses.
2. **Semantic.** `MgsStyleEngine.recipe(palette)` (`MgsStyleEngine.kt`) turns the
   palette and tokens into `MgsRecipe`: accent, focus ring, hybrid border, glass
   sheen, glass selected tint. Components and materials read recipes, never
   palette fields directly.
3. **Material and state.** `Modifier.clayMaterial(...)` (`ClayMaterial.kt`)
   dispatches on `palette.material` to the clay, glass or neumorphic drawing code,
   then applies the shared focus ring. Each surface gets an `MgsSurfaceState`:
   - `pressed` (0..1, animated by the component),
   - `selected` (a neumorphic surface sits in its well; glass gets an accent rim),
   - `focused` (2dp accent ring, all styles).

Every card, section, icon tile, button, field, nav item, toggle row and menu row
reaches this path through `clayRaisedModifier` / `clayInsetModifier` or
`clayMaterial`. The root background draws through `drawMgsRootBackground`.

## Choice model

- Surface style: Clay (default, unchanged), Glass, Neumorphism. Set globally in
  Settings › Appearance and saved as `theme_material_v1`. The choice applies to
  every surface at once. Per-surface overrides are not part of this design.
- Mode: Dark, Light or System (`theme_mode_v1`), unchanged.
- Clay ignores `pressed` and `selected`, so the shipped look is unchanged. Its
  press behaviour stays as before.

## Glass

- Fully clear: the fill is 0 on every rank and on wells (`GlassTokens.fillAlpha`,
  `GlassTokens.WELL_ALPHA`). This follows the iOS Liquid Glass look that the user
  asked for. Decision recorded from the user's answer, not a default.
- Layers: backdrop blur (API 31+, `RenderEffect` on a `GraphicsLayer` that
  re-draws the root backdrop at the surface's window position), accent tint when
  selected, sheen and specular highlight, gradient rim, and an accent rim when
  selected. The fill layer is drawn only when a token sets it above 0.
- Below API 31 the blur is skipped, and no other frost is drawn: there is no fill
  and no film on any version. The sheen and the rim define the surface there.
  This was the user's choice over a thin film on API 29 and 30.
- Legibility without a fill: non-text inks are nudged (`GlassTokens.inked`,
  applied in `withMaterial(GLASS)`). Light moves 0.06 toward black, dark moves
  0.20 toward white. `text` is never nudged. Surfaces, spots and the primary and
  secondary base colours are unchanged.
- Light mode: sheen alpha 0.30, selected tint alpha 0.10.
- Dark mode: no sheen and no tint. A white layer at any strength over the dark
  fill lowers `primaryInk` below 4.5:1 (measured, see Verification), so dark glass
  relies on the rim and the fill.
- Pressed: the sheen is halved, and the rim gets brighter.
- Limits: the blur samples the static ambient field, not content that scrolls
  behind the card. A surface in a separate window samples that window's ambient.

## Neumorphism

- One tone per base. Outer shadows (light up-left, dark down-right) fade out as
  inner shadows fade in, with `depth` going from 0 to 1. Pressed cross-fades in
  step with the finger. Selected sits at depth 1.
- Hybrid border: 1dp, shade colour, for non-text contrast on the edge. Selected
  surfaces take a 1.5dp accent border.
- Two shadows need framework `Paint.setShadowLayer`; Compose `Modifier.shadow`
  cannot draw both.

## Rules kept

- `ClayEngineStructureTest` forbids Compose `dropShadow`, `innerShadow` and
  `graphics.shadow.Shadow` in the clay sources, including `GlassMaterial.kt`,
  `NeuMaterial.kt`, `MgsMaterialTokens.kt` and `MgsStyleEngine.kt`. Text is never
  inside a shadow or a blur.
- Layouts, the overlay pill and the floating views are unchanged. Floating views
  are not re-themed.

## Research basis

- Apple Liquid Glass (2025) refracts and reacts to light; glassmorphism (2020)
  blurs. Reduced transparency needs a solid fallback. Sources:
  liquidglassdesign.com "What Is Liquid Glass?"; designedforhumans.tech
  "Liquid Glass: smart or bad for accessibility".
- Haze 2.0 adds Glass styles (regular and clear), interaction-aware hover, focus and
  press, and performance modes. It is a pre-release dependency, so this change
  builds the engine in-house and does not add it. Source: chrisbanes.me "Haze 2.0".
- Neumorphism accessibility: low contrast fails WCAG on text and non-text elements.
  Fixes that were adopted: an accent cue on interactive elements, a visible focus
  ring (non-text 3:1), a hybrid border, and a pressed state that changes shadow
  direction. Sources: setproduct.com neumorphism guide; csstools.io neumorphism guide;
  digitalheroes.co.in neumorphism 2026.
- Token architecture: primitives feed semantic roles, which feed components, and
  themes change the semantic layer only. Sources: css-architecture.com "Token
  Fundamentals"; hackernoon.com "Semantic Design Tokens That Scale Across Platforms".
- Material 3 state layers and motion: the press and focus treatments follow state
  changes with short, fixed-length tweens (130 ms here). Source: whoavidwivedi/Fold
  PR #13 (M3 state layers, opacities 0.08 hover and 0.12 press and focus).

## Colour themes

- Settings › Appearance › Colour theme, saved as `theme_palette_v1`. Choices: ProGlass
  (default, follows Dark or Light), Tactical Slate, Soft Pastel, Neon Emerald,
  Sunset Coral and iOS Midnight. The five studio palettes are fixed and ignore the
  Dark or Light setting. Pastel is the only light one.
- Each studio theme is given six colours (surface, highlight, shadow, accent, text,
  muted). Everything else is derived in `StudioPalettes.kt` (`buildStudioPalette`).
  Status and info hues come from the ProGlass family for the theme's base, so their
  meaning stays the same.
- Each ink is blended toward the theme's text colour until it reaches 4.5:1 on every
  backdrop, including the soft status fills (`readableInk`). Text is never blended.
  Pinned by `StudioPaletteTest`.
- Surface style still applies on top: Clay, Glass (fully clear, see Glass above) or
  Neumorphism.
- Not part of this change: stage wallpapers, corner-radius presets, and the squish
  spring physics from the shared spec. Those need a separate decision.

## Hybrid Clay-Glass

- Surface style Hybrid (`theme_material_v1` = `HYBRID`). It draws the glass path with
  a 64% fill (`GlassTokens.HYBRID_FILL_ALPHA`), a blurred backdrop on API 31+,
  the glass edge, and the light-mode sheen.
- Inks are checked against the 64% composites over every ambient backdrop, including
  the spots (`hybridBackdrops`). Text is not nudged. Pinned by `HybridMaterialTest`.
- Offline check before the change: with the ProGlass palettes, the worst ink is 5.23:1
  in light and 4.85:1 in dark, with no ink blend needed.

## Appearance inspector

- Global settings in `MgsStyleSettings` (`MgsStyle.kt`), provided to the tree by
  `MgsTheme(style = ...)` through `LocalMgsStyle`. Stored under `theme_wallpaper_v1`,
  `theme_frost_blur_v1` and `theme_neu_extrude_v1`. Unreadable values fall back to the
  shipped look, then clamp.
- Frost blur sets the backdrop blur radius for glass and hybrid on API 31+. 0 turns the
  blur off; the surface stays clear with its sheen and rim.
- Neumorphic extrusion scales the raised shadow offset and blur only. The inset shadow
  keeps its shipped depth.
- Wallpapers: Ambient is the shipped spots; Aurora Mesh enlarges them; Soft Matte draws
  none; Tactical Grid draws a faint line grid over every surface style. Spots are blurred
  only by glass and hybrid.
- Not built: the design's 88 to 100% glass opacity (the fill stays 0%), liquid refraction
  (no render path), custom colour plates, and corner radius or clay bevel controls.
- Overlay: the overlay reads the same `mgs_preferences` keys as the app
  (`StreamDestinationPolicy.PREFS_NAME`), so the colour theme and surface follow the
  app. The overlay does not draw wallpapers, frost or extrusion. Not device verified.

## Overlay

- The floating bar, the live card and the chat overlay read the same colour theme and
  surface style as the app (`overlay/OverlayTheme.kt`). Before this change they used
  only the Dark or Light setting.
- Surface alpha over the game depends on the material (`overlaySurfaceAlpha`). Clay keeps
  its shipped alphas. Hybrid uses 64%. Glass uses 72%, because the overlay cannot blur
  the game behind it. Neumorphism uses 85%.
- The overlay reads the theme when it is built. A theme change takes effect the next time
  the overlay is shown.
- The chat overlay literals (purple-grey) are replaced with palette roles
  (`OverlayChatColors`).
- Not verified on a device. Readability over bright game frames needs a physical-device
  check, especially for Glass and Hybrid over light content.

## Verification

- Contrast, computed offline with the WCAG formula, then pinned by tests:
  - Clear glass (fill 0) with the ink nudge: an offline check, run before the change
    and not saved in the repo, gives a worst case of 4.61:1 in light (`warning`) and
    4.64:1 in dark (`primaryInk`) over every surface, spot and sheen case. Text needs
    no nudge: 9.71:1 light, 7.77:1 dark. `GlassContrastTest` pins this on the GLASS
    palette, and it is the enforced check.
  - Earlier fill-based measurements (fills 0.66 to 0.84) no longer apply to glass.
  - Dark glass with sheen or tint at any strength: `primaryInk` fell to 3.3 to 3.8:1.
    That is why dark sheen and tint are zero.
  - Focus ring (primary) against background: light 5.10:1, dark 6.55:1, against
    `surfaceDeep` light 3.87:1 (MgsStyleEngineTest checks 3:1 on all backdrops).
- CI on `0ef5da7`: Development CI run 45895971024 success (compile, unit tests,
  release build, and the unit-tests-executed check). Android Emulator Smoke Tests
  run 45895971057 success.
- CI notice: one DEX file holds 65,512 method references against the 65,536
  per-DEX limit. The build is split across four DEX files, so this is not a failure
  now, but further code growth should be watched.
- Not verified: physical device, visual appearance of Glass or Neumorphism, blur
  output on Android 12+, and reduced-transparency behaviour. No screenshots were
  taken in this change.

## Icon tints and the colour picker

- Icons use the palette's primary colour. On glass and hybrid surfaces it must reach 3:1 (WCAG 1.4.11, non-text graphics) on every ambient backdrop (`ambientBackdrops`) and every hybrid composite (`hybridBackdrops`). Pinned by `IconTintContrastTest`. The primary colour is not nudged, because it is also the ambient spot colour.
- The colour-theme picker shows `StudioPalette.label`. The choice is mapped back with `StudioPalette.fromLabel`, which falls back to ProGlass for an unknown label. Pinned by `StudioPickerTest`.
- Verification: the contrast values come from the calculation and the JVM tests. Nothing here is checked on a device.
