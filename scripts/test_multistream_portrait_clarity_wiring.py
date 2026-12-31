#!/usr/bin/env python3
"""Static wiring guards for multi-stream portrait clarity and PTS continuity."""
from pathlib import Path
import unittest

CAP = Path(__file__).resolve().parents[1] / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'


class MultiStreamPortraitClarityWiring(unittest.TestCase):
    def test_pixel_clarity_kernel_uses_actual_drawn_uv_span(self):
        kernel = (CAP / 'PixelClarity.kt').read_text(encoding='utf-8')
        for token in ('fun texelStep(outputPixels: Int): Float',
                      'fun texelStep(outputPixels: Int, uvSpan: Float): Float',
                      'uvSpan.coerceIn(0f, 1f)'):
            self.assertIn(token, kernel)

    def test_both_shaders_scale_the_unsharp_radius_by_the_crop_span(self):
        independent = (CAP / 'OutputGlProgram.kt').read_text(encoding='utf-8')
        for token in ('PixelClarity.texelStep(destWidth, cropRight - cropLeft)',
                      'PixelClarity.texelStep(destHeight, cropBottom - cropTop)'):
            self.assertIn(token, independent)
        compositor = (CAP / 'DirectSceneGlRenderer.kt').read_text(encoding='utf-8')
        for token in ('PixelClarity.texelStep(drawnWidth, uvWidth)',
                      'PixelClarity.texelStep(drawnHeight, uvHeight)',
                      'kotlin.math.abs(u1 - u0)', 'kotlin.math.abs(b - a)'):
            self.assertIn(token, compositor)
        self.assertNotIn('PixelClarity.texelStep(width)', compositor)

    def test_refused_encoder_submission_rolls_back_the_uncommitted_pts(self):
        clock = (CAP / 'OutputFrameClock.kt').read_text(encoding='utf-8')
        for token in ('internal fun lastPts(): Long = lastPtsNs',
                      'internal fun rollbackPresentation(previousPtsNs: Long)',
                      'fun presentationNs(epochNs: Long): Long'):
            self.assertIn(token, clock)
        engine = (CAP / 'DualOutputEngine.kt').read_text(encoding='utf-8')
        for token in ('val clockBefore = clock?.snapshot()',
                      'val ptsNs = clock?.presentationNs(sessionEpochNs) ?: 0L',
                      'if (clock != null && clockBefore != null) clock.restore(clockBefore)'):
            self.assertIn(token, engine)
        self.assertGreaterEqual(engine.count('if (clock != null && clockBefore != null) clock.restore(clockBefore)'), 2)


if __name__ == '__main__':
    unittest.main()
