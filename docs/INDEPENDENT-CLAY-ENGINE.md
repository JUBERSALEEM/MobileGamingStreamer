# Clay rewrite — implementation candidate, not validated pixels

Reference: three supplied lavender Clay screens (stream, studio, diagnostics).

## Implemented

- Plain Kotlin ClayEngineSpec owns cushion geometry, lilac/periwinkle/blush
  subtones, rank-dependent drop/feather/bevel, action highlight limits and bounded
  pressure. Independent from GlassEngineSpec and NeuEngineSpec.
- ClayStudioMaterial replaces the old shader/shadow implementation. Opaque vertical
  multi-stop body, smooth elliptical cream crown, coloured lower bevel and single
  diffuse downward drop. Cached feathered geometry avoids hardware-dependent
  setShadowLayer and bevel bitmaps. No glass transmission or Neu paired extrusion.
- The material dispatcher selects one renderer, never stacked engine skins.
  StudioSurface is only a compatibility forwarding function now.
- ClaySurface supports explicit per-card subtones. Guided startup uses periwinkle,
  status uses lilac, scene cards use periwinkle for active and blush for others.
  Colour variants apply only to light Clay; the other materials and dark mode
  keep their palettes.
- Shared diagnostic rows use raised cream cushions for Clay, inset wells for Neu,
  their original treatment for Glass. Clay buttons use rounder 26dp corners.
- Settings menu icon wells are raised for Clay, recessed for Neu, and remain centred.
- Clay page backdrop has its own pale opaque wash, not the Glass colour field.

## Limits and outstanding review

This rewrites the shared Clay skin, not every screen's composition. The current
Stream page still presents guided startup/status; Scenes still uses collections
and editable scene lists. It does not implement the reference's five-tab demo,
fake OAuth, sample broadcasts, SFX or unmeasured audio gains. Native overlay Views
still have their separate adapter and require parity review. Exact reference card
placement, large font scale, contrast and actual Android pixels remain unverified.

No CI, Gradle, APK build, test execution, commit or push in this step under the
user hold. Recipe tests were added for later execution. New images are generated
illustrations prompted from the source, not Android screenshots, test results or
100% pixel-match guarantees. Do not commit the PNG previews.
