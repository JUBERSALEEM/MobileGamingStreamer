# Compact UI pass

## Scope and rules

`compact-coverage.json` inventories the 70 production Compose/native owners found
in app and Scene-engine. It is a source coverage inventory, **not** evidence that
every state of every page has been visually tested. Legacy scene UI is included
as well as the currently routed reference editor. Nested cards and menu rows
inherit the same tokens as their parent pages/shared controls.

- Shared visual spacing is reduced approximately 20% above small gaps; 0–4dp
  details remain unchanged. Large corners follow the same modest reduction.
- Explicit text above 12sp is reduced modestly; existing captions are never made
  smaller. Material typography now has one compact hierarchy across Clay, Glass,
  Neumorphism (and compatible Hybrid), retaining each material's fonts and finish.
- Buttons retain 48dp minima and feedback uses 100ms press animations. Existing
  smaller controls are not globally shrunk. Text wrapping and system font scaling
  remain available. This is not a global density/fontScale override.
- Native Audio Studio uses density-correct spacing, 48dp controls and wrapping
  button heights. Native overlay changes affect padding only (plus a decorative
  destination arrow); floating window sizing/dragging/runtime behavior is unchanged.
- Programme/capture/source/crop geometry, preview transforms, renderer, frame
  clock, audio DSP, state ownership and network scheduling are outside this pass.
  Canvas and background draw helpers are explicitly excluded from blanket edits.
- Upstream original hashes remain intact. Imported UI changes are documented as
  adaptations, with current hashes checked by the existing integrity verifier.

## Verification gate

Local source checks: 117 Python tests pass, duplicate imports and upstream
integrity checks pass, and `git diff --check` passes. Unit tests exercise token
bounds, readable captions, hierarchy and the touch/feedback constants.

Existing verification-only CI compiles production and instrumentation sources,
executes app/Scene unit tests and lint, and renders production review pages without
APK packaging. Glass Audio/Appearance/Stream/Diagnostics and landscape fixtures
are now included alongside the existing Clay/Neu/Scene fixtures. Render output
identity is recorded in `audit/ui-render-review/SOURCE.txt` by CI.

At the initial commit this CI/render review is **pending**. No APK/version bump
or claim of full visual/accessibility/physical verification is made. Review actual
renders (including clipped text and short landscape layouts), address failures,
and only then consider a versioned package. Modal/scroll states not captured by
the fixtures still require explicit checking; source coverage alone does not
close those gates. Existing 0.5.71 multistream physical testing remains independent.
