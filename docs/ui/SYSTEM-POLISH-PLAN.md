# System polish: execution plan and safety boundaries

## Findings / owners

- AppShell switches directly between route branches; one shared scroll state can
  leak position between pages. Scene home/editor have independent host ownership.
- StudioPopupMotion has a fixed entrance; shared buttons animate press but shared
  controls do not consistently provide Android haptic feedback.
- Glass paints both a broad edge-sample band and an inner contour; that inner
  contour can read as a second button nested inside the capsule.
- ClayMenuRow uses a small compact corner; Encoder selectors use small selected
  tile corners for non-Glass materials. About is text-heavy with no adaptive
  identity/build summary or the reference's clear grouped hierarchy.
- Wallpaper colours largely derive from the surface palette. Neutral, contrasting
  patterned choices are needed without silently replacing saved wallpaper keys.

## Consolidated execution

1. Add a single-owner, interruptible content entrance motion driven by route keys.
   Do not use AnimatedContent/Crossfade for resource-owning pages: those retain
   outgoing and incoming trees simultaneously. Keep header/nav stable and keep
   capture, SurfaceView and editor resource owners untouched. Respect Android's
   disabled-animation setting and Compose duration scaling; no repeating motion.
2. Add Android view haptic helpers. Trigger only on enabled user actions and real
   selection changes; no VIBRATE permission, ignore-setting flags, background
   vibration, per-frame or slider-drag buzzing. Keep actual callbacks authoritative.
3. Remove the Glass inner outline while retaining ambient edge magnification and
   one outer rim. Round shared menu rows and all Encoder choice tiles, preserve
   minimum48dp hit regions, wrapping and all validation/eligibility.
4. Upgrade About with actual build identity, adaptive summary tiles, approach rows,
   document shortcuts, developer attribution and a real Done/back callback. No
   invented build dates, output counts, device performance or privacy claims.
5. Add persisted Contour Silk / Prism Bloom wallpaper choices drawn from paths and
   gradients, independent neutral/complementary backdrops. Preserve existing saved
   enum names, matte/grid semantics and theme palette. Draw static patterns, not
   an animated background loop or new image assets.
6. Add regression/interaction/render tests for reduced motion, haptic no-op states,
   About legal navigation, route switching, rounded options and wallpaper decoding.
   Run local checks before one consolidated qualification. Preserve all existing
   capture/RTMP/audio/chat/native tests. Images stay in ignored output / CI artifacts.

## Performance / honesty

Graphics-layer alpha/translation only for short entrances; no cross-page bitmap
snapshots, frame delays, duplicate live composition, capture reconfiguration or
quality reduction. Patterns are static. This is bounded implementation design,
not proof of constant60/120FPS, lowGPU, physical-device smoothness or thermal
stability. Android emulator/native results and skips must be reported separately.
