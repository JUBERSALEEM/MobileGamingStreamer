"""Static wiring guards for halo-clamped pixel crispness on every broadcast path."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
CAP = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'
DEST = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/destinations'


class PixelClarityWiring(unittest.TestCase):
    def test_pure_kernel_matches_gpu_shader_constants(self):
        kernel = (CAP / 'PixelClarity.kt').read_text()
        for token in ('UNSHARP_STRENGTH = 0.45f', 'RADIUS_OUTPUT_PX = 1.5f',
                      'LUMA_DELTA_CLAMP = 0.06f', 'fun texelStep(', 'fun lumaCorrection(',
                      'fun sharpnessFloor(', 'fun texelStep(outputPixels: Int, uvSpan: Float): Float'):
            self.assertIn(token, kernel)

    def test_independent_output_draw_applies_output_pixel_unsharp(self):
        gl = (CAP / 'OutputGlProgram.kt').read_text()
        for token in ('uniform vec2 uTexel;', 'uniform float uClarity;',
                      'PixelClarity.texelStep(destWidth, cropRight - cropLeft)',
                      'PixelClarity.texelStep(destHeight, cropBottom - cropTop)',
                      'PixelClarity.UNSHARP_STRENGTH', 'float raw = (l0 - (l1 + l2 + l3 + l4) * 0.25) * uClarity;',
                      'float delta = raw / (1.0 + abs(raw) / 0.06);',
                      'private val applyClarity: Boolean = true',
                      'if (applyClarity && destWidth > 0 && destHeight > 0)',
                      '#ifdef GL_FRAGMENT_PRECISION_HIGH'):
            self.assertIn(token, gl)

    def test_shared_scene_compositor_sharpens_only_screen_oes_draws(self):
        direct = (CAP / 'DirectSceneGlRenderer.kt').read_text()
        for token in ('val clarityUniforms = if (oes)', 'val clarityPass = if (oes)',
                      'if (blurX == 0f && blurY == 0f) PixelClarity.UNSHARP_STRENGTH',
                      'PixelClarity.texelStep(drawnWidth, uvWidth)',
                      'PixelClarity.texelStep(drawnHeight, uvHeight)',
                      'float raw = (l0 - (l1 + l2 + l3 + l4) * 0.25) * clarity;',
                      'float delta = raw / (1.0 + abs(raw) / 0.06);',
                      '#ifdef GL_FRAGMENT_PRECISION_HIGH'):
            self.assertIn(token, direct)

    def test_single_pass_smooth_clamp_avoids_double_unsharp_halo_overshoot(self):
        ceiling = 0.06
        strength = 0.45
        # High-contrast edge: bright thin line on a dark game background.
        center, neighbors = 0.95, [0.15, 0.15, 0.15, 0.15]
        raw = (center - sum(neighbors) / 4.0) * strength
        single = raw / (1.0 + abs(raw) / ceiling)
        hard_clipped = max(-ceiling, min(ceiling, raw))
        # Old double pass: compositor then downstream EnhancedSdrFilterRender.
        after_first = min(1.0, center + hard_clipped)
        second_raw = (after_first - sum(neighbors) / 4.0) * strength
        double = hard_clipped + max(-0.08, min(0.08, second_raw)) * 0.35
        self.assertLess(abs(single), ceiling)
        self.assertGreater(abs(double), ceiling)   # halo overshoot that feeds DCT ringing
        self.assertGreater(abs(hard_clipped - raw), 0.2)  # abrupt flat-top step
        # Smooth saturation stays strictly monotonic (no flat-top halo step).
        saturate = lambda x: x / (1.0 + abs(x) / ceiling)
        values = [saturate(x) for x in (0.01, 0.05, 0.1, 0.3, 0.8)]
        self.assertEqual(values, sorted(values))
        self.assertEqual(len(set(values)), len(values))
        self.assertTrue(all(abs(v) < ceiling for v in values))

    def test_single_pass_clarity_contract_has_no_double_unsharp(self):
        surface = (CAP / 'IsolatedEncoderSurface.kt').read_text()
        self.assertIn('OutputGlProgram(false, applyClarity = false)', surface)
        service = (CAP / 'RtmpBroadcastService.kt').read_text()
        for token in ('val graded = VisualQualityPolicy.usesFilter(mode, custom)',
                      'val compositorHasClarity =',
                      'activeVideoSource is com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource',
                      'if (compositorHasClarity) 0f',
                      'PixelClarity.sharpnessFloor(settings.sharpness)',
                      'if (!graded && applied.sharpness == 0f)',
                      'gl.addFilter(filter)', 'gl.setFilter(0, filter)', 'if (visualFilterInstalled)'):
            self.assertIn(token, service)

    def test_bitrate_ceiling_is_unchanged(self):
        policy = (CAP / 'BitratePolicy.kt').read_text()
        self.assertIn('const val GLOBAL_MAX_BPS = 25_000_000', policy)
        self.assertIn('const val MAX_VIDEO_KBPS = 25_000', (DEST / 'DestinationProfile.kt').read_text())


if __name__ == '__main__':
    unittest.main()
