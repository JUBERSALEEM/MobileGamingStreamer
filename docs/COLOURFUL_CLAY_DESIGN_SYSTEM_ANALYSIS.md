# Colourful Claymorphism Design System — Senior Analysis

**Branch:** `arena/5d8f3871-mobilegamingstreamer`
**Base:** `e763f46` (pixel-clarity follow-up)
**Scope:** UI/design system only. Capture, encoding, thermal, orientation and network behaviour are untouched.
**Verification status:** Local static wiring + contrast simulation pass. JVM/Robolectric, GitHub Actions CI, release build and physical-device visual qualification are **NOT** run (standing instruction: do not run CI until asked; no local JDK/Gradle/Android SDK/emulator).

---

## 1. Directives → Decisions

| User directive | Senior interpretation | Implemented change |
| --- | --- | --- |
| "dont ever include generate image in codes of repo" | No AI/generated mockup PNGs in the repository tree, `app/src/main/res`, or code references; app artwork must be code-drawn vectors/Compose or user-selected media. | Deleted the 5 untracked `mockups/about/*.png` review renders and `mockups/`. Hardened `AGENTS.md` and `.gitignore` (`mockups/`, PNG ignore). Added static guard in `scripts/test_colourful_clay_design.py`. |
| "remove github link from the app" | Remove developer/project GitHub URLs shown to end users without removing legally required third-party font attributions. | Removed 3 references in `ProductPages.kt`: About "Developer project: github.com/…", Terms §10 issue-tracker URL, Privacy §10 issues URL. Replaced §10 with a store-listing support contact. Kept `res/raw/studio_font_licenses.txt` copyright URLs (OFL/attribution obligation, not an in-app link). |
| "make circular icon instead of rectangle" | Standardise every icon container/badge on `CircleShape` while retaining 48 dp touch targets and existing content descriptions/semantics. | `ClayIconBadge`, `ClayIconButton`, `ClayMenuRow`, `StudioTopPanel.ClayMenuAction`, `NeuSky.NeuRowCard`, `NeuSky.NeuBrandEmblem`, `AetherSettingsPage.NeuIconWellButton`, `ClaySwatch`, plus circular clay pips in headers/section labels. |
| "update new design setting all pages in claymorphism enhance design . colourful." | One cohesive, palette-driven clay language applied through shared primitives so every route upgrades at once — Settings included — without fragmenting into per-page skins. | New `ClayAccent` semantic pigment roles; colourful clay surfaces, circular tinted orbs, coloured section/eyebrow pips, tinted status pills/stat tiles, dark-mode palette wash, palette-aware ambient backdrop. Applied to About, Legal, Settings (`AetherSettingsPage`), Appearance, Broadcast Manager, Diagnostics, Advanced, ASI, Stream Control Centre, Video/Audio pages, Accounts, Scenes Home. |
| "do a complete senior analysis" | Document the audit, root causes, design system contract, contrast proof, change inventory, verification boundary and residual risk. | This document + 6 new static wiring tests. |

---

## 2. Architecture Audit (Before the Change)

### 2.1 What was already good
- **Single material router:** `Modifier.clayMaterial()` (`ClayMaterial.kt`) dispatches CLAY / GLASS / HYBRID / NEUMORPHISM. Legacy helpers `neuRaised`, `neuInset`, and `settingsMaterial` already route into it, so Settings (`AetherSettingsPage.kt`) was clay-backed rather than a second rendering engine.
- **Structured palette tokens:** `MgsPalette` (`AppTheme.kt`) holds 34 semantic colours; `StudioPalette` (`StudioPalettes.kt`) defines 9 colour families, each resolving for Light/Dark/System through `buildStudioPalette()` with `readableInk()` WCAG clamping. `ClayContrastTest` and `StudioPaletteTest` pin AA contrast and exact `MATTE_BLACK` tokens (`#2563EB`, `#5143B9`, cyan info).
- **Draw-only sculpting:** `ClayStudioMaterial.kt` uses `dropShadow`, `innerShadow`, cached `drawWithCache` face/perimeter paths and `MgsGradient.balancedBrush` — no bitmap textures, no extra compositing layers for content.

