"""Focused wiring checks, not visual/native rendering proof."""
import pathlib
import unittest
ROOT = pathlib.Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
class DynamicThemeTest(unittest.TestCase):
    def test_startup_inherits_material_and_preserves_validation(self):
        text = (SRC / 'StartupPipelineDialog.kt').read_text()
        self.assertNotIn('ArcOverlayStyle', text)
        self.assertIn('ClaySurface(', text)
        self.assertIn('ClayButton(label=label', text)
        self.assertIn('enabled=problem==null', text)
    def test_overlay_resolves_saved_palette(self):
        text = (SRC / 'overlay/OverlayTheme.kt').read_text()
        self.assertIn('ThemePrefs.decodePalette', text)
        self.assertIn('resolveStudioPalette(choice, darkTheme, material(prefs))', text)
        resolver = (SRC / 'StudioThemeResolver.kt').read_text()
        self.assertIn('referenceNeuPalette(base, studio)', resolver)
        self.assertIn('finish.withMaterial(material)', resolver)
        self.assertNotIn('= ArcOverlayStyle.palette', text)
    def test_listener_has_lifecycle_cleanup(self):
        text = (SRC / 'overlay/FloatingControlService.kt').read_text()
        self.assertIn('bubblePrefs.registerOnSharedPreferenceChangeListener(themeListener)', text)
        self.assertIn('bubblePrefs.unregisterOnSharedPreferenceChangeListener(themeListener)', text)
        self.assertIn('handler.removeCallbacks(themeRefresh)', text)
    def test_clay_uses_the_selected_gradient_direction_and_bounded_dark_depth(self):
        material = (SRC / 'ClayStudioMaterial.kt').read_text()
        directions = (SRC / 'MgsStyle.kt').read_text()
        spec = (SRC / 'ClayEngineSpec.kt').read_text()
        self.assertIn('selectedNeutral -> gradient.balancedBrush(tones.first(), tones.last())', material)
        self.assertIn('fill == palette.primary -> gradient.balancedBrush(palette.primary, palette.safePrimaryGradientEnd())', material)
        self.assertIn('else -> gradient.brush(tones)', material)
        self.assertIn('darkClayConvexFace(shape, bodyBrush, palette.primary)', material)
        self.assertIn('DIAGONAL -> Brush.linearGradient(colors)', directions)
        self.assertIn('VERTICAL -> Brush.verticalGradient(colors)', directions)
        self.assertIn('0 -> 1f; 1 -> 2f; else -> 3f', spec)
        self.assertIn('if (palette.isDark) .16f else .24f', material)

    def test_settings_uses_dynamic_roles(self):
        text = (SRC / 'AetherSettingsPage.kt').read_text()
        self.assertNotIn('NeuSky.', text)
        self.assertIn('.settingsMaterial(', text)
        self.assertIn('incidentPalette.danger', text)

    def test_graphite_default_uses_a_cool_brand_gradient_and_preserves_live_status(self):
        palettes = (SRC / 'StudioPalettes.kt').read_text()
        self.assertIn('if (this == MATTE_BLACK) return matteGraphitePalette(darkTheme)', palettes)
        self.assertIn('Color(0xFF2563EB)', palettes)
        self.assertIn('Color(0xFF5143B9)', palettes)
        self.assertIn('Color(0xFF46C8D8)', palettes)
        self.assertIn('Color(0xFF095A74)', palettes)
        palette_tests = (ROOT / 'app/src/test/java/com/jubersaleem/mobilegamingstreamer/StudioPaletteTest.kt').read_text()
        self.assertIn('live status remains semantic green', palette_tests)
        self.assertIn('primaryDeep = Color(0xFF5143B9)', palettes)
        self.assertIn('studio: StudioPalette = StudioPalette.MATTE_BLACK', (SRC / 'AppTheme.kt').read_text())
        self.assertIn('studioPalette: StudioPalette = StudioPalette.MATTE_BLACK', (SRC / 'AppShell.kt').read_text())
        backdrop = (SRC / 'StudioBackdrop.kt').read_text()
        self.assertIn('GlassEngineSpec.ELECTRIC_BLUE_ARGB', backdrop)
        self.assertIn('GlassEngineSpec.CYAN_ARGB', backdrop)
        self.assertIn('GlassEngineSpec.INDIGO_ARGB', backdrop)
        self.assertNotIn('0xFFF2A45C', backdrop)
        self.assertNotIn('0xFFD96CEB', backdrop)
        gradient = (SRC / 'ClayStudioMaterial.kt').read_text()
        self.assertIn('gradient.balancedBrush(palette.primary, palette.safePrimaryGradientEnd())', gradient)
        settings = (SRC / 'AetherSettingsPage.kt').read_text()
        self.assertIn('StudioPalette.MATTE_BLACK -> Color(0xFF2563EB)', settings)
if __name__ == '__main__': unittest.main()
