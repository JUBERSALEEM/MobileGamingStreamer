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

Android CI [46563656922](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46563656922)
passed for source `4b221cccbf4170059af7e3b367418df0137db01c`, version 0.5.60/code 71:
compilation, 2,536 unit tests, lint, native screenshot generation, pinned-signature
APK packaging, emulator install/launch and the existing compositor instrumentation.
The APK is 59,973,558 bytes. The earlier extra destination-card surface and misplaced
legacy receiver lint annotation were fixed before this passing run; the card
structure regression test was preserved.

Screenshot artifact download still fails at the storage-host connection from this
workspace, so no visual/reference acceptance or physical-device performance result
is claimed. Existing chat cards can retain previous colours until their next normal
refresh. Native HUD optics are not pixel-identical to Compose surfaces.

The required cumulative recovery/source dependencies were checkpointed on the
active branch together with this follow-up for Android CI compilation. This is a
build candidate, not visual acceptance. Root mockups and audit PNGs remain outside
Git. Android CI results supersede the local-tooling limitation only when completed.
