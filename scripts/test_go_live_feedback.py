#!/usr/bin/env python3
"""Source wiring regressions, not a substitute for Android/Compose UI tests."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
PACKAGE = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'


class GoLiveFeedbackWiringTest(unittest.TestCase):
    def setUp(self):
        self.activity = (PACKAGE / 'MainActivity.kt').read_text()
        self.screen = (PACKAGE / 'StreamControlCentre.kt').read_text()
        self.callback = self.activity.split('private fun acknowledgeGoLiveTap(', 1)[1].split('private fun startBroadcastFlow()', 1)[0]

    def test_busy_state_precedes_preflight_and_allows_a_render_frame(self):
        self.assertLess(self.callback.index('goLiveTapPending = true'), self.callback.index('postOnAnimation'))
        self.assertLess(self.callback.index('postOnAnimation'), self.callback.index('window.decorView.post {'))
        self.assertLess(self.callback.index('window.decorView.post {'), self.callback.index('startBroadcastFlow()'))
        self.assertNotIn('authorizeSilently', self.callback)
        self.assertNotIn('StreamKeyVault', self.callback)

    def test_repeat_tap_and_cancel_guards(self):
        self.assertIn('if (goLiveTapPending || broadcastActive || broadcastStarting || provisioning) return', self.callback)
        self.assertIn('generation != goLiveTapGeneration', self.callback)
        self.assertIn('isFinishing || isDestroyed', self.callback)
        stop = self.activity.split('private fun onStopLive()', 1)[1].split('private fun ', 1)[0]
        self.assertIn('goLiveTapPending = false', stop)
        self.assertIn('goLiveTapGeneration += 1L', stop)

    def test_real_action_is_wired_to_ack_and_startup_is_visible(self):
        action = self.activity.split('onGoLive = {', 1)[1].split('onOpenStartupGuide', 1)[0]
        self.assertIn('startupGuideVisible = true', action)
        self.assertIn('showStartupStage("DESTINATIONS"', action)
        self.assertIn('if (reason != null) status = reason else acknowledgeGoLiveTap()', self.activity)
        self.assertIn('broadcastStarting = broadcastStarting || goLiveTapPending', self.activity)
        self.assertIn('CircularProgressIndicator(', self.screen)
        self.assertIn('text = status', self.screen)
        self.assertIn('"PREPARING STREAM…"', self.screen)
        self.assertIn('label = "CANCEL STARTUP"', self.screen)


if __name__ == '__main__':
    unittest.main()
