"""Source regression guards; not sustained device FPS or thermal acceptance."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
ENGINE = ROOT / 'scene-engine/src/main/java'

class SceneBroadcastWorkload(unittest.TestCase):
    def test_normal_rgba_uses_bulk_native_bitmap_copy(self):
        text = (ENGINE / 'com/arcstream/studio/capture/ScreenCaptureService.kt').read_text()
        self.assertIn('if (pixelStride == 4 &&', text)
        self.assertIn('BitmapPixelLayout.acceptsRgba', text)
        self.assertIn('bitmap.copyPixelsFromBuffer(', text)
        self.assertIn('packRgbaRows(', text)
        self.assertIn('rgbaRowsToArgb(plane.buffer', text)
        self.assertIn('rgbaScratch = null', text)

    def test_each_output_has_its_own_blur_cache(self):
        text = (APP / 'capture/DestinationSceneGlRenderer.kt').read_text()
        target = text.split('private class Target(', 1)[1].split('private val targets', 1)[0]
        self.assertIn('val compositor = ProgrammeRenderer()', target)
        self.assertIn('target.compositor.draw(', text)
        self.assertIn('target.compositor.release()', text)

    def test_static_repeats_reuse_pixels_but_dynamic_sources_are_not_cached(self):
        text = (APP / 'capture/DestinationSceneGlRenderer.kt').read_text()
        self.assertIn('target.lastScreenSequence != sequence', text)
        self.assertIn('transition == null', text)
        self.assertIn('SceneSourceKind.SCREEN', text)
        self.assertIn('SceneSourceKind.TEXT', text)
        self.assertIn('if (changed)', text)
        self.assertIn('STALE_AFTER_MS', text)

    def test_shared_path_prefers_hardware_surface_canvas(self):
        text = (APP / 'scene/ReferenceSceneSource.kt').read_text()
        self.assertIn('surface.lockHardwareCanvas()', text)
        self.assertIn('useHardwareCanvas = false; surface.lockCanvas(null)', text)
        self.assertIn('surface.unlockCanvasAndPost(canvas)', text)

    def test_camera_and_transitions_do_not_wait_for_screen_updates(self):
        text = (APP / 'capture/DualOutputEngine.kt').read_text()
        self.assertIn('gotFrame || sceneNeedsContinuousFrames(pipeline.id)', text)
        helper = text.split('private fun sceneNeedsContinuousFrames(', 1)[1].split('/** Pre-34', 1)[0]
        for word in ('SceneSourceKind.CAMERA', 'SceneSourceKind.VIDEO', 'SceneSourceKind.IMAGE', 'ReferenceScenes.transition'):
            self.assertIn(word, helper)
        self.assertIn('layer.visible &&', helper)

if __name__ == '__main__':
    unittest.main()
