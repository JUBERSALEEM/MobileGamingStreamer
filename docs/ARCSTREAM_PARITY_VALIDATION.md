# Corrective UI wiring: validation record

## Scope delivered

The original UI was not restored. New presentation files now expose the preserved
functional contracts. The removed selectable app theme engine remains removed.
Scene style presets remain available because they style broadcast content.

- Audio: MIC/GAME/NORMAL/BALANCED, independent microphone mute (disabled in GAME),
  actual session diagnostics, headset/effects status and accessibility disclosure.
- Stream/settings: notifications, destination deletion confirmation, per-output
  quality/FPS/orientation/scaling/video bitrate/encoder/audio format/crop controls,
  visual SDR modes/custom grade/reset, complete metadata/local-only disclosure,
  metadata preset save/apply/delete, direct startup and capture-recovery status.
- Accounts: direct Google OAuth entry remains activity-owned; Twitch client ID,
  device code/browser authorization, enable/disable/reconnect/disconnect and real
  provider connection state; YouTube dual-stream configuration remains available.
- Scenes: collection selection/filter/membership/rename/delete, reusable source
  create/edit/media replacement/place/link/unlink/override reset/delete, templates,
  scene style presets, transition type/duration/easing, layer ordering/anchors/
  scaling/media replacement/ARGB colors/animation controls and confirmations.
- Canvas: shared geometry and animation sampling, selection, retained functional
  gesture policy, viewport pan/pinch zoom/reset, alignment snapping/guides,
  corner resizing and rotation handle. No old screen implementation restored.
- Design: deeper fixed sky gradients, stronger shadow/edge contrast, readable
  muted text, consistent fixed floating-overlay colors; long dialogs scroll.

## Cross-check evidence

`python3 scripts/audit_ui_wiring.py --check`:
118 contracts; 111 referenced by new presentation; seven documented superseded
legacy aliases; zero unexplained reference gaps. This is NOT a reachability proof.

Seven added Compose interaction tests exercise actual controls: four audio modes,
mic-only mute truth, custom visual mode dispatch, preset name validation/save,
collection creation, video-source creation, invalid/valid ARGB application.
Existing screenshot/interaction and functional tests remain enabled.

Validated source: `627dfb5feb4fc8bfa3b5653e0aee1020600599b0`.
The following documentation/whitespace-only commit does not change behavior.

- Android validation: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46042149058 — **SUCCESS**.
  Unit tests, Android lint, test-execution gate, debug APK assembly, pinned signing,
  zipalign/packaging and API 34 emulator install/launch all passed.
- Development CI: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46042149166 — **SUCCESS**.
- Additional emulator smoke: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46042149168 — **SUCCESS**.
- Local duplicate-import audit: 424 Kotlin files, no duplicate imports.
- Local release-readiness audit and diff whitespace check passed.

Debug APK artifact SHA-256:
`6f97387a6cd060503077062f09b7790533fab50289dc7b0e0bd0bd878486ce38`.
This is `com.jubersaleem.mobilegamingstreamer.debug`, 0.5.43-debug/vc50,
not a newly published production release. No release asset was replaced.
Manual workflow release uploads now require explicit `attach_release=true`.

## Remaining acceptance boundaries — do not hide these

- Physical-device broadcast, OAuth grants, game audio/accessibility behavior,
  floating-window gestures and reconnection under network loss have NOT been
  end-to-end tested here. Emulator launch is not evidence of those workflows.
- CI generated four 411x1200 screen captures plus emulator screenshots. Their
  artifact inventory is recorded by CI. Downloading them into this sandbox failed
  with an EOF at GitHub's artifact-storage redirect, so no visual review or
  screenshot-exactness claim is made. Artifacts are available on the run page.
- Editor preview is overlays only, with a still thumbnail for video; it does not
  pretend to display live game capture. Exact style/video/transition preview
  rendering parity is not established by these wiring checks.
- Near-64K DEX warning remains: largest DEX has 65,475 method refs. Build passed;
  this should be monitored before adding dependencies.

The code wiring pass is implemented and CI-validated; full physical-device and
visual acceptance is still open. Successful compilation or 0 missing callback
references must never be represented as complete product acceptance.
