"""Source wiring guards; Android execution is covered separately by CI."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'


class AsiSafetyWiring(unittest.TestCase):
    def test_thermal_status_is_read_not_heartbeat_refreshed_from_cached_callback(self):
        text = (SRC / 'capture/ThermalWorkloadMonitor.kt').read_text()
        sample = text.split('fun sample()', 1)[1].split('fun stop()', 1)[0]
        self.assertIn('power?.currentThermalStatus', sample)
        self.assertIn('catch (_: RuntimeException) { null }', sample)
        self.assertIn('asi.evaluateThermal(now, observedStatus, now, headroom, observation.headroomAtMs)', sample)
        coordinator = (SRC / 'capture/AsiCoordinator.kt').read_text()
        self.assertIn('previewPolicy.update(now, freshStatus, freshThermalHeadroom(now, headroom, headroomAtMs))', coordinator)

    def test_workload_policy_history_is_owned_only_by_coordinator(self):
        coordinator = (SRC / 'capture/AsiCoordinator.kt').read_text()
        self.assertIn('private val encodedPolicy = EncodedWorkloadGovernor()', coordinator)
        self.assertIn('private val mailboxPolicy = PerOutputThermalPolicy()', coordinator)
        for path in ('capture/DualOutputEngine.kt', 'scene/ReferenceSceneSource.kt'):
            source = (SRC / path).read_text()
            self.assertIn('asi.evaluateWorkload(', source)
            self.assertNotIn('EncodedWorkloadGovernor()', source)
            self.assertNotIn('PerOutputThermalPolicy()', source)

    def test_shared_abr_gates_recovery_on_all_eligible_destinations(self):
        text = (SRC / 'capture/RtmpBroadcastService.kt').read_text()
        tick = text.split('private fun tickGovernor(', 1)[1].split('private fun', 1)[0]
        for required in ('!primaryFailed', '!secondaryFailed', '!slot.failed',
                         'healthMonitor.lastSampleAtMs', 'secondaryHealthMonitor.lastSampleAtMs',
                         'slot.sharedNetworkEvidence', 'SharedNetworkHealth.assess',
                         'asi.evaluateNetwork(', 'abrEnabled, sharedHealth',
                         'asi.executeBitrate(SystemClock.elapsedRealtime(), "shared", id, clock = { SystemClock.elapsedRealtime() })'):
            self.assertIn(required, tick)
        coordinator = (SRC / 'capture/AsiCoordinator.kt').read_text()
        self.assertIn('if (succeeded) bitratePolicy.onCommandSubmitted(now, commanded)', coordinator)
        self.assertNotIn('SustainableAbrPolicy()', text)

    def test_decision_history_active_only_for_recording(self):
        text = (SRC / 'diagnostics/PipelineRecording.kt').read_text()
        self.assertIn('AsiDecisionJournal.start()', text)
        self.assertIn('AsiDecisionJournal.stop()', text)
        self.assertIn('asiDecisionEventsDropped', text)
        journal = (SRC / 'diagnostics/AsiDecisionJournal.kt').read_text()
        self.assertIn('CAPACITY = 128', journal)
        self.assertNotIn('groupId', journal)

    def test_required_emulator_job_cannot_be_nonblocking(self):
        workflow = (ROOT / '.github/workflows/android-build.yml').read_text()
        job = workflow.split('  install-verify:', 1)[1].split('    steps:', 1)[0]
        self.assertNotIn('continue-on-error', job)

    def test_fixture_consent_has_lifecycle_trigger_not_delay(self):
        text = (ROOT / 'app/src/debug/java/com/jubersaleem/mobilegamingstreamer/scene/ProjectionProbeActivity.kt').read_text()
        self.assertIn('onWindowFocusChanged', text)
        self.assertIn('outState.putBoolean("consentRequested", consentRequested)', text)
        self.assertNotIn('window.decorView.postDelayed', text)


if __name__ == '__main__':
    unittest.main()
