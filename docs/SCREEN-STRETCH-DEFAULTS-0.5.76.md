# Whole-image screen defaults — 0.5.76 candidate

## Requested behavior

Show all four edges of the selected BGMI/app capture by default in both landscape and portrait SCREEN layers. Landscape fills its existing canvas; portrait keeps its existing gameplay band and blurred background. Stretch is intentional: it preserves the full source in the layer box by changing proportions, rather than Fill's aspect-ratio crop or Fit's letterboxing. This does not restore pixels cropped before they reach the capture surface or override an explicit user source crop.

## Changes

- SCREEN defaults use STRETCH in both responsive and explicit-band layouts; other source kinds retain their defaults. Old automatic full-frame/FIT capture adoption now selects STRETCH rather than FILL. Explicit Fill-frame commands still exist.
- Selecting STRETCH no longer calls stageGeometry first. Stretch changes sampling only, keeping the user's existing layer box intact.
- Existing serialized fit/crop choices are not silently overwritten. Scenes → Canvas actions → Stretch screen layers in all scenes explicitly switches unlocked SCREEN layers to STRETCH while preserving positions, sizes, source crops, visibility, camera/media settings and backgrounds. Locked layers are skipped.
- Native broadcast and local preview continue consuming the same Scene fit authority; no projection, FPS, resolution, encoder, audio or freshness change.
- Regression tests cover both orientation defaults, original full-width band/full-frame geometry, Stretch preserving a landscape box, explicit bulk application preserving custom geometry and a whole-source 2400×1080 render plan fitting exactly inside each default box without edge overflow. Existing explicit Fill override tests remain.

## Verification

117 Python source tests, duplicate-import scan, upstream source-adaptation audit and release-readiness source audit passed. Initial Android run 46981260708 passed compilation, unit tests, lint and packaging; emulator instrumentation passed 23/24 tests. The failing test did not enter the engine: its UI consent lookup was null at IndependentProjectionStartupTest.kt:46 after changing to portrait. No APK from this failing run is offered.

A lifecycle-based debug-fixture adjustment was attempted in source 142500b8eba1ecb31dffa2a7a1d99f736cb08404, run 46983597812. Build/unit/lint passed, but two portrait tests still failed at consent lookup before entering their capture paths. Inspection of the debug manifest shows configChanges handles orientation, so the proposed recreation explanation was not established. Reverted that fixture adjustment. Added a common test-only consent helper with the same wait/required button click and failure assertion; on failure it records bounded visible UI text from the synthetic fixture. It does not bypass consent, retry projection, relax checks or mark the run successful. Follow-up Android/native verification remains required; no 0.5.76 APK has been offered from either failing run.

Physical BGMI selected-app edge visibility, scaling preferences, S25 Ultra frame rate, receiver health, audio sync and soak remain NOT VERIFIED. Installable candidate publication is gated on all Android/native checks passing.
