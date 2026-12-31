"""Static wiring contracts for the ARCSTREAM-style global UI redesign.

Source checks are NOT Android render approval; they guard that the shared
motion, sheet, three-dot overflow and legal card patterns stay wired and that
legal copy stays byte-for-byte identical to the released version.
"""
import re
import subprocess
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "app" / "src" / "main" / "java" / "com" / "jubersaleem" / "mobilegamingstreamer"


class ArcstreamUiRedesignTest(unittest.TestCase):
    def test_reference_screenshots_preserved(self):
        folder = ROOT / "docs" / "ui" / "reference-design" / "arcstream-20261227"
        shots = sorted(folder.glob("Screenshot_20261227_*_ARCSTREAM.jpg"))
        self.assertEqual(len(shots), 8, "All eight user-provided ARCSTREAM screenshots must be stored")

    def test_shared_global_patterns_exist(self):
        patterns = (APP / "MgsUiPatterns.kt").read_text()
        for symbol in [
            "enum class MgsMotionPattern", "data class MgsMotionConfig",
            "val LocalMgsMotion", "object MgsMotionPrefs",
            "fun Modifier.mgsSurfaceEntrance", "fun mgsExpandTransition",
            "fun MgsBadge(", "fun MgsOnPill(", "fun MgsOverflowButton(",
            "data class MgsMenuEntry", "fun MgsOverflowMenu(",
            "fun MgsSheet(", "fun MgsCardSwitch(", "fun MgsAccordionCard(",
            "fun MgsSwitchPillRow(", "fun MgsInsetInfoRow(",
        ]:
            self.assertIn(symbol, patterns, symbol)
        for pattern in ("CALM", "SPRING", "DEPTH", "SLIDE", "RISE", "FADE"):
            self.assertIn(pattern, patterns)
        self.assertIn("animateDpAsState", patterns)
        self.assertIn("AnimatedVisibility(visible = expanded", patterns)

    def test_motion_is_global_and_persisted(self):
        interaction = (APP / "StudioInteraction.kt").read_text()
        self.assertIn("LocalMgsMotion.current.enabled", interaction)
        self.assertIn("motion.duration(StudioMotionPolicy.PAGE_MS)", interaction)
        popup = (APP / "StudioPopupMotion.kt").read_text()
        self.assertIn("config.duration(StudioMotionPolicy.duration(motion, popup = true))", popup)
        theme = (APP / "AppTheme.kt").read_text()
        self.assertIn("LocalMgsMotion provides currentMotion", theme)
        self.assertIn("LocalMgsMotionUpdater provides updateMotion", theme)
        switch = (APP / "ClayComponents.kt").read_text()
        self.assertIn("val thumbX by animateDpAsState(", switch)
        page = (APP / "MotionSettingsPage.kt").read_text()
        for speed in ("0.75f", "1f", "1.25f", "1.5f"):
            self.assertIn(speed, page)
        self.assertIn("MgsMotionPattern.entries", page)
        self.assertIn("rememberMgsMotionUpdater()", page)

    def test_legal_copy_unchanged_and_parses_ten_sections(self):
        source = (APP / "ProductPages.kt").read_text()
        released = subprocess.check_output(
            ["git", "show", "cd9a8fe:app/src/main/java/com/jubersaleem/mobilegamingstreamer/ProductPages.kt"],
            cwd=ROOT, text=True
        )
        def legal_block(text, name):
            return text.split(f'const val {name} = """', 1)[1].split('"""', 1)[0]
        for name in ("TermsText", "PrivacyText"):
            self.assertEqual(legal_block(released, name), legal_block(source, name), name)
            headings = re.findall(r"^(\d+)\.\s+(.+)$", legal_block(source, name), flags=re.M)
            self.assertEqual(len(headings), 10, name)
            self.assertEqual([int(n) for n, _ in headings], list(range(1, 11)), name)
        self.assertIn("fun parseLegalDocument(body: String): LegalDocument", source)
        self.assertIn("MgsAccordionCard(", source)
        self.assertIn("LegalReaderSheet(", source)

    def test_three_dot_menus_and_section_badges_are_global(self):
        top = (APP / "StudioTopPanel.kt").read_text()
        self.assertIn("MgsOverflowMenu(", top)
        self.assertIn('contentDescription = "App actions"', top)
        self.assertIn("Icons.Rounded.Settings", top)
        self.assertNotIn("Icons.Rounded.MoreHoriz", top)
        neu = (APP / "NeuSky.kt").read_text()
        row = neu.split("fun NeuRowCard(", 1)[1].split("\n    }\n}", 1)[0]
        self.assertIn("overflowEntries: List<MgsMenuEntry>", row)
        self.assertIn("MgsOverflowMenu(", row)
        settings = (APP / "AetherSettingsPage.kt").read_text()
        self.assertIn('badge = "10 SECTIONS"', settings)
        self.assertIn("overflowEntries = listOf(", settings)
        self.assertIn("onMotion: () -> Unit = {}", settings)
        shell = (APP / "AppShell.kt").read_text()
        self.assertIn('const val MOTION = "MOTION"', shell)
        self.assertIn("onMotion = { actions.onPageChange(SettingsRoutes.MOTION) }", shell)
        self.assertIn("onAbout = { actions.onPageChange(\"ABOUT\") }", shell)
        main = (APP / "MainActivity.kt").read_text()
        self.assertIn("SettingsRoutes.MOTION", main)


if __name__ == "__main__":
    unittest.main()
