package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Audio sequencing, ownership and failure reporting (Directive Priority 1).
 *
 * Pure rules are tested directly. Ordering and ownership inside the Android
 * engine cannot run on the JVM, so those are pinned against the source. Both
 * kinds of test name the rule they protect.
 */
class AudioSequencingTest {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    /** The text of one function body, from its declaration to the next declaration. */
    private fun body(source: String, signature: String): String {
        val start = source.indexOf(signature)
        assertTrue("missing function: $signature", start >= 0)
        val next = source.indexOf("\n    private fun ", start + signature.length)
        val nextPublic = source.indexOf("\n    fun ", start + signature.length)
        val candidates = listOf(next, nextPublic).filter { it > 0 }
        val end = if (candidates.isEmpty()) source.length else candidates.min()
        return source.substring(start, end)
    }

    // ---- which leg failed, in words the user can act on ----------------

    @Test
    fun eachFailedLegNamesItselfInItsRefusal() {
        val mic = AudioStartFailure.refusalText(AudioLeg.MICROPHONE)
        val game = AudioStartFailure.refusalText(AudioLeg.GAME_AUDIO)
        val encoder = AudioStartFailure.refusalText(AudioLeg.ENCODER)
        assertTrue(mic.startsWith("the microphone did not start"))
        assertTrue(game.startsWith("game audio capture did not start"))
        assertTrue(encoder.startsWith("the audio encoder did not start"))
        assertFalse("the microphone and game messages must differ", mic == game)
    }

    @Test
    fun anUnknownLegKeepsTheGenericMessageUnchanged() {
        assertEquals(AudioStartFailure.UNKNOWN_LEG_MESSAGE, AudioStartFailure.refusalText(null))
        assertTrue(
            AudioStartFailure.UNKNOWN_LEG_MESSAGE.startsWith(
                "microphone or game audio did not start."
            )
        )
    }

    @Test
    fun everyRefusalSaysWhatToDoNext() {
        for (leg in AudioLeg.values()) {
            assertTrue(
                "refusal for $leg must tell the user the next step",
                AudioStartFailure.refusalText(leg).contains("start")
            )
        }
    }

    // ---- ownership: the engine releases only what it started -----------

    @Test
    fun theEngineRecordsTheLegItFailedOnAndResetsItEachStart() {
        val engine = src("capture/DualOutputEngine.kt")
        val startAudio = body(engine, "private fun startAudio(): Boolean = synchronized(audioLifecycleLock) {")
        assertTrue(
            "startAudio must clear the previous failure before it starts",
            startAudio.indexOf("audioFailureLeg = null") in 0 until startAudio.indexOf("source.init(")
        )
        assertTrue(
            "a failed init must record the mixed source's failed leg",
            startAudio.contains("(source as? ProcessedMixAudioSource)?.failedLeg")
        )
        assertTrue(
            "a failed encoder prepare must record the encoder leg",
            startAudio.contains("audioFailureLeg = AudioLeg.ENCODER")
        )
    }

    @Test
    fun theRefusalUsesTheRecordedLeg() {
        val engine = src("capture/DualOutputEngine.kt")
        assertTrue(
            "start() must refuse with the leg-specific text, not one generic line",
            engine.contains("refusal = AudioStartFailure.refusalText(audioFailureLeg)")
        )
    }

    @Test
    fun theMixedSourceResetsItsLegOnEveryCreateAndRecordsEachFailure() {
        val mixed = src("capture/ProcessedMixAudioSource.kt")
        val create = body(mixed, "override fun create(")
        assertTrue("create() must reset the leg before it runs", create.contains("failedLeg=null"))
        assertTrue(
            "the microphone failure must be recorded",
            create.contains("failedLeg=AudioLeg.MICROPHONE")
        )
        assertTrue(
            "the playback failure must be recorded",
            create.contains("failedLeg=AudioLeg.GAME_AUDIO")
        )
    }

    // ---- teardown ordering: audio stops before its transports go -------

    @Test
    fun audioStopsBeforeAnyTransportIsReleased() {
        val engine = src("capture/DualOutputEngine.kt")
        val release = body(engine, "private fun releaseInternal(")
        val audioStop = release.indexOf("stopAudio()")
        val transportRelease = release.indexOf("pipeline.output.releaseWith(")
        assertTrue("releaseInternal must stop audio", audioStop >= 0)
        assertTrue("releaseInternal must release transports", transportRelease >= 0)
        assertTrue(
            "audio must stop before the transports it feeds are released",
            audioStop < transportRelease
        )
    }

    @Test
    fun aLateAudioBufferAfterReleaseIsDropped() {
        val engine = src("capture/DualOutputEngine.kt")
        val callback = engine.substringAfter("override fun getAudioData(audioBuffer:")
            .substringBefore("override fun onAudioFormat(")
        val guard = callback.indexOf("if (released.get()) return")
        assertTrue("release must be checked before observation and before any transport send",
            guard >= 0 && guard < callback.indexOf("audioProgress.record(") &&
                guard < callback.indexOf("AudioDestinationFanout.deliver(inputs,"))
    }

    @Test
    fun aDeliveryFailureDuringTeardownIsNotReportedAsAFault() {
        val engine = src("capture/DualOutputEngine.kt")
        val delivery = body(engine, "private fun audioDeliveryFailed(")
        val fault = body(engine, "private fun outputFaulted(")
        assertTrue(delivery.contains("if (released.get()) return"))
        assertTrue(fault.contains("if (released.get()) return"))
    }

    @Test
    fun theSharedAudioSourceIsReleasedOnlyByTheOwnerThatStartedIt() {
        val engine = src("capture/DualOutputEngine.kt")
        val stop = body(engine, "private fun stopAudio() = synchronized(audioLifecycleLock) {")
        assertTrue(
            "stopAudio must release the shared source only when this engine took it over",
            stop.indexOf("if (audioOwned)") in 0 until stop.indexOf("audioSource?.release()")
        )
    }
}
