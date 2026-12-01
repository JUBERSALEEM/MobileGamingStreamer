# Actual Android synthetic pixel evidence

These are **native Android test outputs**, not generated mockups and not the user's received game stream.

- `bitmap-before-99de3b1.png`: workflow 46470208837, real compositor, uploaded white-top/magenta-bottom bitmap appears upside down. Direct game quadrants cover the output.
- `bitmap-after-540dfcb.png`: workflow 46473339445, same fixture after bitmap-only UV correction. White stays above magenta; capture quadrants retain orientation.
- `projection-portrait-7dcbfeb.png`: successful workflow 46478753737, actual Android consent/foreground service/MediaProjection → SceneSource → compositor → RootEncoder renderer → native ImageReader output. Source is the debug-only synthetic color activity.

JPEG user screenshots, private content and APKs are not bundled here. PNGs were retrieved from checks-API annotations only after validating complete PNG termination; full-size evidence and logs remain in the run's `compositor-pixel-evidence` artifact. No incomplete base64 image was accepted as a PNG.
