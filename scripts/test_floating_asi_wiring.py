#!/usr/bin/env python3
"""Structural guardrails only; not an Android lifecycle or overlay test."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'

class FloatingAsiWiring(unittest.TestCase):
    def test_overlay_reads_session_owned_state_and_fences_control(self):
        overlay = (JAVA / 'overlay/FloatingControlService.kt').read_text()
        model = (JAVA / 'overlay/FloatingAsiModel.kt').read_text()
        service = (JAVA / 'capture/RtmpBroadcastService.kt').read_text()
        self.assertIn('ThermalWorkloadMonitor.asiControl.value', overlay)
        self.assertIn('requestAutoBitrateForSession(this@FloatingControlService, !view.autoEnabled, session)', overlay)
        self.assertIn('plan.sessionId != currentSessionId', model)
        self.assertIn('.putExtra(EXTRA_ASI_SESSION, sessionId)', service)
        self.assertIn('AsiAutoControlGate.accepts(session, ThermalWorkloadMonitor.currentSessionId()', service)
        self.assertIn('SettingsRoutes.ASI_CONTROL', overlay)
        self.assertIn('SettingsRoutes.ASI_CONTROL', (JAVA / 'MainActivity.kt').read_text())

    def test_optional_overlay_tickers_follow_preview_safety_budget(self):
        overlay = (JAVA / 'overlay/FloatingControlService.kt').read_text()
        self.assertEqual(2, overlay.count('OverlayRefreshPolicy.intervalMs('))
        self.assertEqual(2, overlay.count('ThermalWorkloadMonitor.state.value.constrained'))
        self.assertIn('requestStopForAttempt', overlay)

    def test_overlay_permission_loss_does_not_issue_stream_stop(self):
        text = (JAVA / 'overlay/FloatingControlService.kt').read_text()
        cleanup = text.split('unavailable = {', 1)[1].split('\n        }', 1)[0]
        self.assertNotIn('requestStop(', cleanup)
        self.assertNotIn('stopBroadcast(', cleanup)
        self.assertIn('removeOverlayViews()', cleanup)

    def test_projection_probe_does_not_restore_launch_orientation_on_recreation(self):
        fixture = (ROOT / 'app/src/debug/java/com/jubersaleem/mobilegamingstreamer/scene/ProjectionProbeActivity.kt').read_text()
        self.assertIn('if (savedInstanceState == null) {\n            requestedOrientation', fixture)
        test = (ROOT / 'app/src/androidTest/java/com/jubersaleem/mobilegamingstreamer/capture/EncodedProjectionFreshnessTest.kt').read_text()
        self.assertIn('expectedSizeApplied && endpoints.all { it.matched }', test)
        self.assertIn('probeEvents=${ProjectionProbeActivity.eventSummary()}', test)

if __name__ == '__main__':
    unittest.main()
