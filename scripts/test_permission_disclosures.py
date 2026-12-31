#!/usr/bin/env python3
"""Source consistency checks only; does not certify consent UI or Play approval."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
A = '{http://schemas.android.com/apk/res/android}'

class PermissionDisclosuresTest(unittest.TestCase):
    def test_core_permissions_and_services_preserved(self):
        manifest = ET.parse(ROOT / 'app/src/main/AndroidManifest.xml').getroot()
        permissions = {n.get(A + 'name') for n in manifest.findall('uses-permission')}
        for name in ['RECORD_AUDIO', 'SYSTEM_ALERT_WINDOW', 'FOREGROUND_SERVICE_MEDIA_PROJECTION', 'FOREGROUND_SERVICE_MICROPHONE']:
            self.assertIn('android.permission.' + name, permissions)
        services = {n.get(A + 'name') for n in manifest.findall('application/service')}
        self.assertIn('.capture.MgsMicAccessibilityService', services)
        xml = ET.parse(ROOT / 'app/src/main/res/xml/mgs_mic_accessibility_service.xml').getroot()
        self.assertEqual('false', xml.get(A + 'canRetrieveWindowContent'))

    def test_disclosure_matches_actual_event_subscription_and_has_choices(self):
        disclosure = (SRC / 'PermissionDisclosures.kt').read_text()
        service = (SRC / 'capture/MgsMicAccessibilityService.kt').read_text()
        self.assertIn('TYPE_WINDOW_STATE_CHANGED', service)
        self.assertIn('onAccessibilityEvent(event: AccessibilityEvent?) = Unit', service)
        for phrase in ['window-state events', 'ignores them', 'NOT NOW', 'does not start a broadcast', 'selected streaming destination', 'does not grant']:
            self.assertIn(phrase, disclosure)
        shell = (SRC / 'AppShell.kt').read_text()
        self.assertIn('text = PermissionDisclosures.MICROPHONE', shell)
        self.assertIn('dismissLabel = "NOT NOW"', shell)
        self.assertIn('heightIn(max = 300.dp).verticalScroll(rememberScrollState())', shell)

    def test_acceptance_is_recorded_in_affirmative_handler_only(self):
        source = (SRC / 'MainActivity.kt').read_text()
        accept = source.split('onConfirmAccessibility = {', 1)[1].split('onDismissStreamKey', 1)[0]
        self.assertLess(accept.index('MICROPHONE_CONSENT_VERSION_KEY'), accept.index('ACTION_ACCESSIBILITY_SETTINGS'))
        self.assertIn('MICROPHONE_CONSENT_TIME_KEY', accept)
        self.assertEqual(1, source.count('putInt(PermissionDisclosures.MICROPHONE_CONSENT_VERSION_KEY'))

    def test_direct_settings_entry_and_broadcast_summary_are_guarded(self):
        source = (SRC / 'MainActivity.kt').read_text()
        self.assertIn('if (requestMissingMicrophoneDisclosure()) return', source)
        self.assertIn('accepted < PermissionDisclosures.MICROPHONE_VERSION', source)
        self.assertIn('val visibleSummary = broadcastConsentSummary', source)
        self.assertIn('if (reviewed == null || visibleSummary == null)', source)
        self.assertIn('val currentInputs = runCatching { currentStartupReviewInputs() }.getOrNull()', source)
        self.assertIn('if (currentInputs == null || !StartupReviewTransactionPolicy.isCurrent(', source)
        self.assertIn('pendingStartupReviewTransaction = prepared.transaction', source)
        self.assertIn('broadcastConsentSummary = summary', source)
        self.assertIn('onConfirmBroadcastConsent = { acknowledgeGoLiveTap(confirmed = true) }', source)
        dismiss = source.split('onDismissBroadcastConsent = {', 1)[1].split('onConfirmBroadcastConsent', 1)[0]
        self.assertIn('broadcastConsentSummary = null', dismiss)
        self.assertIn('showStartupStage("OUTPUT"', dismiss)
        self.assertNotIn('acknowledgeGoLiveTap(', dismiss)
        self.assertNotIn('startBroadcastFlow(', dismiss)
        shell = (SRC / 'AppShell.kt').read_text()
        self.assertIn('title = "Review your broadcast"', shell)
        self.assertIn('text = state.broadcastConsentSummary', shell)

    def test_both_policies_explain_broadcast_control_stats_and_local_diagnostics(self):
        for text in [(SRC / 'ProductPages.kt').read_text(), (ROOT / 'docs/privacy-policy.html').read_text()]:
            for phrase in ['LIVE and COMPLETE', 'viewer/view/like', 'diagnostic', 'acceptance time']:
                self.assertIn(phrase, text)
            self.assertNotIn('has no active accessibility event subscriptions', text)

if __name__ == '__main__':
    unittest.main()
