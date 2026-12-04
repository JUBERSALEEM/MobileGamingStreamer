# Liquid Glass rebuild

## Baseline preservation

The workspace had returned to base e1dc6cb with 528 changed paths representing an
older restored snapshot. User selected **Latest verified branch**. Preserved that
snapshot with `git stash push --include-untracked`, description:
`Preserved restored snapshot before user-authorized verified-baseline liquid glass rebuild`.
The stash is retained, not reapplied/deleted. Fast-forwarded the same active branch
to ef7d622, containing the verified d4dc644 surface fixes and their audit records.
No reset, clean, branch switch, force push or overwrite of the preserved snapshot.

## New direction supersedes the previous Glass rainbow style

- Default Glass light: ice/silver-blue frosted surfaces, navy ink, blue action.
- Default Glass dark: deep navy field, cool translucent plates, pale blue action
  with dark readable ink. Real success/error state colours are retained.
- A single restrained blue/teal/lilac ambient field is sampled in window coordinates.
  Removed repeated pink/cyan colour ramps from individual cards, fields and buttons.
- Neutral plates use a white/cool sheen, multi-stop reflective rim and neutral cast
  shadow. Primary actions alone have a distinct tinted vertical treatment.
- Fully rounded pill action buttons, segmented selections, single-line fields and
  selected dock items. Multiline fields and large cards stay rounded rectangles
  rather than giant capsules. Existing 48dp button hit/semantics region retained.
- Main pages use 16dp gutters/section spacing in Glass; Scene home header and section
  gaps follow the same spacing. Existing scroll/large-font fallback remains.
- Glass Telemetry value pills use content-sized, trailing-aligned wells, not an
  artificial half-row weighted layout. Long values have bounded widths and wrap.
- Floating Android controls use the same resolved palette, vertical sheen and
  capsule geometry for short controls. Large HUD plates cap radius at 28dp.

Clay and Neu palette/renderer implementations are not edited. Shared components
branch shape/spacing changes on Glass/Hybrid; Neu retains its legacy same-tone wash.
Saved alternative palette selections, wallpaper choices, frost setting and dark
mode survive. All navigation/edit/capture/audio/streaming actions stay real.

## Optical honesty

This is an app-owned liquid-glass visual treatment, not a claim to implement a
proprietary OS compositor or physically simulated moving liquid. API31+ blurs the
app's ambient field only. It does not sample/blur game frames or live content.
Older Android/frost0 retains the aligned field, transparency and highlights without
blur. Native floating controls are translucent/readable over arbitrary content;
they do not gain backdrop blur. No FPS/GPU/thermal claim from style changes.

## Verification

Local151 Python tests,110 focused Kotlin contracts and241 pipeline contracts pass.
Added Glass-only surface/pill/spacing contracts and light/dark default palette
contrast checks. Existing minimum48dp field-control assertions unchanged.
Expanded actual production-page screenshots to dark Glass Live, Telemetry and
Account; added dark Glass field render/edit/focus/password/click coverage. Existing
light routes, Scene hosts, native Glass overlay render tests remain in place.

Android/Compose compilation, native emulator checks, exact-source fresh captures
and visual review are pending the single consolidated qualification. Older APKs
and old reference screenshots do not prove this new design. No new APK identity or
100-percent visual-match approval until that source completes qualification.

## Completed qualification

Exact source `f9a3db4c733a5d08d74b1523a89b642fba9bfb53` passed run47370332209:
app2845, Scene231, RTMP67 all pass with no failures/errors/skips. Original continuous
chat80tests/20iterations pass. Native8mandatory pass/3capacity skips/0fail. Skips
are not passes or proof of supported encoder capacity. Existing button minimum48dp
assertions, light/dark field editing/focus/password/click checks pass unchanged.

