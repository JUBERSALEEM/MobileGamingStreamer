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
