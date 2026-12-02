# Scene route completion review

## Baseline and reference boundary

This review follows the 0.5.64 test APK. Its release packaging passed, but portrait projection instrumentation crashed. That APK is not accepted as a fully verified streaming build.

The imported ARCSTREAM scene source remains pinned to `5cff4582bbb5f1eb385cc4ef41e34cccf15e783f`. A fresh remote branch lookup returned HTTP 403 and an unauthenticated archive fetch failed in this session; no claim is made that the remote branch tip is unchanged. Comparisons below use the locally pinned reference, whose exact-file hashes and documented host adaptations are checked by `scripts/verify_scene_engine_upstream.py`.

## Root causes and repairs

| Area | Diagnosis | Change |
| --- | --- | --- |
| Missing main menu | The SCENES early return bypassed the shared navigation dock. | Host passes the same dock into a bottom-navigation slot. It remains outside scroll on scene home. The editor deliberately replaces app navigation with its own persistent action shelf, preventing accidental tab changes during gestures. |
| Vanishing editor actions | Aspect, guides, add and clear lived inside the long inspector scroll. | Move the real controls outside that scroll, above the system navigation inset. Inspector and canvas still scroll and retain source gestures. |
| Short-window library | Fixed header, capture buttons and monitor competed with a weighted scene list; landscape could leave no list viewport. | One lazy scroll contains both header/monitor and scene cards, with navigation as a separate sibling. |
| Editor/output background disagreement | `SceneEditorScreen` constructed a fresh preview `SceneState` without the supplied background. Changes were persisted/rendered in programme but the editor displayed the default ground. | Include background in both the preview model and its remember keys. |
| Blurry local monitor | The monitor rasterized every composition at 180×320 or 320×180, then enlarged it. | Render to measured physical monitor width (bounded at 1080), preserving scene aspect. Monitor resolution is not advertised as encoder resolution. |
| Lost broadcast detail | The common screen reader unconditionally reduced the source to a 1440-pixel long edge, including 1920/2560 output. | Broadcast passes its configured output long edge as an explicit reader pixel budget. Local reference screen sharing retains the lighter 1440 default. Source aspect is retained; native low-resolution sources are not artificially enlarged. Reader budget has a 3840 hard bound. |
| Theme split | Host palette, custom reference plate and Material sheets/cards followed different token sets. | Bind Material surfaces, sheet containers and foreground roles to host tokens. Scene cards use the same host ClaySurface material implementation as other pages. Custom reference editor controls retain their pinned Clay/Neu material engine, driven by host colour/accent and material selection. |
| Native teardown race | `ScreenFrameProducer.stop` could close an ImageReader and clear staging memory while the producer looper was copying a native image. This is a concrete race; it is not proof of the previous crash's exact cause. | Serialize reader/display teardown behind in-flight work on the producer looper. Keep late-frame publication generation-guarded. Add bounded synthetic-emulator crash annotations so the next native failure is inspectable without external artifact downloads. |

## Resolution contract

Encoder surface dimensions remain the exact dimensions passed to RootEncoder initialization. Capture dimensions describe the input display/window, which can have a different aspect from 9:16 or 16:9. Do not stretch that input to imitate matching dimensions: saved layer fit/crop and per-destination OutputTransform decide its placement in the composed frame. A 3120×1440 display captured with a 2560 budget becomes 2560×1181 input; a 2560×1440 scene output remains 2560×1440.

Increasing input detail does not certify hardware 2K throughput. The inherited bitmap compositor remains a CPU-copy pipeline, not a newly implemented zero-copy GPU pipeline. Local monitor sampling remains intentionally lower-rate than the broadcast. Camera/media native resolution, decode bounds, compression settings and receiving-player scaling are independent remaining quality limits.

## Safety and acceptance

- No replacement audio/auth/network stack, permission bypass, fake OAuth, fake telemetry, or active-RTMP requirement was introduced.
- Draft versus programme/Take ownership remains explicit. Local draft monitoring is not receiver playback.
- New tests cover persistent actions in a short landscape window, scrolling a small-phone scene library, host navigation home/editor boundaries, full-HD/2K source pixel budgets, aspect preservation, native low-resolution input and default preview bounds.
- Verification dispatch is compile/test/render/lint only; no new APK or release is built by this review run.
- Physical-device performance, exact reference pixels on all devices, fresh remote-tip equality, and the unresolved projection gate are not silently marked passed.

## Verification results

Pending remote compilation, full tests, production screenshot review and lint. See the final update below when available.

### Final compile/test/render/lint outcome

Verification run https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46657229979 **passed** on source `e095d1249cf3c297387cd3379557043cb226e893`:

- Production app/reference module and both instrumentation source sets compiled.
- Full application and reference unit-test stages passed (243 app XML suites and 22 reference XML suites were scanned; these are suite-file counts, not individual test counts).
- Production Clay/Neu UI render stage passed; actual evidence is in `audit/ui-render-review/`, with exact source/run in `SOURCE.txt`.
- Android lint passed for both modules.
- Offline checks: 99 Python tests passed; 598 Kotlin files checked with no duplicate imports; 62 exact pinned upstream files plus three documented adaptations verified.

Manual image review included scene home, portrait editor and short landscape editor. A first monitor sizing change was rejected after its native render showed image overflow obscuring controls; the final bounded Fit viewport removes that overflow. Regression selectors were scoped to the real persistent shelf rather than the duplicate inspector action. No tests were skipped or ignored to obtain the passing run.

This is source verification, not a new APK. Emulator runtime/projection tests were deliberately not executed by verify-only mode. The ImageReader teardown repair is implemented but the earlier portrait projection crash remains an unclosed runtime acceptance item until those probes run again. Camera/media quality and physical receiver throughput remain separate checks.
