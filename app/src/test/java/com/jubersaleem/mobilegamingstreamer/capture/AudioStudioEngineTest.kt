package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AudioStudioEngineTest {
    @Test fun nonFiniteAndExtremeGainsAreValidated() {
        val s=AudioStudioSettings(micGain=Float.NaN,gameGain=99f,masterGain=-1f,gameBass=Float.POSITIVE_INFINITY).validated()
        assertEquals(1f,s.micGain);assertEquals(2f,s.gameGain);assertEquals(0f,s.masterGain);assertEquals(0f,s.gameBass)
    }
    @Test fun gameBypassIsBitExactAndDoesNotMutateCaptureBuffer() {
        val input=ByteArray(960){it.toByte()};val copy=input.copyOf()
        val output=StereoGameProcessor(48000,2).process(input,AudioStudioSettings())
        assertTrue(input.contentEquals(output));assertTrue(input.contentEquals(copy));assertTrue(input!==output)
    }
    @Test fun microphoneSoftwareBypassIsBitExact() {
        val input=ByteArray(960){it.toByte()}
        assertTrue(input.contentEquals(VoiceOptimizer(48000,2).process(input,settings=AudioStudioSettings(microphone=false))))
    }
    @Test fun ownedGameAndMasterProcessingMatchesCopyApiOverChangingSettings() {
        val rng = java.util.Random(42)
        for (channels in 1..2) {
            val gameReference = LegacyStereoGameProcessor(48000, channels)
            val gameOwned = StereoGameProcessor(48000, channels)
            val masterReference = LegacyStreamMasterProcessor(channels)
            val masterOwned = StreamMasterProcessor(channels)
            repeat(500) { n ->
                val input = ByteArray((1 + rng.nextInt(80)) * channels * 2).also(rng::nextBytes)
                val settings = AudioStudioSettings(game = n % 4 != 0, gameBass = (n % 3 - 1) * .15f,
                    gameClarity = (n % 3 - 1) * .1f, gameDynamics = n % 3 == 0,
                    masterGain = if (n % 2 == 0) .7f else 1.5f, limiter = n % 5 != 0)
                val original = input.copyOf()
                val expected = gameReference.process(input, settings)
                val owned = input.copyOf()
                assertTrue(gameOwned.processOwned(owned, settings) === owned)
                assertTrue(expected.contentEquals(owned))
                assertTrue(input.contentEquals(original))
                val mastered = masterReference.process(expected, settings)
                assertTrue(masterOwned.processOwned(owned, settings) === owned)
                assertTrue(mastered.contentEquals(owned))
                assertEquals(masterReference.peak, masterOwned.peak)
                assertEquals(masterReference.clippedSamples, masterOwned.clippedSamples)
            }
        }
    }

    @Test fun masterZeroSilencesBothChannels() {
        val input=ByteArray(960){50};assertTrue(StreamMasterProcessor(2).process(input,AudioStudioSettings(masterGain=0f)).all{it==0.toByte()})
    }
    @Test fun ceilingProtectsBothChannelsAndCountsOverload() {
        val input=ByteArray(960);for(i in input.indices step 2){input[i]=0xff.toByte();input[i+1]=0x7f}
        val processor=StreamMasterProcessor(2);val out=processor.process(input,AudioStudioSettings(masterGain=1.5f))
        for(i in out.indices step 2) assertTrue(sample(out,i)<=31000)
        assertTrue(processor.clippedSamples>0);assertTrue(processor.peak>1f)
    }
    @Test fun competitiveProfilePreservesAntiphaseStereo() {
        val input=ByteArray(960);for(i in input.indices step 4){input[i]=0x10;input[i+1]=0x27;input[i+2]=0xf0.toByte();input[i+3]=0xd8.toByte()}
        val out=StereoGameProcessor(48000,2).process(input,AudioStudioSettings.gamePreset("Competitive Gaming"))
        for(i in out.indices step 4) assertTrue(abs(sample(out,i)+sample(out,i+2))<=1)
        assertTrue(AudioStudioSettings.gamePreset("Competitive Gaming").gameBass<=0)
    }
    @Test fun independentGainZeroDoesNotEraseOtherSource() {
        val mic=ByteArray(960){15};val game=ByteArray(960){25}
        assertTrue(Pcm16AudioMixer.mix(mic,game,0f,1f).any{it!=0.toByte()})
        assertTrue(Pcm16AudioMixer.mix(mic,game,1f,0f).any{it!=0.toByte()})
        assertTrue(Pcm16AudioMixer.mix(mic,game,0f,0f).all{it==0.toByte()})
    }
    @Test fun invalidFormatRefused() {
        var rejected=false;try{StereoGameProcessor(0,3)}catch(_:IllegalArgumentException){rejected=true};assertTrue(rejected)
    }
    private fun sample(b:ByteArray,i:Int)=((b[i].toInt() and 255) or (b[i+1].toInt() shl 8)).toShort().toInt()
}
