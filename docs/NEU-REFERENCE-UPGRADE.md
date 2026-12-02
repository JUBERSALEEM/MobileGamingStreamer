# Neu ice-blue reference upgrade

## Reference and scope

Reference: the nine user-supplied `Screenshot_20261128_0005xx/0006xx_Google.jpg` images. The design target is the app inside the Google preview, not the surrounding black browser/status/Ask Gemini UI. Keep Mobile Gaming Streamer identity, the existing dock destinations, the real profile policy, permission flow and telemetry. No fake YouTube status, mock HDR, fabricated network numbers or unsupported 2K60 promises were introduced.

## Diagnosis against the actual prior native render

`reference_neumorphism_stream_lavender_phone.png` previously showed a purple page with identical page/card/well pigments. Neu inherited `renewedStudioPalette` (lavender); `withMaterial(NEUMORPHISM)` then flattened page, surface, elevated and inset to one canvas. Diagnostics gave every value its own excavated pill, and the nav was raised rather than recessed. Default body tracking/24sp line boxes survived explicit tiny text sizes, making compact components airy and long labels wrap.

## Engine and layout changes

* Separate default Neu light/dark finishes; alternate saved colour families stay independent. Default light: page `#EDF5FC` → `#DDEAF7`, raised plate `#F3F8FD`, lit tile `#FAFCFF`, well `#E2EDF7`, ink `#172333`, caption `#536577`, action blue `#1768CC`.
* Keep separate page, raised, elevated and recessed pigments. No palette-wide collapse.
* Diffuse white upper-left and blue lower-right shadows by rank, near-white lit faces, blue lower faces, soft inner lip instead of a thick outline. Only explicit wells or press states recess. Text/content are not blurred.
* Raised white option selections inside inset tracks. Selected dock tab uses the blue recessed pill. Real tab semantics are retained.
* Pinned header and dock, independently scrolling body, consistent safe-area ownership and horizontal dock margins. Header logo has its own coloured tile so white artwork is legible on light Neu.
* Compact body typography: no inherited half-sp tracking or 24sp line boxes. Long button text wraps instead of being silently clipped. Larger label allocation prevents reconnect labels unnecessarily wrapping.
* Diagnostics use flat rows and fine separators inside one plate, retaining genuine session values and unavailable `—`. Unmuted source indicators use semantic green, not primary blue.
* Live metadata inner tile is raised. Neu live page adds the compact vertical quality selector before the broadcast action, bound to **all four actual** streaming modes. Keep original Auto/High Quality/Performance/Custom meanings rather than mislabelling them Smooth/Ultra2K. Customization opens the actual existing editor.

## Pixel evidence sampled from supplied screenshots

Median JPEG interiors from `000523` (source image 1440×3120): page `(223,235,247)`, lit card `(247,250,253)`, lower card `(240,247,253)`, well `(229,238,249)`, selected white tile `(247,251,254)`. Coordinates are documented in the session's sampling command; JPEG gradients/shadows mean these are local samples, not universal flat fills. The coloured canvas/plate hierarchy was implemented from these differences, not from an invented illustration.

## Native visualization coverage

`NeuReferenceScreenshotTest` renders real production Compose screens with Robolectric native graphics. No input screenshot is painted behind or over the UI. Files live under `audit/ui-render-review/reference_neu_ice_*.png`; source SHA and workflow run are in `audit/ui-render-review/SOURCE.txt`.

| Supplied screenshot | Production native review coverage |
|---|---|
| `000518` live metadata/destinations | `01_live_metadata` |
| `000523` quality / GO LIVE | `02_live_actions`, `05_output_engineering` |
| `000603` encoder/network | `03_encoder` |
| `000607` overlay permission needed | `04_encoder_controls`, `06_overlay_needed` |
| `000611` engineering expanded | `04_encoder_controls`, `05_output_engineering` |
| `000617` overlay permission granted | `07_overlay_ready` |
| `000625` session diagnostics | `08_session` |
| `000628` video/network | `09_video_network` |
| `000631` audio and privacy footer | `10_audio` |

Additional renders cover dark mode (`11`), landscape (`12`) and the compact ~411×712dp app-preview viewport (`13`, `14`). Existing production Clay/Neu/scene render suites remain enabled. Duplicate bottom-scroll screenshots are expected when the full page has already reached its scroll limit.

## Review status — not a claim of pixel identity

The first 12 native renders from source `e764af6`, run `46696542654`, were individually inspected. This found and prompted repairs to the near-invisible light logo, over-tracked text, overly tall telemetry rows, truncated long action text and grey unmuted source indicators. That run compiled production code and passed native screenshot rendering, but instrumentation compilation failed on an invalid test-only `assertDoesNotExist` import; the import was removed for the follow-up run.

The reference's Aethercast branding, five-tab navigation, named Smooth/Ultra presets, dashboard polling dropdown and HDR labels are not copied as fictional controls. Existing MGS destinations, engine-supported modes and truthful state remain. Consequently exact whole-screen pixel identity is **not** asserted: content, navigation and some section grouping intentionally differ. Physical-device shadows/font rasterization, large-font accessibility and live session interaction still need device acceptance. Native screenshots are real UI evidence, not physical-device playback/thermal or receiver certification.


## Final verification and visual acceptance record

Final tested source: `721dcfb468e53118909251064d27f316b003c3c8`.
[Verify-only run 46701303901](https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46701303901) **passed**:

* Application/reference production Kotlin compilation and both instrumentation-source compilations.
* Full app and reference unit suites (annotation census: 247 app JUnit XML suite files and 24 scene-engine suite files; these are suite-file counts, not a claim of 271 test cases).
* Production native screenshot suites, including all14 Neu reference captures, phone/compact/wide and dark variants.
* Native text-layout regression asserting `Ready to stream` occupies exactly one line.
* Both-module Android lint.

The final14 screenshots were visually inspected; five diagnostics captures changed after the last width repair and were inspected again. The other nine images were pixel-identical to the preceding reviewed evidence. `09` and `10` intentionally show the same fully-scrolled page (network and audio cards are both visible). Final PNGs were preserved in commit `297345f`; `SOURCE.txt` identifies the exact tested source and run. Separate local checks:99Python tests,611Kotlin files with no duplicate imports,39editor callbacks bound, provenance/release-readiness checks pass.

No APK was packaged or released, and instrumentation was compiled rather than executed on a physical device. The engine is substantially aligned with the supplied Neu material/reading pattern; whole-screen pixel identity is still not asserted for the content/navigation differences described above.

### Actual final native screens

![Neu live composition and routing](../audit/ui-render-review/reference_neu_ice_01_live_metadata.png)

![Neu quality and broadcast action](../audit/ui-render-review/reference_neu_ice_02_live_actions.png)

![Neu diagnostics after intrinsic-width repair](../audit/ui-render-review/reference_neu_ice_08_session.png)


## 0.5.66 signed APK follow-up

The release candidate additionally replaces the floating-view palette fallback with the shared main/overlay resolver, removes the unused former header and fixed Neu swatches, and uses raised Neu switch rows with green borderless tracks. [Release0.5.66](RELEASE-0.5.66.md) records the exact APK/source/signature/digest. Full build46704114876 passed unit/native-render/lint/signing/packaging gates and API34 emulator install/launch plus20instrumentation/compositor tests. Publisher46707702097 released the same verified bytes as a pre-release, with physical-device/receiver/performance acceptance still pending.
