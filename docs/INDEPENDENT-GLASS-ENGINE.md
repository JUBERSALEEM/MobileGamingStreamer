# Independent glass engine — implementation candidate

- `GlassEngineSpec.kt` is plain Kotlin, without Android/Compose imports. It owns
  the optical recipe: pink/cyan/violet colour constants, 1.2dp rim, 2dp selected
  rim, pressure-scaled sheen, 14% light / 28% dark ordinary surface tint,
  94% primary-action fill and explicit Hybrid/inset variants.
- `GlassMaterial.kt` is the Android Compose adapter. It composites the app's
  ambient field, optional API31+ blur, tint, colour transmission, highlights,
  then rim, below sharp content. API fallbacks keep the ambient field without blur.
- Material routing no longer stacks `studioSurface` on Glass or Hybrid.
  `StudioSurface.kt` now contains only Clay/Neu optics; its dead Glass code was
  removed. The three materials cannot accidentally share the curved crown there.
- No arbitrary behind-card content or gameplay capture is read. This is not
  Apple's proprietary material or physically accurate optical refraction.
- Platform-independent recipes are reusable design rules, NOT an iOS/web renderer.
  Only the existing Android adapter is implemented here.
- Existing app layouts and real startup/auth/telemetry actions are unchanged.
  An illustration generated after reading this code must show the current app's
  four-entry dock and guided-startup/status card hierarchy, not imply a reference
  page-layout rewrite that has not happened.

Status: uncommitted implementation candidate. Recipe tests added but not run;
no CI, Gradle, screenshot rendering or APK build per the user's current hold.
Legacy GlassTokens still supply ink transforms/compatibility contracts; their old
zero-fill description no longer defines the renderer's new fill recipe. Contrast,
small-window ambient sampling and physical rendering require later validation.
