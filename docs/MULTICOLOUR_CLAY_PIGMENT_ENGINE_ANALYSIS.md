# Multi-Colour Clay Pigment Engine — Senior Analysis & Upgrade

**Branch:** `arena/5d8f3871-mobilegamingstreamer` · **Base:** `6ec48d2` (colourful circular claymorphism baseline)
**Scope:** Per-card multi-colour claymorphism matching the two supplied ARCSTREAM reference screenshots, with a reusable six-hue pigment engine and palette-safe ink clamping.
**Companion document:** `docs/COLOURFUL_CLAY_DESIGN_SYSTEM_ANALYSIS.md` (prior single-accent circular clay upgrade; still valid for circular icon language, generated-image ban, GitHub-link removal, and material selection).

---

## 1. Directives → Engineering Decisions

| User directive | Decision in this upgrade |
|---|---|
| "each cards multi colors similar to these screenshots type colors" | New `ClayPigment` six-hue system (`Coral`, `Blush`, `Lavender`, `Butter`, `Sky`, `Mint`) with deterministic neighbour-distinct `forCard(index)` assignment. All **49/49** `ClaySurface` cards, plus menu rows, stat tiles, destination cards, about approach/info tiles and section-pip labels receive a distinct clay hue. |
| "similar to these screenshots type colors" | Ramps sampled from the two attached 720×1560 JPEGs (Settings/Routing and About): lavender `#CFB8FF`, blush `#FEBED1`, sky `#ACDAFF`, butter `#FFE89C`, coral `#FFC1B2`, mint `#B4EED4`, on a `#F7F4FD` lavender-white field with circular white icon pedestals. |
| "upgrade claymorphism theme engine" | Pigment became a first-class parameter of the shared material pipeline (`ClayPigment` → `Modifier.clayMaterial` → `Modifier.clayStudioMaterial` → cached `pigmentClayFace`), not a per-screen tint hack. Content inks are clamped once at the surface boundary via `MgsPalette.forPigment` + `CompositionLocalProvider(LocalMgsPalette)`. |
| "do a complete senior analysis" | This document: reference audit, architecture, contrast math, material matrix, performance, accessibility, risk register, and honest verification boundaries. |
| Standing constraints | No generated/AI images or raster assets in app code; zero GitHub URLs/labels in app UI or legal copy; circular icon orbs; **no CI run until explicitly asked**; preserve clarity/thermal/orientation/portrait-flashing work. |

---

## 2. Reference Audit (What the Screenshots Actually Specify)

Sampling the two attached screenshots with ImageMagick gave a clear, repeatable design language:

| Element | Reference sample | Engine equivalent |
|---|---|---|
| Page field | `#F7F4FD` lavender-white | `StudioBackdrop.kt` light-clay base mixed `.55f` toward `#F7F4FD`, plus five soft pastel radial pools |
| Header plate | `#5668CC` → `#CFB8FF` lavender gradient | `ClayPigment.Lavender` on brand header / brand cluster |
| About hero | `#E7928B` coral | `ClayPigment.Coral` |
| Info tiles | peach `#FFC1B2`, lavender `#E4D8FE`, blue `#D2EBFF`, yellow `#FFF1CA` | `ClayPigment.forCard(index)` → Lavender, Blush, Sky, Butter, Mint, Coral |
| Provider/status icons | circular white pedestals; Kick vector `#53FC18`, YouTube/Twitch white | `pigment.badgeFill(p)` white circular clay orb in light mode (`p.elevated` in dark), `pigment.badgeInk(p)` contrast-clamped icon ink |
| Relief | soft top-left highlight, hue-tinted lower bevel and cast shadow | three-stop gradient + cached radial crown + lower shade wash + `pigment.shadow(p)` tinted outer/contact shadows |

**Key senior observation:** the screenshots are *not* one accent colour repeated. Each card is an independent inflated pastel volume from one coherent family, surrounded by white circular icon wells. Neutral grey or a single lavender tint cannot reproduce that rhythm.

---

## 3. Engine Architecture

### 3.1 `ClayPigment.kt` — the pigment kernel

```kotlin
enum class ClayPigment { Coral, Blush, Lavender, Butter, Sky, Mint }
```

- `stops(p: MgsPalette): List<Color>` — three stops (lit crown, body, under-lit shade) from the light or dark ramp, harmonised `.10f` toward `p.primarySoft` (light) or `.14f` toward `p.primary` (dark) so all nine `StudioPalette` choices keep their identity.
- Light ramps (high, mid, low):
  - Coral `FFD2C5 / F9A28F / F08D7D`
  - Blush `FFE0EA / FEBED1 / F7A8C3`
  - Lavender `EAE0FF / CFB8FF / BCA0FA`
  - Butter `FFF6DC / FFE89C / F9D97E`
  - Sky `E0F2FF / ACDAFF / 90C9FC`
  - Mint `E0F9EC / B4EED4 / 98DFC0`
