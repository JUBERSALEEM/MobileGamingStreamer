#!/usr/bin/env python3
"""Source wiring checks only; Android surfaces, callback scheduling and pixels are not simulated."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1] / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'

class ResizeRecoveryWiring(unittest.TestCase):
    def test_both_owners_use_bounded_rebind_and_real_freshness(self):
        dual = (ROOT / 'capture/DualOutputEngine.kt').read_text()
        scene = (ROOT / 'scene/ReferenceSceneSource.kt').read_text()
        self.assertIn('if (!size.differsFrom(sourceWidth, sourceHeight)) return false', dual)
        self.assertIn('if (size.differsFrom(captureWidth, captureHeight))', scene)
        for source in (dual, scene):
            self.assertIn('resizeRecovery.resized()', source)
            self.assertIn('resizeRecovery.acquired()', source)
            self.assertIn('resizeRecovery.attempt(', source)
            self.assertIn('setSurface(null)', source)
            self.assertEqual(source.count('projection.createVirtualDisplay('), 1)
            # Rebind never satisfies the acquisition state.
            rebind = source.split('resizeRecovery.attempt(', 1)[1].split('if (recovery !=', 1)[0]
            self.assertNotIn('acquired()', rebind)
            self.assertNotIn('createVirtualDisplay(', rebind)
            self.assertLess(rebind.index('setSurface(null)'), rebind.index('replace'))
            self.assertIn('setSurface(checkNotNull(', rebind)
        self.assertIn('captureConsumerFence.accepts(texture)', dual)
        self.assertIn('captureConsumerFence.accepts(source)', scene)
        for source, marker in ((dual, 'private fun replaceCaptureSurface('),
                               (scene, 'fun replaceInputSurface(')):
            replacement = source.split(marker, 1)[1].split('\n    }' if source is dual else '\n        }', 1)[0]
            self.assertIn('release()', replacement)
            self.assertIn('resizing(', replacement)
    def test_encoded_android_fixture_requires_post_handoff_pixels(self):
        fixture = (Path(__file__).resolve().parents[1] / 'app/src/androidTest/java/com/jubersaleem/mobilegamingstreamer/capture/EncodedProjectionFreshnessTest.kt').read_text()
        resize = fixture.split('sizes.take()?.let { size ->', 1)[1].split('val now = System.nanoTime()', 1)[0]
        self.assertLess(resize.index('vd!!.setSurface(null)'), resize.index('texture = installConsumer('))
        self.assertLess(resize.index('texture = installConsumer('), resize.index('vd!!.resize('))
        self.assertLess(resize.index('vd!!.resize('), resize.index('vd!!.setSurface(checkNotNull(sourceSurface))'))
        self.assertIn('consumerFence.replace(null)', resize)
        self.assertIn('endpoints.forEach { it.matched = false }', resize)
        self.assertIn('transitionCount > 0', resize)
        self.assertIn('phasePts = (System.nanoTime() - epoch) / 1000', resize)

    def test_capture_failure_has_separate_provenance(self):
        scene = (ROOT / 'scene/ReferenceSceneSource.kt').read_text()
        service = (ROOT / 'capture/RtmpBroadcastService.kt').read_text()
        self.assertIn('onStop() { fail(CaptureFailure.ANDROID_PROJECTION_STOP) }', scene)
        self.assertIn('fail(CaptureFailure.NO_FRESH_FRAME)', scene)
        self.assertIn('fail(CaptureFailure.PRODUCER_OR_RENDER_FAILURE)', scene)
        self.assertIn('interruptCaptureFrom("scene_" + failure.name.lowercase())', service)
        self.assertIn('app cleanup requested; broadcast retained', service)
    def test_hidden_chat_panel_does_not_retain_focus(self):
        overlay = (ROOT / 'overlay/FloatingControlService.kt').read_text()
        self.assertIn('activeTab == FloatingDeckTabs.Tab.CHAT.title && panel?.visibility == View.VISIBLE', overlay)
        for name in ('showBubble', 'showCompact'):
            body = overlay.split('private fun ' + name + '()', 1)[1].split('\n    }', 1)[0]
            self.assertIn('panel?.visibility = View.GONE\n        applyPanelLayout()', body)
        body = overlay.split('private fun showPanel()', 1)[1].split('\n    }', 1)[0]
        self.assertIn('panel?.let { showPopup(it) }\n        applyPanelLayout()', body)

if __name__ == '__main__': unittest.main()
