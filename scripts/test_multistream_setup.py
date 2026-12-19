#!/usr/bin/env python3
"""Source contracts only, not Kotlin execution or live RTMP validation."""
from pathlib import Path
import unittest
ROOT = Path(__file__).resolve().parents[1]
P = ROOT / 'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
A = (P / 'MainActivity.kt').read_text()
S = (P / 'StreamControlCentre.kt').read_text()
N = (P / 'destinations/NeuSettingsPresenter.kt').read_text()

class MultistreamSetup(unittest.TestCase):
    def test_presets_on_stream_and_settings(self):
        self.assertIn('RtmpPlatformPicker { preset ->', S)
        self.assertIn('PresetChips(onPick = { preset ->', (P / 'AetherSettingsPage.kt').read_text())
        self.assertIn('NeuSettingsPresenter.PRESETS', (P / 'RtmpPlatformPicker.kt').read_text())
    def test_account_specific_hosts_not_guessed(self):
        for id in ('kick', 'tiktok', 'instagram', 'custom'):
            self.assertRegex(N, 'RtmpPreset\\("' + id + '", [^\\n]+, "", true,')
        self.assertNotIn('fa723fc1b171', N)
        self.assertNotIn('push-rtmp-f5', N)
    def test_public_defaults_and_custom_override(self):
        self.assertIn('rtmp://live.twitch.tv/app', N)
        self.assertIn('rtmps://a.rtmps.youtube.com:443/live2', N)
        self.assertIn('rtmps://live-api-s.facebook.com:443/rtmp', N)
        self.assertIn('onValueChange = { server = it }', S)
    def test_edit_does_not_overwrite_saved_url_or_reuse_key_on_preset_change(self):
        self.assertIn('existing?.serverUrl ?: defaultPreset.serverUrl', S)
        self.assertIn('hasKey && !replaceKey', S)
        self.assertIn('replaceKey = true', S)
        self.assertIn('key = ""', S)
    def test_successful_add_selects_and_checks_persistence(self):
        add = A.split('private fun addCustomDestination(', 1)[1].split('private fun updateCustomDestination(', 1)[0]
        self.assertIn('StreamKeyVault.saveSecret', add)
        self.assertIn('(liveSelection.customIds + id).distinct()', add)
        self.assertIn('.putString(LiveSelectionCodec.PREFS_KEY', add)
        self.assertLess(add.index('if (!saved)'), add.index('liveSelection = nextSelection'))
        self.assertIn('No connection has been tested yet.', add)
    def test_match_is_explicit_atomic_idle_only_and_handles_vertical_override(self):
        match = A.split('private fun matchSelectedOutputs()', 1)[1].split('private fun persistDestinationProfiles(', 1)[0]
        for fragment in ('broadcastActive || broadcastStarting', 'YouTubeDualVerticalSettings.read(this).enabled',
                         'SameOutputProfiles.matchSelected', 'StreamingMode.CUSTOM', '.commit()', 'if (!saved)'):
            self.assertIn(fragment, match)
        self.assertIn('onMatchSelectedOutputs = actions.onMatchSelectedOutputs', (P / 'AppShell.kt').read_text())
        self.assertIn('onMatchSelectedOutputs = { matchSelectedOutputs() }', A)
    def test_router_shared_path_and_independent_limit_retained(self):
        router = (P / 'capture/DestinationRouting.kt').read_text()
        self.assertIn('if (groups.size == 1)', router)
        self.assertIn('Route.SHARED_ENCODER', router)
        self.assertIn('DualOutputPlan.MAX_INDEPENDENT_PIPELINES', router)
        self.assertIn('for (output in extraOutputs)', (P / 'capture/MultiRtmpStream.kt').read_text())
    def test_handoff_revalidates_and_never_substitutes_another_custom_endpoint(self):
        self.assertIn("val handoffBlock = LiveSelectionPolicy.blockReason(", A)
        resolve = A.split("private fun resolveReviewedDestinationPlan(", 1)[1].split("val planned =", 1)[0]
        self.assertIn("else -> customOutputUrl(output).orEmpty()", resolve)
        self.assertNotIn("customOutputUrl(output) ?: manualUrl", resolve)
    def test_no_false_success_settings_toast(self):
        self.assertNotIn('showToast("$name added & enabled"', (P / 'AetherSettingsPage.kt').read_text())

if __name__ == '__main__':
    unittest.main()