### 2.2 Root causes of the flat / "ugly" appearance
1. **Dark mode ignored the chosen colour family on cards.** `ClayMaterial.kt` tinted neutral plates with `primarySoft` only for light mode and for dark *selected* controls. Unselected dark cards stayed plain `surface`, so switching between Lavender, Sky Blue, Mint Frost, Peach Glow, Amber Clay, etc. barely changed the cards.
2. **Backdrop never used the selected primary in its default configuration.** In `StudioBackdrop.kt`, default (non-Aurora) positions drew only 3 pools from `ELECTRIC_BLUE`, `CYAN`, `INDIGO`; `p.primary` sat at index 3 and was only reached in the 4-pool Aurora layout. The ambient colour field was therefore effectively fixed regardless of palette.
3. **Dark card faces were monochrome.** `darkClayConvexFace()` painted a white overhead pool and black side falloff only — no palette hue.
4. **Icon containers were rounded rectangles, not circles.** `ClayIconBadge` (`RoundedCornerShape(14)`), `ClayIconButton` (`RoundedCornerShape(16)`), `ClayMenuRow` (`RoundedCornerShape(14)`), `StudioTopPanel.ClayMenuAction` (`RoundedCornerShape(12)`), `NeuSky.NeuRowCard` (`RoundedCornerShape(16)`), and `AetherSettingsPage.NeuIconWellButton` (`RoundedCornerShape(16)`) all broke the circular clay-orb visual language (while `ProviderMark`, `SceneEmblem`, and `StudioMore` already used `CircleShape`).
5. **Everything shared one hue.** About, section labels, status pills, stat tiles and menu rows all used `p.primary`/`p.inset`, so semantic status colours were confined to tiny dots and text.
6. **Generated review images existed in the workspace.** Five mockup PNGs under `mockups/about/` were untracked but present in the repo tree, contrary to `AGENTS.md`'s no-PNG rule.

---

## 3. Design System Contract (After the Change)

### 3.1 `ClayAccent.kt` — semantic pigment roles
`enum class ClayAccent { Primary, Secondary, Info, Success, Warning, Danger }` resolves three roles from `LocalMgsPalette`, plus a derived `cardTint`:
- `container(p)` → `primarySoft`, `successSoft`, `accentSoft`, `successSoft`, `warningSoft`, `dangerSoft`
- `ink(p)` → `primaryInk`, `secondaryInk`, `accentDeep`, `successDeep`, `warningDeep`, `dangerDeep`
- `solid(p)` → `primary`, `secondary`, `accent`, `success`, `warning`, `danger`
- `cardTint(p, base)` → `mixColor(base, container(p), 0.45f dark / 0.55f light)`

`ClayTone.accent()` maps the existing semantic tone enum onto the same roles. **No hardcoded RGB value exists in `ClayAccent.kt`**; switching any `StudioPalette` or Light/Dark recolours every orb, pip, pill and tinted plate together.

### 3.2 Contrast safety (the important design decision)
An early iteration mixed **saturated** `solid(p)` into card fills (9% dark / 16% light). A full simulation over all 9 families × 2 modes × 13 derived surfaces × 13 inks found 112 pairs below WCAG AA (worst 4.02:1). Switching derived surfaces to blend toward the **contrast-validated soft `container(p)`** instead of `solid(p)` eliminated every violation:

> **0 failures; minimum 4.54:1** across 18 palette/mode combinations × 15 derived surfaces × 13 semantic inks (`DEFAULT dark=True disabled` on `infoTile_Secondary`).

Pigment dots and small pips use `solid(p)`, which are non-text graphics subject to WCAG 1.4.11 (3:1); they carry no text. Filled primary orbs use `p.primary` + `p.onPrimary`, already asserted AA by `StudioPaletteTest.accentButtonLabelReachesAaOnTheAccentFill`.

