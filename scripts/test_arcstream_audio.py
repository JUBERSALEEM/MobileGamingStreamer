"""Source contracts supplement, not replace, executable DSP/device tests."""
from pathlib import Path
import unittest
R=Path(__file__).resolve().parents[1]/'app/src/main/java/com/jubersaleem/mobilegamingstreamer'
class ArcstreamAudio(unittest.TestCase):
    def test_dsp_in_both_capture_routes(self):
        mix=(R/'capture/ProcessedMixAudioSource.kt').read_text()
        service=(R/'capture/RtmpBroadcastService.kt').read_text()
        self.assertIn('gameProcessor?.processOwned(raw,AudioStudioStore.settings)',mix)
        self.assertIn('ObservedGameAudioSource(projection)',service)
        self.assertIn('GameStreamAudioEffect({ source.sampleRate }, { source.isStereo })', (R/'capture/ObservedGameAudioSource.kt').read_text())
        self.assertIn('finishMix(Pcm16AudioMixer.mix',mix)
    def test_native_ns_ownership_and_no_double_suppression(self):
        dsp=(R/'capture/MicrophoneAudioDsp.kt').read_text()
        self.assertIn('val noiseReduction = settings.noiseReduction', dsp)
        self.assertIn('if (noiseReduction && !nativeNs)', dsp)
        self.assertIn('if (!settings.microphone) return input.copyOfRange', dsp)
    def test_pcm_threads_do_not_read_preferences(self):
        for f in ['capture/AudioStudioEngine.kt','capture/GameStreamAudioEffect.kt','capture/ProcessedMixAudioSource.kt']:
            self.assertNotIn('getSharedPreferences', (R/f).read_text())
    def test_status_cleanup_and_existing_independent_mutes(self):
        mix=(R/'capture/ProcessedMixAudioSource.kt').read_text()
        self.assertIn('AudioStudioStore.attached=false',mix)
        self.assertIn('runCatching{aec?.release()}',mix)
        self.assertIn('if (micMuted) 0f else',mix)
    def test_no_new_monitor_or_samsung_effect_claim(self):
        activity=(R/'AudioStudioActivity.kt').read_text()
        self.assertIn('LOCAL PLAYBACK · UNSUPPORTED HERE',activity)
        self.assertNotIn('AudioTrack(', (R/'capture/AudioStudioEngine.kt').read_text())
    def test_overlay_new_surface_and_real_shortcut(self):
        overlay=(R/'overlay/FloatingControlService.kt').read_text()
        pill=(R/'overlay/LiveDashboardView.kt').read_text()
        self.assertIn('background = panelSurfaceBackground()',overlay)
        self.assertIn('tabContainers["AUDIO"] = audioSection',overlay)
        self.assertIn('FloatingAudioPanel(this,',overlay)
        self.assertNotIn('AudioStudioActivity::class.java',overlay)
        self.assertIn('background = ClayCapsuleDrawable(metrics.surfaceColor',pill)
        self.assertIn('stopConfirm',overlay)
    def test_floating_audio_edits_have_no_lifecycle_or_activity_commands(self):
        panel=(R/'overlay/FloatingAudioPanel.kt').read_text()
        for forbidden in ('startActivity(', 'startService(', 'stopService(', 'MediaProjection', 'RtmpBroadcastService.', 'AudioRecord('):
            self.assertNotIn(forbidden,panel)
        self.assertIn('voiceFocus = before.voiceFocus',panel)
        self.assertIn('AudioStudioStore.save(context,',panel)
        self.assertIn('if (user)',panel)
if __name__=='__main__':unittest.main()
