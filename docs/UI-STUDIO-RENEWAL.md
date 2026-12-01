# Native theme-studio renewal — implementation candidate

Specification: user-supplied Aethercast HTML/CSS and reference screenshots.
The CSS's "iOS 27" label is demo copy, not a platform implementation claim.
Gemini's share page did not expose its source; the pasted HTML is authoritative.

## Native implementation

- Shared entry point routes Clay, Glass, Neu and the preserved Hybrid selection
  to new cached vector/gradient optical skins. Clay uses an arched dome; Glass
  uses a diagonal wave and translucent fill; Neu uses paired outer shadows,
  inner shadows and a contour highlight. No generated PNGs are used as UI assets.
- Existing glass ambient sampling is retained underneath the new glass skin.
  This blurs the app's ambient field, NOT arbitrary content scrolling behind a
  card. Android implementation is not physically refractive Apple Liquid Glass.
- Default light palette follows the reference violet/indigo finish; dark mode
  has a corresponding plum finish. Saved alternate palettes remain available.
- Inter, Nunito and JetBrains Mono are bundled under OFL, including license
  notices in the APK. No CDN, web font loading, or font network requests.
- Shared destination switches gain material tracks and sculpted thumbs; real
  enabled/disabled and accessibility behavior is preserved.
- Existing app navigation, forms, dialogs, streaming callbacks, OAuth,
  MediaProjection, independent output settings and real telemetry are retained.
  Demo JS's simulated streaming, encryption, OAuth and permissions are NOT used.

## Verification / limitations

87 Python source-contract checks, duplicate-import and readiness gates pass.
Six native-graphics Robolectric screenshot probes added for all three engines
in light/dark; these exercise actual shared components and bundled typography.
Android CI run [46503231090](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46503231090)
passed compilation, the full unit suite (including six new screenshot probes),
lint, signing/package checks, release APK install/launch and all 15 existing
emulator instrumentation tests. Tested app source: `45ea71e` (0.5.59/code 70).
The six native screenshots were emitted and inventoried with hashes in CI;
downloading the artifact to this workspace failed at the storage-host connection,
so they have NOT been visually reviewed here. Contrast/font-scale/accessibility
review, pixel/reference acceptance and physical-device performance remain pending. No 100% screenshot-match claim. This is a
shared material/typography rebuild, not a completed screen-by-screen redesign.
Legacy bevel math remains for its existing tests; it is no longer the Clay draw
path. Keyboard focus indicators are deliberately retained despite the demo's
blanket border/outline removal. Hybrid remains supported rather than erasing a
saved user preference.