Read-only extraction47370358301 succeeded with84 exact-source images. Directly
inspected light Glass Live, dark Glass Live and light Glass Telemetry: no repeated
rainbow plates, full capsule actions, trailing content-sized values, stable gutters,
readable light/dark fixture text. This is visual inspection of actual production
fixtures, not generated mockups, pixel-identical old-reference approval or a claim
of physical-device GPU performance. New Glass direction intentionally supersedes
the previous rainbow reference appearance; final style preference belongs to user.

APK filename in CI evidence:
`MobileGamingStreamer-0.5.77-debug-f9a3db4c733a-debug.apk`
Artifact15859552016, run47370332209. SHA256:
`4be376d36f4b2240f3f2e7011df2b2ad09b9e144a152566eedbcdd11a7cb920a`.
Signer SHA256 remains
`9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b`.
Identity/hash from CI; no claim of a local APK download. Baseline stash retained.

## Reference correction: transparent, curved panes (supersedes neutral frosted slabs)

User rejected the previous source as too opaque and supplied saturated app and
liquid-glass references. No attached image or new render is added to Git.

Root cause: the neutral fill, white plate and sheen accumulated visibly; selected
neutral surfaces alone jumped to62%fill. Updated light neutral card fill7%, plate7%,
sheen10% (combined base budget<25%); selected neutral fill18%. Dark and inset roles
have separate low-opacity recipes; primary/semantic actions retain readable fills.
The base-layer budget is not a claim of measured final pixel alpha: specular,
selection, rim and the blur sample are additional optical terms.

New geometry/optics, not only palette:
-32dp Glass card corners,28dp Scene tiles; existing capsule buttons/fields retained.
- One graphics-layer recording of the app-owned ambient field, with optional
  API31+ frost. A shape-following2/3.5/6dp band samples the same layer at1.055x
  magnification. The central pane and content are not magnified or blurred.
- Fine iridescent inner reflection and thin0.9dp outer highlight replace thick
  borders; four subtle cast-shadow samples replace eight plush shadow samples.
- Rich pink/cyan/violet pools and a broad curved background ribbon provide visible
  structure through the panes. Colours belong behind the cards, not over text.
- Frost0/older Android uses the same recorded ambient field without RenderEffect;
  edge magnification remains app-owned. No game/camera pixels are sampled. This is
  an optical approximation, not physical fluid simulation or an OS compositor.

Clay/Neu renderer, palette and geometry paths remain unchanged. Existing visual
user preferences, navigation, input/consent/audio/capture owners remain intact.
Added opacity-budget/edge-width Kotlin contracts and a renderer-boundary source
check. Local155Python+110focusedKotlin pass; Android compile/render/native gates
pending consolidated source qualification. No performance or exact-match claim.

### Transparent curved-pane source qualification

Source `169b205450d3da951ef389c3a37eb1ddbdb904c6`, run47376593124:
Android and emulator jobs **SUCCESS**. App2846/Scene231/RTMP67 tests all pass;
originalchat80tests/20iterations pass. Native8mandatory pass/3capacity skips/0fail.
Local155Python+110focusedKotlin passed before push. No skipped-capacity, physical
performance or pixel-equivalence claim.

Read-only extraction47376680012 succeeded. PNGs + source identity are artifact
15863875697 (`ui-render-evidence-47376593124`) ONLY. No images committed; zero
tracked PNG files. Local download failed at the artifact-storage network boundary,
so these fresh captures have NOT been visually reviewed in this sandbox. Automated
qualification does not certify exact similarity to the user's optical references.

APK artifact15860654573, filename
`MobileGamingStreamer-0.5.77-debug-169b205450d3-debug.apk`.
SHA256 `4bc3cc5fb2cd59123071ee4166d305f7b645dd5aa581196a382971ceead83bdb`.
Source and hash from exact-source CI identity; no local APK download claimed.
Signer SHA256 remains
`9d385472fd3ff39aea1f7925e708808e9c1a1869b849246d16f34fb579974e3b`.
