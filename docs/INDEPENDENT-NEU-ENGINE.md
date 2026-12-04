# Independent Neu engine — unvalidated implementation candidate

Reference: the user's three pale lavender Neu captures (stream, studio, diagnostics).

- NeuEngineSpec is pure Kotlin with chip/control/card offsets 2/4/7dp, feathering
  at 2.2 times offset and independently scaled inset depth. Pressure is continuous;
  selected/inset surfaces hold full recessed depth. Nonfinite inputs are bounded.
- NeuMaterial no longer delegates to studioSurface. It has its own cached native
  geometry, paired white upper-left / palette-shadow lower-right feathered paths,
  flat opaque matching surface fill and directional inner strokes for carved wells.
- Shadows use cached layered silhouettes rather than setShadowLayer or bitmap
  bevels. This avoids depending on hardware blur support, but appearance/performance
  still requires Android rendering and physical-device review. 24 shadow silhouettes
  are cached per raised surface; this is not a measured performance claim.
- Ordinary surface-role fills match the page. Saturated action and semantic fills
  keep their palette roles. Neu backdrop already uses the same surface family.
- Shared key/value rows gain recessed wells in Neu only. Glass and Clay keep their
  own row treatment. Icon-well centering remains explicit.
- StudioSurface is now Clay-only; neither Glass nor Neu shares its cushion shader.

No screen content, scene model, auth, streaming, audio gains or telemetry is invented
by the engine. The actual dock remains Stream / Scenes / Audio / Settings. The
reference layout is design guidance, not evidence of implemented scene features.

No CI, Gradle, APK, screenshot capture or test execution for this candidate under the
user's hold. Recipe tests are added for later execution. Generated preview PNGs are
illustrations prompted after reading source; not renders or pixel-match guarantees.
