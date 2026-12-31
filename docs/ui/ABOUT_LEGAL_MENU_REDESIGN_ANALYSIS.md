# About / Legal / Overflow Menu Redesign — Senior Analysis & Implementation

Status: **IMPLEMENTED (source + static checks); Android render/compile verification pending CI authorization**
Branch: `arena/5d8f3871-mobilegamingstreamer` (base `cd9a8fe`, `0.5.87`/98)
Scope: **core_global** — About sheet, Legal accordion/reader sheets, global three-dot overflow list popup, global animated switch + motion settings/animation.

## 1. Reference evidence
- Linked `https://github.com/JUBERSALEEM/ARCSTREAM/commits/arena/57e254bc-arcstream/` is **not accessible** from this session (public HTML 404, `codeload` 404, API 403; `gh repo list JUBERSALEEM` exposes only `Proglass` and `MobileGamingStreamer`).
- User attached **8 ARCSTREAM screenshots** (27 Dec 2026, v0.2.42 · Claymorphism), preserved at `docs/ui/reference-design/arcstream-20261227/`:
  1. `135003` Settings + top-right three-dot ACTIONS popup (Add destination, Motion ON, Stream keys, About ARCSTREAM) and per-row "..." buttons + badges (`120 HZ`, `MEASURED`, `10 SECTIONS`, `V0.2.42`).
  2. `135011` About bottom sheet top: grabber, ABOUT eyebrow, version pill, pink hero with 6 tiles, OUR APPROACH rows, "Done · or swipe down".
  3. `135016` About sheet bottom: Built in the open row, disclaimer, DOCUMENTS (`10 SECTIONS` badges), DEVELOPED BY card with BUILT / LAST UPDATED inset rows.
  4. `135025` Legal sheet: LEGAL · date eyebrow, APP/VERSION/SECTIONS chips, "Read on this device" bar, Contents row, numbered pastel section cards with `READ >` and inline body preview.
  5. `135030`, `135034`, `135037` Paged section reader sheet: section number badge, title, `N / 10` pill, X close, full body, `<` / `✓ Done` / `>` navigation.
  6. `135158` Motion settings: global Animations switch, 6 motion patterns (Calm/Spring/Depth/Slide/Rise/Fade), speed selector (0.75x/1x/1.25x/1.5x).

## 2. Baseline MGS findings (before redesign)
| Concern | Original code | Gap |
|---|---|---|
| About | `ProductPages.kt:48` `ClayPageHeader` + deep coral hero + 6 `AboutInfoTile`s + 3 `AboutApproachRow`s + developer card + 2 `ClayMenuRow`s | Flat stacked page, no ARCSTREAM sheet hierarchy or section-count badges |
| Legal | `ProductPages.kt:177` one `ClaySurface` + single `Text(body)` | Wall of text; 10 numbered sections in both `TermsText` and `PrivacyText` unused as structure |
| Switch | `ClayComponents.kt:374` `ClaySwitch` 54×30 track, `offset` snap | No animated thumb slide, no card open/close switch |
| Overflow | `StudioTopPanel.kt:64` `MoreHoriz` + unanchored 2-pill `Popup` | Not vertical three-dot, not anchored, not shared with settings rows |

## 3. Implementation map
| Phase | Files | What changed |
|---|---|---|
| A · Global motion + primitives | `MgsUiPatterns.kt` (new), `StudioInteraction.kt`, `StudioPopupMotion.kt`, `AppTheme.kt`, `ClayComponents.kt` | `MgsMotionPattern` (6 patterns), `MgsMotionConfig`, `MgsMotionPrefs` (SharedPreferences), `LocalMgsMotion`/`LocalMgsMotionUpdater` in `MgsTheme`; pattern-aware `mgsSurfaceEntrance`, `mgsExpandTransition`; `MgsSheet`, `MgsOverflowMenu`, `MgsMenuEntry`, `MgsBadge`, `MgsOnPill`, `MgsCardSwitch`, `MgsAccordionCard`, `MgsSwitchPillRow`, `MgsInsetInfoRow`; animated `ClaySwitch` thumb + `ClayPageHeader(trailing)` + `ClayMenuRow(badge, overflowEntries)`. |
| B · About + Legal | `ProductPages.kt` | `AboutPage` and `LegalPage` now use `MgsSheet` (grabber, version pill, close X, Done pill, swipe-down dismiss); pink Blush hero with 6 tiles, approach rows, disclaimer, document rows with `10 SECTIONS`, developer card with inset rows. `parseLegalDocument` splits `TermsText`/`PrivacyText` into preamble + 10 numbered sections; each `MgsAccordionCard` has an animated open/close switch and READ action; Contents row expands/collapses all; `LegalReaderSheet` gives paged `N / 10` prev/Done/next reading. Legal copy byte-for-byte unchanged. Privacy `CLEAR LOCAL CRASH HISTORY` + confirmation preserved. |
| C · Three-dot menus globally | `StudioTopPanel.kt`, `NeuSky.kt`, `AetherSettingsPage.kt`, `AppShell.kt`, `MainActivity.kt` | `MoreHoriz` replaced by `MgsOverflowMenu` (`MoreVert`, ACTIONS eyebrow, icon/pill list with ON badges); `NeuRowCard` and `ClayMenuRow` accept `badge` + `overflowEntries`; Settings Legal & Info rows show `10 SECTIONS` / build badge + three-dot ACTIONS popup; new `SettingsRoutes.MOTION` route and back handling. |
| D · Motion settings + tests | `MotionSettingsPage.kt` (new), `scripts/test_arcstream_ui_redesign.py`, `app/src/test/.../LegalDocumentParserTest.kt` | Global Animations switch, 6 pattern cards with animated preview bars, 4 speed options, three-dot reset/pause menu; static wiring contract + JVM parser/motion unit tests. Updated two legacy static pins (`test_colourful_clay_design.py`, `test_studio_polish.py`) to match the intentional redesign. |

## 4. Verification performed
- `python3 -m unittest discover -s scripts -p 'test_*.py' -q`: **488 tests, 0 assertion failures** (9 pre-existing JVM-wrapper import errors because no local JDK/Gradle).
- `python3 scripts/test_arcstream_ui_redesign.py -v`: **5/5 OK** (including byte-for-byte legal copy check vs `cd9a8fe`).
- `python3 scripts/test_ci_toolchain_consistency.py`: **8/8 OK**; `scripts/check_duplicate_imports.py`: **1014 Kotlin files, 0 duplicate imports**; brace/paren balance OK on all new/edited files.

## 5. Remaining verification (requires CI/device authorization)
- Kotlin/Compose compile + Robolectric tests via CI (`./gradlew ...`) — **not run** without explicit user request.
- On-device visual/interaction pass against the 8 ARCSTREAM screenshots (sheet gesture dismissal, popup anchoring, accordion animation, motion pattern/speed).
