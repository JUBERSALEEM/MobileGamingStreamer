#!/usr/bin/env python3
"""Source-contract checks only. Does not execute Kotlin DSP or measure audible reduction."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
CAPTURE = ROOT / "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture"
DSP = (CAPTURE / "MicrophoneAudioDsp.kt").read_text()
MIX = (CAPTURE / "ProcessedMixAudioSource.kt").read_text()
NOISE = (CAPTURE / "VoiceNoiseReducer.kt").read_text()
ENGINE = (CAPTURE / "DualOutputEngine.kt").read_text()


class AudioNoiseHardening(unittest.TestCase):
    def test_reduction_precedes_gain_and_never_filters_game_callback(self):
        chain = DSP.split("internal class VoiceOptimizer(", 1)[1].split("internal object Pcm16AudioMixer", 1)[0]
        self.assertLess(chain.index("noiseReducer.process(stage)"), chain.index("autoGain.process(stage"))
        game_callback = MIX.split("private val gameCallback=", 1)[1].split("override fun create", 1)[0]
        self.assertNotIn("VoiceOptimizer", game_callback)
        self.assertNotIn("processor.process", game_callback)
        self.assertIn("processor.process(frame.buffer,frame.offset,frame.size,AudioStudioStore.settings,nsAttached)", MIX)

    def test_gain_boost_is_bounded_and_speech_qualified(self):
        self.assertIn("maxGainDb = if (preserveSpeakerPlayback || voiceFocus) 3f else 6f", DSP)
        self.assertIn("allowBoost = noiseReducer.speechLikely", DSP)
        self.assertIn("if (!allowBoost) targetGain.coerceAtMost(1f)", DSP)

    def test_speaker_compatibility_is_preserved(self):
        self.assertIn("sessionId!=null && !preserveSpeakerPlayback", MIX)
        self.assertIn("preserveSpeakerPlayback=preserveSpeakerPlayback", MIX)
        self.assertIn("if (preserveSpeakerPlayback) 6f else 14f", NOISE)
        self.assertIn("if (preserveSpeakerPlayback) null else MicrophoneHighPass", DSP)

    def test_dual_and_shared_audio_request_same_microphone_effects(self):
        self.assertIn("val microphoneEffects = source is ProcessedMixAudioSource", ENGINE)
        self.assertIn("source.init(audioSampleRate, audioStereo, microphoneEffects, microphoneEffects)", ENGINE)
        self.assertIn("createInternalMicrophone(cfg,sampleRate,isStereo,false,false)", MIX)

    def test_effect_activation_checks_status_and_releases_failure(self):
        effect = MIX.split("private fun <T:AudioEffect> enableMicrophoneEffect", 1)[1].split("private fun releaseAudioEffects", 1)[0]
        self.assertIn("effect.setEnabled(true)==AudioEffect.SUCCESS && effect.enabled", effect)
        self.assertIn("effect.release()", effect)
        self.assertNotIn("apply{enabled=true}", MIX)

    def test_mixer_does_not_silence_game_when_mic_is_interrupted(self):
        loop = MIX.split("private fun mixLoop()", 1)[1].split("private fun offerLatest", 1)[0]
        self.assertIn("micPcm.takeInto(tickFrames,micScratch)", loop)
        self.assertIn("gamePcm.takeInto(tickFrames,gameScratch)", loop)
        self.assertIn("clock.next(tickFrames)", loop)
        self.assertIn("micPcm.append(packet.buffer)", loop)
        self.assertIn("gamePcm.append(packet.buffer)", loop)
        self.assertNotIn("lastOutputTimestamp+1L", loop)
        self.assertNotIn("micFrames.poll(20", loop)

    def test_t16_muted_mic_skips_voice_chain_dsp(self):
        # Phase 4 T16: when muted and not mixed with game playback, the voice-chain
        # DSP (processor.process) must be skipped and silence emitted directly.
        mic = MIX.split("override fun inputPCMData(frame:Frame){", 1)[1].split("private val gameCallback", 1)[0]
        self.assertIn("if(muted && !includeGamePlayback){", mic)
        self.assertIn("val silence=ByteArray(frame.size)", mic)
        # The guard must return before processor.process so DSP does not run.
        guard_idx = mic.index("if(muted && !includeGamePlayback){")
        process_idx = mic.index("processor.process(frame.buffer")
        self.assertLess(guard_idx, process_idx)
        # The includeGamePlayback path must remain unguarded (still processes).
        self.assertIn("if(includeGamePlayback)offerLatest(micFrames,clean)", mic)

    def test_no_raw_mic_fallback_during_teardown(self):
        callback = MIX.split("private val micCallback=", 1)[1].split("private val gameCallback=", 1)[0]
        self.assertIn("val processor=voiceChain?:return", callback)
        self.assertNotIn("?:frame.buffer.copyOfRange", callback)
        self.assertIn("!validFrame(frame)", callback)

    def test_reprepare_and_old_mixer_worker_are_fenced(self):
        create = MIX.split("override fun create(", 1)[1].split("/** Live effect state", 1)[0]
        self.assertIn("if(running)", create)
        self.assertLess(create.index("releaseResources()"), create.index("gameManager=SafeMicrophoneManager(gameCallback)"))
        self.assertIn("mixerThread=worker;worker.start()", MIX)
        self.assertIn("Thread.currentThread()===mixerThread", MIX)
        self.assertIn("override fun stop(){running=false;output=null;", MIX)

    def test_reducer_is_bounded_streaming_and_local_only(self):
        self.assertIn("FloatArray(8)", NOISE)
        self.assertIn("windowFrames", NOISE)
        self.assertIn("holdWindows = 18", NOISE)
        self.assertIn("if (targetGain > gain) openRate else closeRate", NOISE)
        for forbidden in ("android.", "java.net", "java.io", "Thread(", "Executor", "AudioRecord"):
            self.assertNotIn("import " + forbidden, NOISE)
        self.assertIn("microphoneGain.isFinite()", DSP)
        self.assertIn("gameGain.isFinite()", DSP)


if __name__ == "__main__":
    unittest.main()
