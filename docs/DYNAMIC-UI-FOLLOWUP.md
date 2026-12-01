# Dynamic floating, startup and Settings follow-up

## Implemented in the working tree

- Startup guide inherits the surrounding composition's material, palette and typography;
  shared material cards/buttons replace the hardcoded ARC palette/flat controls.
  Destination validation, consent, retry and stop actions are unchanged by this skin.
- Settings text, status, sheet and input roles resolve from the current palette. Its
  legacy `Neu*` widget names now dispatch to the shared material engine for raised and
  inset treatments; those names no longer force sky-blue/light-only surfaces.
- Floating palette and dashboard metrics resolve saved mode/palette/material. Native
  panel, bubble and control backgrounds use a cached gradient/sheened HUD drawable.
  This is native gradient optics, NOT game-background sampling or real backdrop blur.
- Preference and OS-configuration changes repaint the pill, destination records,
  switches and chat roles. Preference listeners are unregistered on service teardown.
  Switch repaint does not alter checked state or invoke mute actions. Chat repaint
  retains the current draft/providers and does not start additional pollers.
- Stop/error button classification compares the current palette roles instead of fixed
  ARC blue/red constants; semantic status colours are not globally overwritten.
- Six production Settings Robolectric screenshot cases were added for Clay/Glass/Neu
  in light/dark. They have not been executed in this environment.

## Validation and limits

Local source checks: 91 Python checks passed; release-readiness audit passed;
496 Kotlin files checked with zero duplicate imports. Scoped whitespace check passed.
These checks do not compile Kotlin or certify the rendered UI.

No Android SDK, Gradle executable or wrapper is available in this checkout. No new
Android compilation, screenshot inspection, install test or physical device result
is claimed. Existing chat cards can retain their previous colours until their next
normal refresh. Native HUD optics are not pixel-identical to Compose surfaces.

The required cumulative recovery/source dependencies are being checkpointed on the
active branch together with this follow-up for Android CI compilation. This is a
build candidate, not visual acceptance. Root mockups and audit PNGs remain outside
Git. Android CI results supersede the local-tooling limitation only when completed.