### 3.3 Circular icon language
- `ClayIconBadge` → `CircleShape` with a 1 dp luminous rim in `contentColor` (36% alpha dark / 24% light). Action orbs (About hero play, "Broadcast first") use `p.primary` + `p.onPrimary` for the blue→indigo gradient; informational orbs use `accent.container` + `accent.ink`.
- `ClayIconButton` → `CircleShape` at the unchanged 48 dp minimum touch target.
- `ClayMenuRow`, `StudioTopPanel.ClayMenuAction`, `AetherSettingsPage.NeuIconWellButton` → circular tinted clay orbs.
- `NeuSky.NeuRowCard` → circular inset clay orb with a 1 dp tinted ring; keeping the well dark preserves ≥3:1 icon contrast even for saturated `iconTint` values such as `Color(0xFF4F46E5)`.
- `NeuBrandEmblem` → circular gradient primary clay orb containing the existing vector controller/broadcast mark.
- `ClaySwatch` → sculpted 34 dp circular clay orb (up from a flat 18 dp dot).

### 3.4 Colourful clay volume & backdrop
- `ClayMaterial`: dark neutral plates take `mixColor(fill, primarySoft, plateRichness * 0.18f)` (9% at default richness 0.5); dark selected controls strengthen from 34% → 46%. Contrast-tested base tokens remain unchanged.
- `ClayStudioMaterial.darkClayConvexFace(shape, base, accent)`: adds a second cached low-alpha (6.5%) radial pool in `palette.primary` at top-left. Still draw-only, cached per size/shape, no image asset.
- `claySubtoneFill`: dark subtones now take a restrained 12% palette-tinted wash instead of returning `palette.surface` unchanged.
- `StudioBackdrop`: default and Aurora pools derive from `p.primary`, `p.accent`, `p.secondary`, and an indigo-blended companion; default clay alpha rises from 0.07 → 0.11 (dark) and 0.09 → 0.14 (light). Glass/Neu alpha and geometry remain conservative.

### 3.5 Page-level composition
- `ClayPageHeader` gains a colour-coded circular eyebrow pip, per-page `accent` parameter, and stronger `FontWeight.Black` / 23.sp title; `Modifier.semantics { heading() }` preserved on the title.
- `ClaySectionLabel` gains a tone-driven dot + colour-matched uppercase caption, optional `tone` parameter (default `Accent` keeps all existing call sites compiling).
- `ClayStatusPill` uses tone-matched soft clay fills and a solid colour dot; `ClayStat` active tiles use a soft info-tinted inset.
- `ClaySurface` gains an optional `accent` parameter; default path is unchanged (`neutralFill = accent == null`).
- **About** (`ProductPages.kt`): gradient circular 60 dp hero play orb, colour-coded 6 info tiles with small pigment dots, three semantic "Our approach" orbs (blue / cyan / mint), colour-coded Documents rows, mint "Developed by" orb with no GitHub line, gradient-filled DONE button. Exact copy and callbacks (`onTerms`, `onPrivacy`, `onBack`) preserved.
- **Settings** (`AetherSettingsPage.kt`): circular brand orb + circular header action wells, coloured Settings/Appearance/Routing eyebrows — all real state/actions untouched.
- **Other pages**: header accents and section tones applied throughout (Advanced, ASI, Broadcast Manager, Diagnostics, Activity/Stream, Video/Audio quality, Accounts, Scenes Home).

---

## 4. Change Inventory

| Area | Files |
| --- | --- |
| New design-system kernel | `ClayAccent.kt` |
| Shared primitives | `ClayComponents.kt`, `AppTheme.kt`, `ClayMaterial.kt`, `ClayStudioMaterial.kt`, `NeuSky.kt`, `StudioTopPanel.kt`, `StudioBackdrop.kt` |
| About / legal / release hygiene | `ProductPages.kt`, `AGENTS.md`, `.gitignore` |
| Page accents (uplift across all routes) | `AetherSettingsPage.kt`, `AppearancePage.kt`, `AdvancedSettingsPage.kt`, `AsiControlCenterPage.kt`, `BroadcastManagerPage.kt`, `DiagnosticsPage.kt`, `StreamControlCentre.kt`, `StudioPages.kt`, `studio/accounts/AccountsPage.kt`, `studio/home/ScenesHomeScreen.kt` |
| Tests | `scripts/test_colourful_clay_design.py` (new, 6 tests); `scripts/test_dynamic_ui_theme.py` and `scripts/test_reference_ui_redesign.py` updated for the new `darkClayConvexFace(shape, bodyBrush, palette.primary)` signature |

Removed: `mockups/` (5 generated PNGs, untracked).

---

## 5. Verification Performed (Local Only)