- Dark jewel ramps (equally multi-coloured without lifting luminance):
  - Coral `5C2E2A / 4A2321 / 381A19`, Blush `5A2A3E / 472034 / 351728`, Lavender `3E2E5C / 302348 / 231A36`, Butter `574522 / 44361B / 322814`, Sky `22415E / 19324B / 122639`, Mint `1C483A / 15382D / 0F2A22`.
- `shade(p)` = last stop; `shadow(p)` mixes shade toward black `.28f` (light) / `.45f` (dark) so shadows are hue-tinted, not flat black.
- `badgeFill(p)` / `badgeInk(p)` — white (light) or `p.elevated` (dark) circular pedestal with a hue-preserving ink stepped toward `p.text` until >= 3:1 (WCAG 1.4.11 non-text contrast).
- `dot(p)` — solid decorative section pip.
- `forCard(index)` cycles `CARD_ORDER = Lavender, Blush, Sky, Butter, Mint, Coral`, so adjacent cards never share a hue.

### 3.2 Material pipeline upgrade

```
ClaySurface(pigment) / ClayMenuRow(pigment) / ClayStat(pigment) /
NeuRowCard(pigment) / AetherDestCard(pigment) / AboutInfoTile(pigment) /
AboutApproachRow(pigment)
        │
        ├─► MgsPalette.forPigment(pigment) ──► CompositionLocalProvider(LocalMgsPalette)
        │      clamps 13 semantic inks across all 3 stops; base tokens
        │      (surface/primary/status fills/clay tokens) stay unchanged
        │
        └─► Modifier.clayMaterial(..., pigment)
               └─► Modifier.clayStudioMaterial(..., pigment)
                      • pStops = pigment?.stops(palette) (CLAY only)
                      • shadow = pigment.shadow(palette)
                      • bodyBrush = gradient.brush(pStops)
                      • pigmentClayFace(shape, bodyBrush, shade, crownAlpha)
                        = cached shape-clipped 3-stop gradient +
                          top-left radial light pool + lower hue wash
                      • reduced inner shoulder highlight on pigmented faces
                        so dark jewel text contrast is preserved
```

`pigmentClayFace` uses `drawWithCache` and clips to the resolved `Shape` outline — it draws no bitmap, no raster, no generated image and no texture. `darkClayConvexFace` remains for neutral dark plates (`darkClayConvexFace(shape, bodyBrush, palette.primary)`).

### 3.3 Why clamping lives at the surface boundary

Pigment stops span a wide luminance range (from `#FFF6DC` butter to `#122639` sky-dark). Re-tinting every `Text` call at 49 sites would be brittle and regress new screens. `MgsPalette.forPigment` produces a derived palette whose 13 inks (`text`, `muted`, `disabled`, `primaryInk`, `secondaryInk`, `accent`, `accentDeep`, `success`, `successDeep`, `warning`, `warningDeep`, `danger`, `dangerDeep`) each step toward `text` only as far as needed to reach `INK_MIN_RATIO` (4.5:1) against *all three stops*. Re-providing that palette through `LocalMgsPalette` makes ordinary `p.text` / `p.muted` calls automatically readable on every pastel and dark jewel card, while buttons, dialogs and nested neutral controls keep their original semantic palette.

---

## 4. Material-Behaviour Matrix

| Active `MgsMaterial` | Pigment behaviour |
|---|---|
| `CLAY` | Full six-hue gradient, tinted cast/contact shadows, cached crown face, circular white/elevated icon orb, clamped descendant inks. |
| `GLASS` / `HYBRID` | `pigment` is ignored by the surface (material selection still honoured) while semantic ink clamping is suppressed (`usePigment = pigment != null && p.material == MgsMaterial.CLAY`); glass/hybrid keep their renderer-owned frosted finish. |
| `NEUMORPHISM` | Neutral `NeuRowCard` / `AetherDestCard` fall back to their legacy inset/raised wash; no pigment applied. |

No path disables or overrides the user's chosen StudioPalette or surface material.

---

## 5. Coverage Inventory

| Surface family | Pigment wiring |
|---|---|
| `ClaySurface` cards | **49/49** sites across Studio, Stream Control Centre, Audio Mixer, Accounts, Broadcast Manager, Advanced Settings, Appearance, Diagnostics, ASI Control Center, Orientation Lanes, Destination Settings, Chat Status, Live Transition, Collection Selector, Scene Home Card, Studio Empty State, About, Legal, Startup dialog, AppShell error banner. |
| Settings / About rows | `ClayMenuRow(pigment)`, `NeuRowCard(pigment)` (10 call sites), `AetherDestCard(pigment)` via `destinations.forEachIndexed`. |
| Stat tiles / info tiles | `ClayStat(pigment)`, `AboutInfoTile(pigment)` via `ClayPigment.forCard(tileIndex)`. |
| Section labels | `ClaySectionLabel(pigment)` optional pigment dot; About hero/approach/legal/developer cards use explicit hues matching the reference. |
| **Nested inner surfaces (0.5.86)** | Every inner row/tile inside a card now has its own distinct pigment: `ClayKeyValueRow` **24/24**, `ClayStat` **5/5**, `ClayInstrumentBay` **7/7**, `ClayToggleRow` **4/4**, `ClayMenuRow` **3/3**, `NeuSwatchPill` **2/2**, plus per-option segmented hues in `ClayOptionGroup` / `NeuLiveQualityCard`, per-preset chips, butter `NeuStateLabel` status pills, white circular provider pedestals on Stream routing destination rows, and the Audio Mixer gain channels. Every nested surface uses `p.forPigment(...)` ink clamping; adjacent inner items never repeat a hue. |
| Backdrop | Light-clay `#F7F4FD` field plus Lavender, Blush, Sky, Mint, Butter pastel pools. |
| Circular icon language | `badgeFill` circular orbs in `ClayMenuRow`, `NeuRowCard`, `AetherDestCard` (52dp pedestal around 42dp `ProviderMark`), `AboutInfoTile`, `AboutApproachRow`, About hero (60dp) and developer card (48dp). |

