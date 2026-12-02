# Glass reference plate rewrite — working-tree candidate

## What changed
- Default Glass has an independent light/dark role palette: readable plum light
  ink, pale lilac neutral roles, pink/cyan/violet colour fields. Other saved colour
  families and display-mode preferences are not reset. Clay/Neu palettes unchanged.
- Glass plates have explicit card/control/chip tint strengths (30/22/14% in light
  mode), plus a white neutral wash rather than a grey opaque slab. Inner wells
  have a lighter role, no Clay bevel or Neu inset-shadow ring.
- Broad plates get a cached layered purple downward halo; fine 1.35dp upper rim
  and pressure-sensitive sheen remain. Primary actions use a purple-to-blue
  gradient with their own ink pair; semantic fills keep their roles.
- Shared Audio and Appearance sliders retain Material range semantics/gesture
  handling but use a 26dp circular glass lens thumb for Glass/Hybrid.
- Existing pending wallpaper/spacing/swipe changes are preserved. Wallpaper
  compositions are deterministic and shared with the Glass ambient sampler.

## Honest scope
This is glassmorphic visual styling on Android, not Apple's proprietary iOS engine.
Blur samples the app's ambient field, not arbitrary content/game pixels behind a
surface. Page layouts, routing and real streaming/auth/telemetry callbacks remain
intact. The reference's five-tab sample layout, fake accounts, SFX controls and
sample statuses are not ported. Exact screenshot card placement and pixel-perfect
matching are NOT implemented or verified by these shared-renderer changes.

No CI, Gradle, APK, screenshot capture or release was run in this step. New JVM
recipe coverage is added for later execution. Local Python source audits cannot
certify Kotlin compilation, contrast, accessibility or physical appearance.
