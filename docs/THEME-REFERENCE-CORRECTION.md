# Reference correction — design review, not a validated APK

## Evidence and mistakes

The supplied 0.5.60 Settings captures show pale-blue page wallpaper, dark coral
cards and very pale text outside cards. The Stream capture does not have that
wallpaper mismatch. The reference screens show three deliberately different
engines, not one renderer tinted three ways.

Source-confirmed causes:
1. StudioShell overpainted Settings with remembered NeuSky.pageBrush after the
   shared root backdrop. Removed that route-specific background override.
2. StudioPalette fixed alternatives ignored light/dark. Coral therefore selected
   a dark palette even when the requested design was light. Reworked the resolver
   so persisted enum keys identify colour families, and every family follows mode.
3. StudioSurface shared ring bevels and a curved crown between Glass and Clay,
   and shared the inner treatment with raised Neu. Removed the shared crown;
   Glass now has translucent reflection/rim treatment, Clay smooth opaque cushion
   shading, Neu flat matching fill with paired external shadows and inset wells.
4. NeuInsetWell's Box defaulted to top-start. Added explicit Alignment.Center.
5. Settings status pills used an unconditional white background. Replaced with
   the active palette's primarySoft role.

## Material contract

| Role | Glass | Clay | Neu |
|---|---|---|---|
| Page | pink/violet/cyan ambient field | pale lavender ambient | matching pale lavender surface |
| Raised card | translucent, thin bright rim | opaque pastel cushion | same page fill, paired shadows |
| Inner detail | reflection, not bevel | smooth highlight and lower bevel | recess only for inset/selected |
| Icon well | centred glass lens | centred raised/inset cushion | centred carved well |
| Ink | dark plum in light mode | dark plum in light mode | dark plum in light mode |

Colour choices: Lavender Clay, Sky Blue, Periwinkle, Mint Frost, Peach Glow,
Rose Quartz, Amber Clay, Iris Clay. Saved enum values remain unchanged; no forced
preference reset. Dark mode is a true-black root with designed readable dark cards
(not a dimmed light UI), and the default dark identity is Lavender Clay.
Material does not change auth, permissions, telemetry
or streaming decisions. The real dock remains Stream / Scenes / Audio / Settings.

## Ten root PNGs

`theme-review-01` through `theme-review-10` are AI-generated visual design concepts,
NOT Android screenshots and NOT proof that the source currently renders those
pixels. Same-page sets cover Stream, Scenes/Studio and Settings across three
materials, plus Appearance. Generated typography, labels and dock details may
contain inconsistencies; these are not instructions to rename routes or invent
new features. Do not implement artifacts from the generated previews.

## Status and user hold

Source changes are uncommitted candidates. The Appearance palette resolver,
swatch colours and explanatory copy have changed; the complete Appearance layout
has not yet been rebuilt. Remaining work includes shape-token differentiation,
per-card Clay subtones, overlay parity, font-scale/contrast review and rendered
screen-by-screen comparison. No claim of complete reference matching.

Per user instruction: NO CI dispatch, APK build or rendered-test execution was
performed for this correction. Do not resume those until the user authorizes it.
Do not commit the PNG previews.