---

## 6. Contrast & Accessibility Verification

An exhaustive offline WCAG simulation evaluated **all nine StudioPalettes × light/dark × six pigment ramps × three stops × 13 semantic inks** using the exact `mixColor` / `contrastRatio` / `readableInk` formulas from `StudioPalettes.kt`:

- **Result: 0 failures, minimum 4.50:1** (WCAG AA text) after `MgsPalette.forPigment`.
- Before clamping, naive saturated washes produced 112 AA failures and an initial six-ramp draft produced 740 (worst 2.43:1); the adjusted ramps + boundary clamping are what make the multi-colour system safe.
- Circular badge inks are separately stepped to **>= 3:1** against the white/elevated badge fill (WCAG 1.4.11 non-text contrast).
- Dark-mode crown alpha is `.10f` and pigmented inner shoulder light alpha `.16f` (light mode `.28f` / `.50f`), preventing a bright highlight pool from eroding light-ink contrast on dark jewel cards.

Static contracts in `scripts/test_colourful_clay_design.py` now assert the six pigments, `forCard`, `forPigment`, `readableInk`, badge fill/ink, material hooks, backdrop pools, and per-screen wiring.

---

## 7. Performance & Rendering Assessment

- **No new bitmaps or raster assets:** gradients, radial crown and lower shade wash are pure Compose `Brush` draws; `app/` contains zero PNG/JPG/WebP files and `mockups/` stays out of the repo.
- **Cached paths:** `pigmentClayFace` uses `drawWithCache` and resolves the `Shape` outline once per size/layout-direction change; `stops(p)` computes six `mixColor` calls and is cheap, but note that material modifiers recompute stops on composition. If profiling ever flags this, memoise `stops` per `(palette, pigment)` — not required at current card counts (49 surface sites, <10 visible per screen).
- **Shadow cost unchanged:** the same two hardware-safe `dropShadow` layers plus shape-clipped inner shoulders are used; only the shadow *colour* changes to the pigment shade.
- **CompositionLocal scoping:** clamping runs once per pigmented container, not per text node.

---

## 8. Risk Register & Honest Evidence Boundaries

| Risk | Mitigation / status |
|---|---|
| Kotlin compile / Roborazzi golden drift | **Not executed locally** (no JDK, Gradle, Android SDK or emulator in sandbox). Static checks ran on 27 changed Kotlin files: balanced braces, 0 duplicate imports across 1006 Kotlin files, and all subpackage `ClayPigment` imports verified present. Static discovery: `478` tests, `469` pass, **0 assertion failures**, only the 9 pre-existing JVM-wrapper import errors (missing local JDK/Kotlin compiler). CI was **not triggered** per standing instruction. |
| On-device visual balance of pastel saturation and crown highlights | Needs screenshot/device review once CI or a device is available; Roborazzi baselines may need regeneration for intentional multi-colour surfaces. |
| Contrast of decorative `SettingsThemeTokens.*` literals left on a few pigmented controls (status dot colours, toggle) | These are small non-text indicators; semantic status text on pigmented cards is routed through the clamped `cardPalette` instead of raw tokens. |
| `ClayStat` inset + pigment | Supported: `clayStudioMaterial` applies `gradient.brush(pStops)` for inset pigment too, while `pigmentClayFace` is skipped for concave relief. |
| Material selection regression | Pigment is gated on `MgsMaterial.CLAY` at both the surface and material layers; Glass/Hybrid/Neumorphism behaviour is preserved. |
| Physical-device clarity/thermal/stall qualification | Unchanged and still pending; no capture, bitrate, thermal or orientation behaviour was modified in this upgrade. |

---

## 9. Senior Recommendations / Next Steps

1. **Run the Android build + Roborazzi verification when the user authorises CI**, then regenerate any golden images intentionally affected by multi-colour surfaces.
2. **Device visual pass** across all nine StudioPalettes in light and dark, plus Glass/Hybrid/Neumorphism, checking header → destination cards → settings rows → About sheet rhythm against the reference screenshots.
3. **Optional refinement after visual review:** tune `crownAlpha` and butter/coral saturation per palette if pastel pools look too strong on matte-black dark mode; memoise `ClayPigment.stops` only if profiling shows material recomposition cost.
4. Keep `ClayPigment` as the single source of truth for multi-colour clay — do not add per-screen hardcoded RGB pigments.
