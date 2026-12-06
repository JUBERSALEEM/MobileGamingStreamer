package com.jubersaleem.mobilegamingstreamer.capture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Frozen original call sequence versus production effect; audio remains synthetic. */
class GameStreamAudioEffectTest {
    @Test fun ownedGameOnlyPathMatchesOriginalForSettingsFormatAndSignalChanges() {
        val random = java.util.Random(112233)
        var rate = 48000; var stereo = true
        val effect = GameStreamAudioEffect({ rate }, { stereo })
        var oldGame = LegacyStereoGameProcessor(rate, 2)
        var oldMaster = LegacyStreamMasterProcessor(2)
        repeat(1200) { n ->
            if (n == 400 || n == 800) {
                rate = if (n == 400) 44100 else 48000
                stereo = !stereo
                oldGame = LegacyStereoGameProcessor(rate, if (stereo) 2 else 1)
                oldMaster = LegacyStreamMasterProcessor(if (stereo) 2 else 1)
            }
            val settings = AudioStudioSettings(game = n % 3 != 0, gameBass = (n % 3 - 1) * .15f,
                gameClarity = (n % 3 - 1) * .1f, gameDynamics = n % 5 == 0,
                gameGain = (n % 4) * .5f, masterGain = if (n % 2 == 0) .7f else 1.5f,
                limiter = n % 7 != 0)
            AudioStudioStore.settings = settings
            val input = ByteArray((1 + random.nextInt(100)) * (if (stereo) 4 else 2)).also(random::nextBytes)
            val original = input.copyOf()
            val game = oldGame.process(input, settings)
            val expected = oldMaster.process(Pcm16AudioMixer.mix(ByteArray(0), game, 0f, settings.gameGain), settings)
            val result = effect.process(input)
            assertTrue(expected.contentEquals(result))
            assertTrue(original.contentEquals(input))
            assertTrue(result !== input)
            assertEquals(oldMaster.peak, AudioStudioStore.masterPeak)
            assertEquals(oldMaster.clippedSamples, AudioStudioStore.clipCount)
        }
    }
}
