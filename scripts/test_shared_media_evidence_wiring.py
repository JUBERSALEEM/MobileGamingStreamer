#!/usr/bin/env python3
"""Source wiring guard; does not compile or execute Android service code."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
SERVICE = (ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt').read_text()

class SharedMediaWiring(unittest.TestCase):
    def function(self, name, next_name):
        return SERVICE.split('private fun ' + name, 1)[1].split('private fun ' + next_name, 1)[0]

    def test_each_shared_output_reports_missing_lineage(self):
        helper = self.function('sharedOutputStatus(', 'extraOutputStatuses()')
        self.assertIn('SharedMediaEvidence.present(DeliveryHealth.present(', helper)
        self.assertIn('AudioDeliveryHealth.present(video, true, sharedAudioEvidence.snapshot()', helper)
        for name, end, slot in [('extraOutputStatuses()', 'shortReason(', 'it.index + 2'),
                                ('primaryOutputStatus()', 'secondaryOutputStatus()', '), 0)'),
                                ('secondaryOutputStatus()', 'failPrimaryOutput(', '), 1)')]:
            body = self.function(name, end)
            self.assertIn('sharedOutputStatus(', body)
            self.assertIn(slot, body)

    def test_automatic_and_manual_increases_are_constrained_at_execution(self):
        self.assertEqual(3, SERVICE.count('SharedMediaEvidence.constrainIncrease(SharedNetworkHealth.assess('))
        governor = self.function('tickGovernor(', 'updateScene(')
        self.assertIn('if (command < previous) latest.allFreshQueuePressure', governor)
        self.assertIn('else latest.healthy', governor)
        self.assertIn('SharedMediaEvidence.constrainIncrease', governor)
        self.assertIn('asi.sharedTransportClearForIncrease(checkedAt,\n                                    SharedMediaEvidence.constrainIncrease', SERVICE)

    def test_shared_render_owner_blocks_unverified_pacing_recovery(self):
        source = (ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer/scene/ReferenceSceneSource.kt').read_text()
        self.assertIn('SharedMediaEvidence.recoveryClear()', source)
        self.assertIn('recoveryEvidenceClear = measured.recoveryClear', source)

if __name__ == '__main__':
    unittest.main()
