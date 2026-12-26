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
                      'fun sharpnessFloor('):
            self.assertIn(token, kernel)

    def test_independent_output_draw_applies_output_pixel_unsharp(self):
        gl = (CAP / 'OutputGlProgram.kt').read_text()
        for token in ('uniform vec2 uTexel;', 'uniform float uClarity;',
                      'PixelClarity.texelStep(destWidth)', 'PixelClarity.texelStep(destHeight)',
                      'PixelClarity.UNSHARP_STRENGTH', 'clamp((l0 - (l1 + l2 + l3 + l4) * 0.25) * uClarity, -0.06, 0.06)',
                      '#ifdef GL_FRAGMENT_PRECISION_HIGH'):
            self.assertIn(token, gl)

    def test_shared_scene_compositor_sharpens_only_screen_oes_draws(self):
        direct = (CAP / 'DirectSceneGlRenderer.kt').read_text()
        for token in ('val clarityUniforms = if (oes)', 'val clarityPass = if (oes)',
                      'if (blurX == 0f && blurY == 0f) PixelClarity.UNSHARP_STRENGTH',
                      'PixelClarity.texelStep(width)', 'PixelClarity.texelStep(height)',
                      'clamp((l0 - (l1 + l2 + l3 + l4) * 0.25) * clarity, -0.06, 0.06)',
                      '#ifdef GL_FRAGMENT_PRECISION_HIGH'):
            self.assertIn(token, direct)

    def test_classic_display_installs_clarity_floor_even_in_standard(self):
        service = (CAP / 'RtmpBroadcastService.kt').read_text()
        for token in ('val graded = VisualQualityPolicy.usesFilter(mode, custom)',
                      'VisualQualitySettings(sharpness = PixelClarity.UNSHARP_STRENGTH)',
                      'PixelClarity.sharpnessFloor(settings.sharpness)',
                      'gl.addFilter(filter)', 'gl.setFilter(0, filter)', 'if (visualFilterInstalled)'):
            self.assertIn(token, service)

    def test_bitrate_ceiling_is_unchanged(self):
        policy = (CAP / 'BitratePolicy.kt').read_text()
        self.assertIn('const val GLOBAL_MAX_BPS = 25_000_000', policy)
        self.assertIn('const val MAX_VIDEO_KBPS = 25_000', (DEST / 'DestinationProfile.kt').read_text())


if __name__ == '__main__':
    unittest.main()
