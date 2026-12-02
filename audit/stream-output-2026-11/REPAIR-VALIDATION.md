# Rendering repair: executed evidence and candidate status

This supersedes the earlier statement that no Android graphics execution had been performed. The earlier audit and deep-debug documents describe the evidence available at their baseline, not final acceptance of this repair.

## Confirmed repair

API 34 emulator execution of the actual compositor reproduced the bitmap inversion before repair (`99de3b1`, workflow `46470208837`): the test uploaded a white-top/magenta-bottom bitmap and read magenta at the top. Both direct landscape coverage and direct portrait FILL coverage passed in that same run.

After repair (`540dfcb`, workflow `46473339445`), the actual native-output PNG has white at the top and magenta at the bottom. The game quadrants remain upright. The bitmap now uses its own UV buffer; capture OES, video and framebuffer UV conventions were not flipped to compensate.

The expanded library-renderer tests in that run exposed a **test consumer format mismatch**: RootEncoder's producer format was RGBX (`0x2`) whereas the test ImageReader requested RGBA (`0x1`). This is not presented as the production tiny-gameplay cause. The test now requests RGBX at that boundary and retains RGBA for the app compositor's direct output.

## Capture initialization repair

`SceneSource` previously initialized its producer endpoint with output dimensions, posted capture sizing without awaiting completion, and discarded a content-size callback if it arrived before the VirtualDisplay reference was assigned.

The candidate:

1. Completes producer buffer/placement preparation on the GL owner **before** calling `createVirtualDisplay`.
2. Seeds physical-display fallback size before callback registration.
3. Retains the newest valid content size even while display attachment is in flight.
4. Does not consume the pending size until a display is attached; replays it on the GL owner immediately after assignment.
5. Publishes cross-thread source/display references explicitly and clears pending geometry during teardown.
6. Logs native EGL dimensions, logical canvas, crop, viewport and producer transform after initialization/resize, not every frame.

These changes address demonstrated ordering defects. Their existence alone does not prove that either was the sole cause of the user's photographed tiny patch.

## Expanded Android gates

The existing APK build/install workflow now builds debug-only instrumentation and runs it within the existing API 34 verification job. Release signing and the release install/launch checks remain in place. No AAB/signing migration or separate emulator workflow dispatch was added.

The suite includes:

- Direct landscape and portrait FILL output pixels.
- Bitmap orientation in actual output pixels.
- Both orientations through RootEncoder's second renderer.
- 2560×1440 and 1440×2560 through that renderer, from a 3120×1440 synthetic source.
- Both orientations with the grade filter attached.
- 100 alternating landscape/portrait **compositor** start/stop cycles.
- Real Android consent + projection foreground service + MediaProjection + SceneSource + compositor + library renderer, with a deterministic color activity, in landscape and portrait.

The capture activity/service exist under `src/debug` only; they are not shipped in the release APK. Test output is generated synthetic color content, not private game capture.

**The 100-cycle test is not 100 complete RTMP broadcast sessions and is not a physical-device resource/thermal certification.** There is still no YouTube/RTMP receiver-decoding or physical Samsung acceptance claim.

## Candidate tracking

- Version: 0.5.57, code 68.
- Validated source: `7dcbfeb0ba8c70746e8352753d430f337e92832d`.
- Successful workflow: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46478753737
- Both release-build and existing API 34 install/launch/pixel-verification jobs: **success**. All 12 instrumentation tests passed, including the test executing 100 compositor cycles.
- APK: 59,246,198 bytes; SHA-256 `95e6b94a1bced1866724b36b5105ea7875275a6ca44cc7288791a1ba996625b5`.
- Installable prerelease: https://github.com/JUBERSALEEM/MobileGamingStreamer/releases/tag/v0.5.57
- Prior run `46476889491` attempt 1 was blocked by a Robolectric runtime Maven download failure. Attempt 2 exposed the obsolete debug-manifest source assertion described below; it was corrected without removing the security requirement.
- Baseline, fixture and failed runs are retained as evidence, not relabeled as passing. No test assertion was weakened to accept bad pixels.

## Incident closure

The bitmap inversion has a reproduced failing boundary and a measured correction. The capture/renderer tests now pass. The tiny-gameplay incident remains open until the repaired APK's actual target-device playback is checked; its exact photographed device-specific causal chain has not been reproduced. Do not rename this an end-to-end verified stream merely because a packaging or pixel fixture gate succeeds.

### Additional gate corrections

Attempt 2 executed 2,517 unit tests and found one outdated structural assumption: a test forbade the *existence* of a debug manifest because that file formerly only declared an exported preview receiver. The debug manifest now contains only the private synthetic capture fixtures. The test was changed to parse the manifest, forbid all debug receivers, require every declared debug component to be explicitly non-exported and allowlisted, and forbid the fixtures in the release manifest. The security boundary is retained and made explicit; no test was skipped.
