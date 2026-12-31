# Graphite and blue–cyan–indigo theme

## Default and compatibility

When no palette preference is present, a fresh install resolves to the existing `MATTE_BLACK` enum key; its appearance is now a cool graphite family instead of neutral grey actions. `MgsTheme` and `AppShell` also use that family when called without an explicit palette. Previously saved palette keys remain valid, including the selectable `DEFAULT` Lavender Clay family. Light mode remains light and uses cool slate surfaces rather than forcing dark mode.

The dark root stays near-black (`#060608`) with graphite cards (`#171D27`), a blue action start (`#2563EB`), and an indigo action end (`#5143B9`). Cyan is an information accent (`#46C8D8` dark, `#095A74` light). White action ink is contrast-checked against both ends and the configured gradient. Live/success, warning, and danger roles continue to come from the existing semantic palette; their streaming meaning and behavior are unchanged.

## Shared gradient behavior

`MgsGradient` remains the single direction selector. Its balanced stops keep the first and second tones across 42% of the length each, with a short symmetric 16% transition. The blue-to-indigo action gradient is shared by Clay, Glass, Neumorphism, and settings actions, with `safePrimaryGradientEnd()` enforcing WCAG AA for the button label. The root backdrop follows the same user-selected direction using its own background-safe endpoints, while its ambient field uses electric blue, cyan, and indigo. Glass and ambient opacity is lower than the previous pink/orange/purple treatment. User-selectable wallpapers and directions remain available.

Glass samples only the app-owned static backdrop for its optical field. It does not capture or blur game pixels. The native game overlay stays compact and translucent: overlay drawing/lifecycle code is unchanged, and this palette pass does not touch capture, encoder, RTMP, or streaming policy.

## Regression coverage and evidence status

- `StudioPaletteTest` exercises every palette's ink/backdrop contrast in dark mode, both-mode graphite contrast, live/success semantic colors, and action-gradient labels across materials.
- `GlassContrastTest` also checks the graphite family in light and dark modes.
- Production Compose fixture tests cover the graphite Stream page, Scene Studio page, and light Appearance page, in addition to the existing palette/material fixtures.
- Verify-only Actions run `50511307984` on `6bf7f9f` passed production/instrumentation compilation, all Gradle JVM/module tests, the production Compose screenshot-render step, and Android lint. Its screenshot artifact is a Robolectric fixture set, not a running-device capture. S25 Ultra qualification remains a separate gate.
