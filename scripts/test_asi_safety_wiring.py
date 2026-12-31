"""Source wiring guards; Android execution is covered separately by CI."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'


class AsiSafetyWiring(unittest.TestCase):
    def test_failed_auto_increase_reports_restore_on_live_owners(self):
        service = (SRC / 'capture/RtmpBroadcastService.kt').read_text()
        tick = service.split('private fun tickGovernor(', 1)[1].split('private fun', 1)[0]
        self.assertIn('val commandId = plan.bitrate?.commandId', tick)
        self.assertIn('asi.executeBitrate(', tick)
        self.assertIn('asi.failedBitrateMessage("shared", it)', tick)
        dual = (SRC / 'capture/DualOutputEngine.kt').read_text()
        tick = dual.split('fun tickSmartAuto(', 1)[1].split('data class ManualBitrateResult', 1)[0]
        self.assertEqual(2, tick.count('outputs[member.id] === output'))
        for name in ('IndependentSmartAuto.kt', 'SharedEncoderSmartAuto.kt'):
            source = (SRC / 'capture' / name).read_text()
            self.assertIn('asi.failedBitrateMessage(id, commandId)', source)

    def test_thermal_status_is_read_not_heartbeat_refreshed_from_cached_callback(self):
        text = (SRC / 'capture/ThermalWorkloadMonitor.kt').read_text()
        sample = text.split('fun sample()', 1)[1].split('fun stop()', 1)[0]
        self.assertIn('power?.currentThermalStatus', sample)
        self.assertIn('catch (_: RuntimeException) { null }', sample)
        self.assertIn('asi.evaluateThermal(now, observedStatus, statusAtMs, headroom, observation.headroomAtMs)', sample)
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

    def test_workload_actuators_and_shared_followup_are_session_guarded(self):
        independent = (SRC / 'capture/DualOutputEngine.kt').read_text()
        adapter = independent.split('private fun adaptSpeculativeWork(', 1)[1].split('private var admittedEncoders', 1)[0]
        guard = adapter.index('asi.executeWorkload(')
        self.assertGreater(adapter.index('OutputPacingActuation.applyBatch('), guard)
        self.assertGreater(adapter.index('budgets.getValue(pipeline.id), pipeline.presentation.mailbox', guard), guard)
        self.assertGreater(adapter.index('publishEncodedCaps(accepted.plan.sessionId', guard), guard)
        frame_loop = independent.split('private fun renderLoop()', 1)[1].split('private fun applyPendingCaptureSize', 1)[0]
        self.assertNotIn('setFps(', frame_loop)
        self.assertIn('asi.whileActive { ThermalWorkloadMonitor.publishCaptureHealth(health) }', frame_loop)
        shared = (SRC / 'scene/ReferenceSceneSource.kt').read_text()
        guard = shared.index('asi.executeWorkload(evaluation,')
        self.assertGreater(shared.index('OutputPacingActuation.apply(', guard), guard)
        self.assertGreater(shared.index('clock, plan.groups.getValue("shared")', guard), guard)
        service = (SRC / 'capture/RtmpBroadcastService.kt').read_text()
        guard = service.index('coordinator.executeSharedForceRender(publishedCaps.sessionId')
        self.assertGreater(service.index('forceRenderRetry.tryStart(', guard), guard)
        self.assertGreater(service.index('setRuntimeEncodedFpsCap(admittedCap)', guard), guard)
        self.assertIn('exhausted = forceRenderRetry.exhausted(publishedCaps.sessionId, admittedCap)', service)
        monitor = (SRC / 'capture/ThermalWorkloadMonitor.kt').read_text()
        begin = monitor.split('internal fun beginSession(', 1)[1].split('fun sample()', 1)[0]
        self.assertLess(begin.index('asi.nextSession('), begin.index('encodedCaps = EncodedCaps('))
        stop = monitor.split('fun stop()', 1)[1]
        self.assertLess(stop.index('asi.retire()'), stop.index('encodedCaps = EncodedCaps('))

    def test_shared_abr_gates_recovery_on_all_eligible_destinations(self):
        text = (SRC / 'capture/RtmpBroadcastService.kt').read_text()
        tick = text.split('private fun tickGovernor(', 1)[1].split('private fun', 1)[0]
        self.assertIn('SharedNetworkHealth.codecProgress(nowMs, encodedWindow)', tick)
        self.assertNotIn('healthMonitor.encoderProgressing', tick)
        members = text.split('private fun sharedNetworkDestinations(', 1)[1].split('private fun tickGovernor(', 1)[0]
        for required in ('!primaryFailed', '!secondaryFailed', '!slot.failed',
                         'healthMonitor.lastSampleAtMs', 'secondaryHealthMonitor.lastSampleAtMs',
                         'slot.sharedNetworkEvidence'):
            self.assertIn(required, members)
        for required in ('SharedNetworkHealth.assess', 'asi.evaluateNetwork(', 'abrEnabled, sharedHealth',
                         'asi.executeBitrate(SystemClock.elapsedRealtime(), "shared", id, clock = { SystemClock.elapsedRealtime() },',
                         'sharedNetworkDestinations()', 'latest.memberSlots == sharedHealth.memberSlots',
                         'latest.memberGenerations == sharedHealth.memberGenerations',
                         'latest.allFreshQueuePressure', 'latest.pressuredSlot == sharedHealth.pressuredSlot',
                         'latest.slowestSlot == sharedHealth.slowestSlot'):
            self.assertIn(required, tick)
        self.assertIn('primaryGeneration == healthMonitor.sampledTransportGeneration', members)
        self.assertIn('secondaryGeneration == secondaryHealthMonitor.sampledTransportGeneration', members)
        self.assertIn('requireGeneration = true', members)
        for method, slot in [('sampleSecondaryHealth', '1'), ('sampleStreamHealth', '0')]:
            sample = text.split('private fun ' + method + '(', 1)[1].split('private fun ', 1)[0]
            self.assertEqual(2, sample.count('stream.deliveryReadinessSnapshot(' + slot + ')?.generation'))
            self.assertIn('transportGeneration = generation', sample)
        extra = (SRC / 'capture/ExtraOutputSlot.kt').read_text()
        self.assertIn('if (telemetry.transportGeneration() != generation) return', extra)
        coordinator = (SRC / 'capture/AsiCoordinator.kt').read_text()
        self.assertIn('sharedNetworkGenerations != health.memberGenerations', coordinator)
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