| Check | Result |
| --- | --- |
| `python3 -m unittest discover -s scripts -p 'test_*.py' -q` | **Ran 477 tests; 468 pass; 9 import errors** — all 9 are pre-existing JVM-wrapper harness imports that require a local Kotlin/JVM compiler. Zero assertion failures. |
| `python3 -m unittest scripts.test_colourful_clay_design -v` | **6/6 OK** (no generated images, no GitHub in app UI, circular icon contract, palette-only pigments, palette-aware dark clay/backdrop, About/Settings wiring). |
| Duplicate-import scan | **914 Kotlin files → 0 files with duplicate imports.** |
| WCAG contrast simulation | **0 failures; min 4.54:1** across 18 palettes/modes × 15 derived surfaces × 13 inks (rounded sRGB luminance port of `Color.luminance()`). |
| GitHub reference scan (`app/src/main`) | 0 in Kotlin/values XML; 3 remaining URLs are upstream font copyright attributions in `res/raw/studio_font_licenses.txt`. |
| Raster image scan (`app/`, `mockups/`) | 0 raster images in app sources/resources; `mockups/` deleted. Pre-existing `docs/ui/reference-design/*.jpg` audit screenshots remain untouched. |
| CI / Roborazzi / APK / device | **Not run** — per standing instruction and environment limits. |

---

## 6. Risk Analysis & Honest Evidence Boundaries

1. **JVM/Kotlin compilation and Roborazzi screenshot tests are unverified.** Kotlin syntax/imports were statically checked (duplicate imports = 0, all referenced symbols in-package/imported), but the 445 JVM test files and Compose screenshot baselines have not been executed here. Run `android-build.yml` verification only when explicitly requested.
2. **Contrast proof is a faithful Python simulation, not the Kotlin `ClayContrastTest`/`StudioPaletteTest` run.** Those JVM tests still pin the unchanged base tokens; the new *derived* tints are covered by the simulation above. Adding equivalent Kotlin assertions for `ClayAccent.cardTint` is a recommended follow-up.
3. **Visual result on a physical phone is unqualified.** No claim is made that the app "looks like" any generated mockup; the 5 mockup PNGs were deleted and never referenced by code. On-device qualification should check: dark and light `MATTE_BLACK`, all 9 palette families, font scale 1.0/1.3/1.5, narrow (≥320 dp) and foldable widths, and `CLAY`/`GLASS`/`HYBRID`/`NEUMORPHISM` material switching.
4. **Roborazzi baselines may need regeneration.** Header title size changed 22 → 23.sp and weight ExtraBold → Black; circular badges and tinted surfaces change reference screenshots. Treat any baseline diff as an intentional design update, not a regression.
5. **Legal copy change:** Terms §10 and Privacy §10 now point to "the support contact shown on the app's store listing" instead of a GitHub issue tracker. If the published store listing does not provide a support contact, update that wording before the next store metadata submission. The Google/YouTube/Twitch provider URLs in Privacy §8 are retained deliberately.
6. **Touch targets and semantics preserved:** `ClayIconButton` remains 48 dp, `ClayMenuRow` ≥48 dp, `ClayOptionGroup` options ≥48 dp; circular clipping does not alter layout bounds or TalkBack labels.
7. **Performance:** No new image decoding, no bitmap allocations, no new animation loops. The extra `darkClayConvexFace` radial pool is drawn inside the existing `drawWithCache` `onDrawBehind` block, so it is cached with the shape and does not re-composite content.

---

## 7. Senior Recommendations / Next Steps

1. On explicit user approval, run `android-build.yml` verification (CI + release APK) and resolve any JVM/Roborazzi failures before shipping.
2. Add Kotlin JUnit assertions for `ClayAccent.cardTint` contrast across all `StudioPalette` entries in both modes so the AA guarantee is enforced by the same suite as `ClayContrastTest`.
3. Qualify on a physical device (light + dark, At least 3 colour families, 1.5× font scale, narrow width) and capture screenshots to CI artifacts — **never** commit PNG/JPG captures to the branch.
4. Confirm the Play Store listing's support contact matches the revised legal §10 wording.
5. Keep the strict rule: generated imagery is a review artifact outside the repository, never an app resource or code reference.
