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
        self.assertIn('target.compositor.drawPrepared(canvas, prepared)', text)
        self.assertIn('target.compositor.release()', text)

    def test_source_revision_cache_uses_same_snapshot_as_draw(self):
        text = (APP / 'capture/DestinationSceneGlRenderer.kt').read_text()
        renderer = (ENGINE / 'com/jubersaleem/mobilegamingstreamer/sceneengine/ProgrammeRenderer.kt').read_text()
        self.assertIn('target.gate.last != prepared.key', text)
        self.assertIn('target.gate.submit(prepared.key, System.nanoTime())', text)
        self.assertIn('target.compositor.prepare(', text)
        self.assertIn('drawPrepared(canvas, prepared)', text)
        self.assertIn('if (changed)', text)
        for word in ('generationId', 'val screen = ScreenCaptureRegistry.frame.value', 'FrameKey(plans, revisions, transition)',
                     'BroadcastSceneHolder.layerBitmap(layer)', 'finally { current = null }'):
            self.assertIn(word, renderer)
        self.assertIn('BackgroundMode.BLUR', text)  # preserve deferred blur refresh

    def test_shared_path_is_native_oes_without_hwui_or_reader(self):
        text = (APP / 'scene/ReferenceSceneSource.kt').read_text()
        for forbidden in ('lockHardwareCanvas(', 'lockCanvas(', 'ProgrammeCapture(', 'ImageReader'):
            self.assertNotIn(forbidden, text)
        for required in ('DirectSceneGlRenderer()', 'input!!.updateTexImage()', 'eglSwapBuffers', 'projection.createVirtualDisplay('):
            self.assertIn(required, text)

    def test_camera_and_transitions_do_not_wait_for_screen_updates(self):
        text = (APP / 'capture/DualOutputEngine.kt').read_text()
        # A revision-gated rescan owns the static source walk, but a completed
        # transition never bumps the revision: presence must be checked per frame.
        self.assertIn('sceneNeedsContinuousFrames(pipeline.id)', text)
        self.assertIn('activeVideo', text)
        self.assertIn('hasTransition(pipeline.profile.sceneId)', text)
        self.assertIn('gotFrame || pipeline.id in continuousOutputs', text)
        helper = text.split('private fun sceneNeedsContinuousFrames(', 1)[1].split('/** Pre-34', 1)[0]
        for word in ('SceneSourceKind.CAMERA', 'SceneSourceKind.VIDEO', 'SceneSourceKind.IMAGE', 'SceneSourceKind.TIMER', 'SceneSourceKind.CHAT', 'SceneSourceKind.ALERT', 'ReferenceScenes.transition'):
            self.assertIn(word, helper)
        self.assertIn('layer.visible &&', helper)

if __name__ == '__main__':
    unittest.main()
