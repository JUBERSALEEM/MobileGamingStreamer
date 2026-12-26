"""Reference redesign contracts. Source checks are NOT Android render approval."""
import re
import unittest
from pathlib import Path
ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'

class ReferenceRedesignTest(unittest.TestCase):
    def test_clay_volume_and_centered_control_labels(self):
        paint = (APP/'ClayStudioMaterial.kt').read_text()
        self.assertIn('selectedNeutral -> gradient.balancedBrush(tones.first(), tones.last())', paint)
        self.assertIn('fill == palette.primary -> gradient.balancedBrush(palette.primary, palette.safePrimaryGradientEnd())', paint)
        self.assertIn('else -> gradient.brush(tones)', paint)
        self.assertIn('VERTICAL -> Brush.verticalGradient(colors)', (APP/'MgsStyle.kt').read_text())
        self.assertIn('DIAGONAL -> Brush.linearGradient(colors)', (APP/'MgsStyle.kt').read_text())
        self.assertIn('offset = DpOffset(0.dp, 0.dp)', paint)
        self.assertIn('ClayRank.Card -> 8f', paint)
        self.assertIn('recipe.pressure * .55f', paint)
        self.assertIn('recipe.bevelDp * 2f', paint)
        self.assertIn('darkClayConvexFace(shape, bodyBrush, palette.primary)', paint)
        self.assertIn('Brush.radialGradient(', paint)
        self.assertIn('clipPath(clip)', paint)
        self.assertNotIn('matteClayTexture', paint)
        self.assertNotIn('quadraticTo(', paint)
        self.assertNotIn('drawCircle(', paint)
        controls = (APP/'ClayComponents.kt').read_text()
        button = controls.split('fun ClayButton(')[1].split('fun ClayTextField(')[0]
        self.assertIn('Modifier.weight(1f, fill = false)', button)
        self.assertIn('maxLines = 2', button)
        self.assertIn('TextAlign.Center', button)
        self.assertIn('minimumInteractiveComponentSize()', button)
        self.assertLess(button.index('.clickable('), button.index('.minimumInteractiveComponentSize()'))
        self.assertIn('if (glass) 40.dp else 48.dp', button)
        options = controls.split('fun ClayOptionGroup(')[1].split('fun ClayToggleRow(')[0]
        self.assertIn('TextAlign.Center', options)
        self.assertIn('maxLines = 2', options)

    def test_fields_have_one_surface_owner_and_no_material_outline(self):
        controls = (APP/'ClayComponents.kt').read_text()
        field = controls.split('fun ClayTextField(')[1].split('fun ClayOptionGroup(')[0]
        self.assertIn('TextField(', field)
        self.assertNotIn('OutlinedTextField(', field)
        self.assertIn('modifier.then(fieldSurface)', field)
        for state in ('focused', 'unfocused', 'disabled', 'error'):
            self.assertIn(state + 'ContainerColor = Color.Transparent', field)
            self.assertIn(state + 'IndicatorColor = Color.Transparent', field)
        self.assertIn('MgsSurfaceState(focused = focused)', field)
        sky = (APP/'NeuSky.kt').read_text()
        self.assertEqual(sky.count('background(SettingsThemeTokens.raisedBrush, shape)'), 1)
        self.assertIn('private fun Modifier.legacyNeuWash', sky)
        home = (APP/'studio/SceneStudioHome.kt').read_text()
        self.assertNotIn('StudioPlate(lavender, inner = true)', home)
        self.assertNotIn('StudioPlate(blue, Modifier.fillMaxWidth(), inner = true)', home)

    def test_liquid_glass_has_one_ambient_field_and_pill_controls(self):
        renderer = (APP/'GlassMaterial.kt').read_text()
        self.assertNotIn('GlassEngineSpec.LIGHT_PINK_ARGB', renderer)
        self.assertNotIn('GlassEngineSpec.LIGHT_CYAN_ARGB', renderer)
        self.assertIn('palette.highlight.copy(alpha = optics.plateAlpha)', renderer)
        self.assertIn('coords.positionInWindow()', renderer)
        self.assertIn('Build.VERSION.SDK_INT >= 31', renderer)
        controls = (APP/'ClayComponents.kt').read_text()
        self.assertIn('if (glass) RoundedCornerShape(50)', controls)
        self.assertIn('if (glass) Modifier.widthIn(max = 180.dp)', controls)
        shell = (APP/'AppShell.kt').read_text()
        self.assertIn('if (liquidGlass) 16.dp else 18.compactSpace', shell)

    def test_liquid_glass_default_palette_contrast(self):
        source = (APP/'GlassReferencePalette.kt').read_text()
        def luminance(hex_value):
            channels = [int(hex_value[i:i+2], 16)/255 for i in (0,2,4)]
            return sum((c/12.92 if c <= .04045 else ((c+.055)/1.055)**2.4)*w
                       for c,w in zip(channels, (.2126,.7152,.0722)))
        for mode in source.split(') else base.copy('):
            colors = dict(re.findall(r'(\w+) = Color\(0xFF([0-9A-F]{6})\)', mode))
            for ink in ('text', 'muted', 'primaryInk'):
                for body in ('background', 'surface', 'inset'):
                    a,b = sorted((luminance(colors[ink]), luminance(colors[body])))
                    self.assertGreaterEqual((b+.05)/(a+.05), 4.5, (ink, body))
            a,b = sorted((luminance(colors['primary']), luminance(colors.get('onPrimary', 'FFFFFF'))))
            self.assertGreaterEqual((b+.05)/(a+.05), 4.5)

    def test_glass_refraction_stays_in_edge_band_behind_content(self):
        renderer = (APP/'GlassMaterial.kt').read_text()
        self.assertIn('clipPath(innerPath, clipOp = ClipOp.Difference)', renderer)
        self.assertIn('GlassEngineSpec.EDGE_REFRACTION_SCALE', renderer)
        self.assertIn('blurLayer.renderEffect = blur', renderer)
        self.assertNotIn('drawPath(innerPath, brush = edgeReflection', renderer)  # single outer contour
        self.assertIn('val softDrop = (4 downTo 1)', renderer)
        self.assertNotIn('.62f else optics.fillAlpha', renderer)
        self.assertNotIn('drawWithContent', renderer)
        backdrop = (APP/'StudioBackdrop.kt').read_text()
        self.assertIn('cubicTo(', backdrop)
        home = (APP/'studio/SceneStudioHome.kt').read_text()
        self.assertIn('if (inner) 24.dp else 32.dp', home)

    def test_scene_uses_host_skin_without_replacing_model(self):
        source = (APP/'studio/ReferenceSceneStudio.kt').read_text()
        self.assertIn('LocalSceneSurfaceSkin provides sceneSkin', source)
        self.assertIn('Modifier.clayMaterial(hostPalette', source)
        self.assertIn('drawMgsRootBackground(hostPalette, size, hostBackdropStyle, hostBackdropBrush)', source)
        self.assertIn('color = Color.Transparent', source)
        components = (ROOT/'scene-engine/src/main/java/com/arcstream/studio/ui/components/NeumorphicComponents.kt').read_text()
        self.assertIn('hostSkin?.invoke(effectiveShape, false, pressProgress)', components)
        self.assertIn('hostSkin?.invoke(shape, true, wellPress)', components)
        self.assertIn('if (hostSkin == null) Modifier.border', components)

    def test_scene_home_no_longer_repaints_theme(self):
        source = (APP/'studio/SceneStudioHome.kt').read_text()
        self.assertIn('val blue = p.surface', source)
        self.assertNotIn('p.copy(surface = Color(', source)
        self.assertNotRegex(source, r'fontSize = [789]\.compactSp')
        self.assertIn('.heightIn(min = 48.dp)', source)

    def test_scene_grid_adapts_without_losing_actions(self):
        source = (APP/'studio/SceneStudioHome.kt').read_text()
        self.assertIn('maxWidth >= 300.dp && fontScale < 1.3f', source)
        self.assertIn('scenes.chunked(columns)', source)
        self.assertLess(source.index('item("scene_collection")'), source.index('item("sound_channels")'))
        self.assertLess(source.index('item("sound_channels")'), source.index('item("live_canvas")'))
        self.assertIn('SourceMixControls()', source)
        self.assertIn('key(entry.id)', source)
        for action in ('onEdit(entry.id)', 'onSelect(entry.id)', 'onRename(entry.id)',
                       'onCopy(entry.id)', 'onDelete(entry.id)', 'onTake(entry.id)'):
            self.assertIn(action, source)

    def test_header_readable_in_compact_mode(self):
        source = (APP/'StudioTopPanel.kt').read_text()
        self.assertNotIn('if (compact) 7.sp', source)
        self.assertIn('fontSize = 11.sp', source)
        self.assertNotIn('Modifier.size(46.dp)', source)

    def test_one_font_geometry_across_materials(self):
        source = (APP/'StudioTypography.kt').read_text()
        self.assertIn('val family = StudioInter', source)
        self.assertNotIn('if (material == MgsMaterial.CLAY) StudioNunito', source)

    def test_neu_reference_ink_contrast_is_not_sacrificed(self):
        source = (APP/'NeuReferencePalette.kt').read_text()
        dark, light = source.split(') else base.copy(')
        def luminance(hex_value):
            channels = [int(hex_value[i:i+2], 16)/255 for i in (0,2,4)]
            linear = [c/12.92 if c <= .04045 else ((c+.055)/1.055)**2.4 for c in channels]
            return sum(c*w for c,w in zip(linear, (.2126,.7152,.0722)))
        for mode in (dark, light):
            colors = dict(re.findall(r'(\w+) = Color\(0xFF([0-9A-F]{6})\)', mode))
            for ink in ('text','muted','primaryInk'):
                for body in ('background','surface','inset'):
                    a,b = sorted((luminance(colors[ink]),luminance(colors[body])))
                    self.assertGreaterEqual((b+.05)/(a+.05),4.5,(ink,body))

    def test_reference_navigation_and_shared_wallpaper(self):
        shell = (APP/'AppShell.kt').read_text()
        for route, label in [('STREAM','Live'), ('SCENES','Studio'), ('ACCOUNTS','Account'),
                             ('OUTPUT_ENGINEERING','Encoder'), ('DIAGNOSTICS','Telemetry')]:
            self.assertIn('ClayNavItem("'+route+'", "'+label+'"', shell)
        self.assertIn('onMaterial = actions.onMaterialChange', shell)
        home = (APP/'studio/SceneStudioHome.kt').read_text()
        self.assertIn('drawMgsRootBackground(p, size, backdropStyle, backdropBrush)', home)
        header = (APP/'StudioTopPanel.kt').read_text()
        self.assertIn('maxWidth < 360.dp || fontScale >= 1.3f', header)
        self.assertIn('Role.Tab', header)
        self.assertIn('heightIn(min = 48.dp)', header)

    def test_floating_font_is_initialized_before_dependent_fields(self):
        source = (APP/'overlay/LiveDashboardView.kt').read_text()
        self.assertLess(source.index('private val studioTypography = OverlayTypography(context)'),
                        source.index('private val statusView'))
        glass = (APP/'GlassMaterial.kt').read_text()
        self.assertIn('fill == palette.success', glass)
        self.assertIn('fill == Color.White', glass)
        self.assertIn('action || semantic', glass)
        shell = (APP/'AppShell.kt').read_text()
        self.assertNotIn('qualityContent = if (palette.material', shell)

    def test_native_hud_preserves_opaque_readability_and_neu_body(self):
        source = (APP/'overlay/OverlayStudioDrawable.kt').read_text()
        self.assertIn('if (glass) 0.94f else 1f',source)
        self.assertIn('else if (neu) palette.surface',source)
        self.assertIn('setStroke(if (neu) 0',source)

if __name__ == '__main__':
    unittest.main()
