#!/usr/bin/env python3
"""Android glue source checks; execution behaviour is covered by JVM tests."""
from pathlib import Path
import unittest

CAP = Path(__file__).resolve().parents[1] / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture'

class IndependentSmartAutoWiring(unittest.TestCase):
    def test_heartbeat_reaches_auto_and_real_encoder(self):
        service = (CAP / 'RtmpBroadcastService.kt').read_text()
        engine = (CAP / 'DualOutputEngine.kt').read_text()
        pipeline = (CAP / 'OutputPipeline.kt').read_text()
        controller = (CAP / 'IndependentSmartAuto.kt').read_text()
        self.assertIn('activeDualEngine?.tickSmartAuto(SystemClock.elapsedRealtime(), abrEnabled)', service)
        tick = engine.split('fun tickSmartAuto(', 1)[1].split('/** A manual request', 1)[0]
        self.assertIn('if (group.size > 1)', tick)
        self.assertIn('sharedEncoderAuto.tick(', tick)
        self.assertIn('sharedEncoderAuto.clearForIncrease(', tick)
        self.assertIn('autoObservation(member.id, output)', tick)
        observe = engine.split('private fun autoObservation(', 1)[1].split('private fun sharedAutoMembers(', 1)[0]
        self.assertIn('output.smartAutoObservation(', observe)
        self.assertIn('output.deliveryWithLineage(epoch, nowSocket, includeRates = false)', observe)
        self.assertIn('observation.generation == match.transportGeneration', observe)
        self.assertIn('SessionMediaAssessment.direct(', observe)
        self.assertIn('assessment.directMediaReady', observe)
        assessment = (CAP / 'SessionMediaAssessment.kt').read_text()
        self.assertIn('audioLeg.state == OutputAggregate.OutputState.LIVE', assessment)
        self.assertIn('currentVideo?.captureSequence != null', assessment)
        self.assertIn('stats?.event == DeliveryStats.Event.PUBLISH_ACCEPTED && stats.failure == null', assessment)
        group = (CAP / 'SharedEncoderSmartAuto.kt').read_text()
        self.assertIn('asi.evaluateIndependentNetwork(', group)
        self.assertIn('asi.executeBitrate(', group)
        self.assertIn('asi.observeEncodedOutput(', group)
        self.assertIn('pressured < group.members.size', group)
        self.assertIn('current.generation == observation.generation', tick)
        self.assertIn('validate = { target ->', tick)
        self.assertIn('independentAuto.clearForIncrease(', tick)
        self.assertIn('independentAuto.clearForDecrease(', tick)
        self.assertIn('sharedEncoderAuto.clearForDecrease(', tick)
        self.assertIn('}) { target -> output.setVideoBitrate(target) }', tick)
        self.assertIn('asi.evaluateIndependentNetwork(', controller)
        self.assertIn('asi.executeBitrate(', controller)
        self.assertIn('asi.observeEncodedOutput(', controller)
        snapshot = pipeline.split('fun deliverySnapshot()', 1)[1].split('fun diagnosticSentFrames()', 1)[0]
        self.assertIn('TransportSnapshotFence.capture(', snapshot)
        self.assertIn('generation == ownerGeneration', snapshot)
        self.assertIn('activeClient === client', snapshot)
        self.assertIn('client.deliveryStats.isCurrent(snapshot.generation)', snapshot)
        setter = pipeline.split('fun setVideoBitrate(', 1)[1].split('/** Ask the codec', 1)[0]
        self.assertIn('synchronized(codecControlLock)', setter)
        self.assertIn('active.setParameters(', setter)
        release = pipeline.split('fun release() {', 1)[1]
        self.assertIn('synchronized(codecControlLock)', release)

    def test_manual_ceiling_and_preference_are_retained(self):
        engine = (CAP / 'DualOutputEngine.kt').read_text()
        self.assertIn('requestedBitrateTargets[it.request.groupId] = it.request.requestedBps', engine)
        self.assertIn('manualBitrateTargets.putAll(result.submittedGroups)', engine)
        self.assertIn('manualBitrateTargets[member.id] = outcome.target', engine)
        controller = (CAP / 'IndependentSmartAuto.kt').read_text()
        self.assertIn('if (observation == null || !observation.live || !observation.captureHealthy)', controller)
        self.assertIn('asi.evaluateIndependentNetwork(id, sample, quality, fps, enabled, transportProgress)', controller)
        coordinator = (CAP / 'AsiCoordinator.kt').read_text()
        self.assertIn('else { policy.resetEvidence(); SustainableAbrPolicy.Decision.Hold }', coordinator)

if __name__ == '__main__': unittest.main()
