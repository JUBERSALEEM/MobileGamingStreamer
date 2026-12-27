"""Static wiring contracts for the colourful circular clay design system.

No generated images, no GitHub links in app UI, circular icon orbs, and every
colour role resolved from the active MgsPalette rather than hardcoded RGB.
"""

import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
APP = ROOT / "app" / "src" / "main"


class ColourfulClayDesignTest(unittest.TestCase):
    def test_no_generated_images_or_mockups_in_app_or_repo_root(self):
        # Pre-existing docs/ui/reference-design screenshots are historical audit
        # evidence, not app code or generated assets.
        app_images = [p for p in (ROOT / "app").rglob("*")
                      if p.suffix.lower() in {".png", ".jpg", ".jpeg", ".webp"}]
        self.assertEqual(app_images, [], f"Raster images in app sources/resources: {app_images}")
        self.assertFalse((ROOT / "mockups").exists(), "mockups/ directory must stay out of the repo")
        self.assertIn("Never include generated or AI-produced images", (ROOT / "AGENTS.md").read_text())
        self.assertIn("mockups/", (ROOT / ".gitignore").read_text())
        self.assertIn("*.[pP][nN][gG]", (ROOT / ".gitignore").read_text())

    def test_no_github_links_in_app_ui_or_legal_copy(self):
        sources = list((APP / "java").rglob("*.kt")) + list((APP / "res" / "values").rglob("*.xml"))
        hits = [f"{p}: {line.strip()}" for p in sources
                for line in p.read_text().splitlines()
                if "github.com" in line.lower()]
        self.assertEqual(hits, [], f"GitHub links still in app: {hits}")
        # Font license attribution is a legal obligation, not an in-app link.
        licenses = (APP / "res" / "raw" / "studio_font_licenses.txt").read_text()
        self.assertIn("github.com", licenses)

    def test_icon_orbs_are_circular(self):
        components = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/ClayComponents.kt").read_text()
        badge = components.split("fun ClayIconBadge(", 1)[1].split("\n}", 1)[0]
        icon_button = components.split("fun ClayIconButton(", 1)[1].split("\n}", 1)[0]
        menu_row = components.split("fun ClayMenuRow(", 1)[1].split("\n}", 1)[0]
        for name, block in [("ClayIconBadge", badge), ("ClayIconButton", icon_button), ("ClayMenuRow", menu_row)]:
            self.assertIn("CircleShape", block, name)
            self.assertNotIn("RoundedCornerShape(1", block, name)
        top = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/StudioTopPanel.kt").read_text()
        self.assertIn(".size(34.dp)\n                .clayMaterial(p, CircleShape, p.primarySoft", top)
        neu = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/NeuSky.kt").read_text()
        self.assertIn("CircleShape", neu.split("fun NeuRowCard(", 1)[1].split("\n}", 1)[0])
        self.assertIn("fun NeuBrandEmblem(modifier: Modifier = Modifier, tile: Dp = 44.dp)", neu)
        settings = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/AetherSettingsPage.kt").read_text()
        well = settings.split("private fun NeuIconWellButton(", 1)[1].split("\n}", 1)[0]
        self.assertIn("CircleShape", well)

    def test_colour_roles_come_from_palette(self):
        accent = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/ClayAccent.kt").read_text()
        self.assertIn("enum class ClayAccent", accent)
        for token in ["p.primarySoft", "p.primaryInk", "p.primary", "p.accentSoft",
                      "p.accentDeep", "p.accent", "p.successSoft", "p.successDeep",
                      "p.warningSoft", "p.warningDeep", "p.dangerSoft", "p.dangerDeep"]:
            self.assertIn(token, accent)
        self.assertIsNone(re.search(r"Color\(0xFF[0-9A-Fa-f]{6}\)", accent), "No hardcoded pigment in ClayAccent")

    def test_dark_clay_and_backdrop_use_selected_palette(self):
        material = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/ClayMaterial.kt").read_text()
        self.assertIn("style.plateRichness * .18f", material)
        studio = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/ClayStudioMaterial.kt").read_text()
        self.assertIn("darkClayConvexFace(shape, bodyBrush, palette.primary)", studio)
        self.assertIn("accent.copy(alpha = .065f)", studio)
        backdrop = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/StudioBackdrop.kt").read_text()
        pool = backdrop.split("val colours = listOf(", 1)[1].split("\n    )", 1)[0]
        for token in ["p.primary", "p.accent", "p.secondary"]:
            self.assertIn(token, pool)

    def test_about_and_settings_use_colourful_shared_components(self):
        about = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/ProductPages.kt").read_text()
        # ARCSTREAM-style About sheet, legal accordion cards and paged reader.
        self.assertIn('eyebrow = "ABOUT"', about)
        self.assertIn('title = "Built for mobile gamers who stream"', about)
        self.assertIn("ClaySurface(\n            depth = ClayDepth.Deep,\n            pigment = ClayPigment.Blush,", about)
        self.assertIn('badge = "10 SECTIONS"', about)
        self.assertIn("ClaySectionLabel(\"Documents\", tone = ClayTone.Info)", about)
        self.assertIn("MgsAccordionCard(", about)
        self.assertIn("parseLegalDocument(", about)
        self.assertNotIn("Developer project:", about)
        settings = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/AetherSettingsPage.kt").read_text()
        self.assertIn('ClaySectionLabel("Settings", tone = ClayTone.Accent)', settings)
        self.assertIn("NeuBrandEmblem(tile = 44.dp)", settings)
        self.assertIn("pigment = ClayPigment.forCard(destIndex)", settings)

    def test_multicolour_pigment_engine_is_wired(self):
        kernel = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/ClayPigment.kt").read_text()
        for pigment in ["Coral", "Blush", "Lavender", "Butter", "Sky", "Mint"]:
            self.assertIn(pigment, kernel)
        self.assertIn("fun forCard(index: Int): ClayPigment", kernel)
        self.assertIn("internal fun MgsPalette.forPigment(pigment: ClayPigment): MgsPalette", kernel)
        self.assertIn("readableInk(c, text, backs)", kernel)
        self.assertIn("fun badgeFill(p: MgsPalette): Color", kernel)
        self.assertIn("fun badgeInk(p: MgsPalette): Color", kernel)
        studio = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/ClayStudioMaterial.kt").read_text()
        self.assertIn("pigment: ClayPigment? = null", studio)
        self.assertIn("result.pigmentClayFace(shape, bodyBrush, pStops.last(), if (palette.isDark) .10f else .28f)", studio)
        material = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/ClayMaterial.kt").read_text()
        self.assertIn("style.gradient, neutral, pigment", material)
        theme = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/AppTheme.kt").read_text()
        self.assertIn("pigment: ClayPigment? = null", theme)
        self.assertIn("LocalMgsPalette provides contentPalette", theme)
        backdrop = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/StudioBackdrop.kt").read_text()
        self.assertIn("ClayPigment.Lavender", backdrop)
        self.assertIn("Color(0xFFF7F4FD)", backdrop)
        # Multi-colour per-card assignment across the app's primary screens.
        page_dir = APP / "java" / "com/jubersaleem/mobilegamingstreamer"
        pigmented_pages = [
            "ProductPages.kt", "AetherSettingsPage.kt", "StreamControlCentre.kt",
            "StudioPages.kt", "DiagnosticsPage.kt", "AdvancedSettingsPage.kt",
            "AsiControlCenterPage.kt", "BroadcastManagerPage.kt", "AppearancePage.kt",
            "NeuSky.kt", "studio/accounts/AccountsPage.kt",
        ]
        for rel in pigmented_pages:
            self.assertIn("ClayPigment", (page_dir / rel).read_text(), rel)

    def test_every_nested_card_row_and_tile_has_its_own_pigment(self):
        # The reference screenshots put a distinct pastel hue on every inner
        # row/tile, not only on the outer card. Guard every shared nested
        # component call site so neutral inner surfaces cannot creep back.
        kernel = list((APP / "java").rglob("*.kt"))
        for name in ["ClayKeyValueRow", "ClayStat", "ClayInstrumentBay",
                     "ClayToggleRow", "ClayMenuRow", "NeuSwatchPill"]:
            calls = []
            for path in kernel:
                text = path.read_text()
                index = 0
                while True:
                    start = text.find(name + "(", index)
                    if start < 0:
                        break
                    if start > 0 and text[start - 1].isalpha():
                        index = start + 1
                        continue
                    depth = 1
                    cursor = start + len(name) + 1
                    while cursor < len(text) and depth > 0:
                        if text[cursor] == "(":
                            depth += 1
                        elif text[cursor] == ")":
                            depth -= 1
                        cursor += 1
                    calls.append((path.name, text[start + len(name) + 1:cursor - 1]))
                    index = cursor
            self.assertTrue(calls, name)
            unpigmented = [file for file, body in calls if "pigment" not in body]
            self.assertEqual(unpigmented, [], f"{name} calls without pigment: {unpigmented}")
        # Every segmented option gets its own hue from the six-colour cycle.
        components = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/ClayComponents.kt").read_text()
        self.assertIn("ClayPigment.forCard(options.indexOf(option).coerceAtLeast(0))", components)
        # Destination rows inside the Stream routing card are also per-item pigmented.
        stream = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/StreamControlCentre.kt").read_text()
        self.assertIn("destinations.forEachIndexed { destIndex, dest ->", stream)
        self.assertIn("val rowPigment = ClayPigment.forCard(destIndex + 1)", stream)

    def test_shared_symbols_and_imports_are_resolvable(self):
        # Regression guard for Kotlin compile errors that static string checks
        # previously missed: enum values, root-package imports and Brush/Color.
        components = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/ClayComponents.kt").read_text()
        tone_enum = components.split("enum class ClayTone {", 1)[1].split("}", 1)[0]
        for tone in set(re.findall(r"ClayTone\.([A-Z][A-Za-z0-9_]*)", "\n".join(
                p.read_text() for p in (APP / "java").rglob("*.kt")))):
            self.assertIn(tone, tone_enum, f"ClayTone.{tone} is not declared")
        self.assertIn("ClayTone.Info -> ClayAccent.Info",
                      (APP / "java" / "com/jubersaleem/mobilegamingstreamer/ClayAccent.kt").read_text())
        self.assertIn("ClayTone.Info -> p.accentDeep", components)
        for rel, symbol in [
            ("ProductPages.kt", "import androidx.compose.foundation.layout.Box"),
            ("studio/home/ScenesHomeScreen.kt", "import com.jubersaleem.mobilegamingstreamer.ClayAccent"),
            ("studio/accounts/AccountsPage.kt", "import com.jubersaleem.mobilegamingstreamer.ClayAccent"),
            ("studio/chat/ChatStatusPanel.kt", "import com.jubersaleem.mobilegamingstreamer.ClayPigment"),
        ]:
            self.assertIn(symbol, (APP / "java" / "com/jubersaleem/mobilegamingstreamer" / rel).read_text(), rel)
        backdrop = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/StudioBackdrop.kt").read_text()
        self.assertIn("drawRect(pageBrush, size = extent)", backdrop)
        self.assertIn("drawRect(Color(0xFFF7F4FD).copy(alpha = .55f), size = extent)", backdrop)
        self.assertIn("import com.jubersaleem.mobilegamingstreamer.forPigment",
                      (APP / "java" / "com/jubersaleem/mobilegamingstreamer/product/OrientationLanesCard.kt").read_text())
        self.assertIn("pigment = ClayPigment.forCard(swatchIndex + 2),\n                                onClick =",
                      (APP / "java" / "com/jubersaleem/mobilegamingstreamer/AetherSettingsPage.kt").read_text())


if __name__ == "__main__":
    unittest.main()
