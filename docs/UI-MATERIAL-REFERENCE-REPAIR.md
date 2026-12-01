# Clay / Neu reference repair — 0.5.64

## Reference interpretation

The two supplied 15:18 phone captures show the installed 0.5.63 UI. The six 07:02–07:03 captures provide the desired lavender/purple material language and reading order. The reference's Aethercast name, account examples and sample telemetry are not production data and have not replaced Mobile Gaming Streamer branding or real service state.

## Findings and applied changes

1. **Painted borders masquerading as depth.** The previous Clay renderer used twelve nested filled/stroked silhouettes and up to a 28dp-wide bevel stroke. Neu used a similar stack plus large inset strokes. Their accumulated alpha created thick coloured corner bands. Both now use Compose 1.9 shape-mask `dropShadow` / `innerShadow` with zero spread, restrained directional highlights and diffuse casts. These masks follow the outline; they do not blur text/icons.
2. **Clipped outer shadows.** Several Settings/navigation wrappers clipped before applying their material. Their casts were cut off while their inner edges remained conspicuous. Raised material now precedes content clipping. Small badges/controls use the appropriate depth rank instead of card depth.
3. **Clay and Neu looked too similar.** Clay keeps an opaque, gently inflated two-tone body and single cast. Neu uses a continuous page/card tone with opposing light/dark casts. Selection alone no longer forces a recess. Explicit wells remain recessed.
4. **Bulky default sliders.** Material's thick track and vertical handle are replaced by a 6dp track and 24dp circular sculpted thumb. Native range, accessibility and keyboard semantics remain. Mixer controls retain at least the native minimum touch area. Drag tests verify that a slider gesture does not navigate to another tab.
5. **Wrong reading hierarchy.** Stream now reads metadata → destination rows → primary action. Startup guidance and output tuning remain available below the primary workflow rather than occupying the top of the page. Real error/denial/cancellation messages remain visible while idle.
6. **Mixer hidden behind tabs.** Capture source and real microphone/game/master gain controls are visible together. They write the same validated source-owned settings consumed by the audio processor. Voice processing and compatibility details are secondary disclosures. The reference's Alert SFX slider has not been fabricated: this app exposes only real connected controls.
7. **Cramped selectors.** Six colour names now form two-column rows. Controls retain 48dp minimum heights; the long material label is displayed as Neu while its persisted enum remains compatible. Decorative palette samples no longer look like actionable raised buttons.
8. **Irrelevant controls.** Frost controls are shown only for Glass/Hybrid; Neu depth only for Neu. Clay no longer offers a blur slider that does nothing to its material.
9. **Awkward header / system chrome.** The full brand fits one line, heading weight is moderated, and light/dark themes explicitly request readable Android status/navigation-bar icons. Pre-Android-15 bar fills follow the selected background. The shown app version matches 0.5.64.
10. **Scene theme mismatch.** The reference scene UI receives the host's selected colour/accent and Clay/Neu engine instead of silently resetting to its own blue default.

## Render cross-check

Actual production Compose renders are stored under `audit/ui-render-review/`. `SOURCE.txt` records the exact code commit and workflow run that produced them. The review includes Rose and Lavender, Clay and Neu, Stream, Audio, Appearance, Diagnostics, portrait/landscape and the replacement scene editor/library. These are Robolectric native renders, not generated design illustrations. Destination fixtures are explicitly synthetic test input; the production controller still supplies real account/configuration state.

The render checks do not claim a byte-for-byte screenshot match: device density, system bars, font scaling, selected palette and real data differ. They verify the material treatment and reading pattern against the supplied examples, with manual visual comparison. Physical Samsung appearance/performance is not established by these images.

## Verification discipline

- No test failures are ignored to obtain an APK. Retired scene-route structure tests were replaced with assertions for the active reference route and programme/capture ownership.
- Scene interaction tests use an injected reference library and save boundary. They still invoke the production UI; they do not pretend Android granted capture or that an RTMP session is live.
- Local programme monitoring renders on a lifecycle-scoped worker, suspends outside STARTED and while modal edits cover it, and publishes at most one frame at a time. It is not a UI-thread bitmap loop or a second scene authority.
- Native capture pixel probes now also exercise the active reference `VideoSource` through RootEncoder in portrait and landscape, rather than proving only the retired GL scene path.
- Final Android test, lint, APK signing/packaging and emulator results must be read from the successful build run. No physical-device or receiver certification is implied.

APK build provenance and final results are recorded separately after the pipeline finishes. Original reference screenshots/design illustrations are not included in the APK.

## APK 0.5.64 verification result

- Built source: `dc525b34527b772e39104b98791e96f0e30d866c`.
- Run: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46649681517
- Release job succeeded: full unit suite, Android lint, APK packaging, zip alignment, pinned signing certificate and packaging attestation.
- APK: `MobileGamingStreamer-0.5.64-release.apk`, 61,399,798 bytes. SHA-256: `e005dbb3b99ae8a9cd30a169365b30b813cb2ef1f7eaa6e45a750612b820ac1a`.
- Direct artifact: https://github.com/JUBERSALEEM/MobileGamingStreamer/actions/runs/46649681517/artifacts/15491060540
- API34 emulator installed and launched the signed release and confirmed it stayed alive after ten seconds.
- **Overall workflow NOT green:** subsequent debug instrumentation passed the compositor cases (including synthetic 100 compositor start/stops) and real landscape projection, then its process crashed at `realPortraitProjectionCoversOutput`. Remaining instrumentation cases are not verified. This is not a passing projection gate or physical-device acceptance.
- Optional Git blob delivery failed on the runner. Sandbox artifact download also failed at the redirected Azure host (EOF); the GitHub artifact remains the delivery source. No APK is committed into this branch.
- Camera lint was fixed using a resource-boundary permission check, not suppressed. Upstream provenance now verifies 63 exact files plus two documented adaptations.
