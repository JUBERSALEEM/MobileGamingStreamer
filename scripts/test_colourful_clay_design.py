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
        self.assertIn(".size(42.dp)\n                .clayMaterial(", neu)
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
        self.assertIn('ClayPageHeader("About",', about)
        self.assertIn("ClaySurface(depth = ClayDepth.Deep, accent = ClayAccent.Primary)", about)
        self.assertIn("ClayIconBadge(Icons.Rounded.PlayArrow, p.primary, p.onPrimary, Modifier.size(60.dp))", about)
        self.assertIn('style = ClayButtonStyle.Filled)', about)
        self.assertIn("ClaySectionLabel(\"Documents\", tone = ClayTone.Info)", about)
        self.assertNotIn("Developer project:", about)
        settings = (APP / "java" / "com/jubersaleem/mobilegamingstreamer/AetherSettingsPage.kt").read_text()
        self.assertIn('ClaySectionLabel("Settings", tone = ClayTone.Accent)', settings)
        self.assertIn("NeuBrandEmblem(tile = 44.dp)", settings)


if __name__ == "__main__":
    unittest.main()
