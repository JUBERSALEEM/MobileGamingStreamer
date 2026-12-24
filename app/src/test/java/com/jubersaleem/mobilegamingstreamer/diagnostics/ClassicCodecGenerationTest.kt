package com.jubersaleem.mobilegamingstreamer.diagnostics

import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Phase 03B final two-defect correction: classic/shared codec-generation
 * initialization and all-8-destination failure counter isolation.
 *
 * The Android MediaCodec/MediaProjection lifecycle cannot be executed on a
 * local JVM; generation fencing is tested directly on Probe and the Java/Kotlin
 * lifecycle wiring is pinned by source contracts.
 */
class ClassicCodecGenerationTest {
    @After fun cleanup() { Probe.configure(false) }

    private fun root(relative: String): File {
        val candidates = listOf(
            File(relative),
            File("../$relative"),
            File("/home/user/MobileGamingStreamer/$relative")
        )
        return candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $relative")
    }

    private fun classicBase(): String = root(
        "rootencoder-library/src/main/java/com/pedro/library/base/DisplayBase.java").readText()
    private fun streamBase(): String = root(
        "rootencoder-library/src/main/java/com/pedro/library/base/StreamBase.kt").readText()
    private fun service(): String = root(
        "app/src/main/java/com/jubersaleem/mobilegamingstreamer/capture/RtmpBroadcastService.kt").readText()
    private fun recording(): String = root(
        "app/src/main/java/com/jubersaleem/mobilegamingstreamer/diagnostics/PipelineRecording.kt").readText()

    @Test fun newCodecGenerationIsPositiveUniqueAndClearsPreviousEvidence() {
        Probe.configure(false)
        Probe.clearCodecIdentity()
        assertEquals(0L, Probe.currentCodecGeneration())
        val first = Probe.newCodecGeneration()
        assertTrue(first > 0L)
        Probe.recordVideoFormat(first, "video/avc", 1920, 1080)
        Probe.recordObservedParameterSetCodec(first, "avc")
        assertEquals("video/avc", Probe.codecIdentityFor(first)?.formatMime)
        assertEquals("avc", Probe.codecIdentityFor(first)?.parameterSetCodec)

        val second = Probe.newCodecGeneration()
        assertTrue(second > first)
        assertNull(Probe.codecIdentityFor(first))
        assertEquals(second, Probe.currentCodecGeneration())
        assertNull(Probe.codecIdentityFor(second)?.formatMime)
        assertNull(Probe.codecIdentityFor(second)?.verifiedCodec)
        // No previous-session MIME or parameter-set identity is exposed as current.
        Probe.recordVideoFormat(second, "video/hevc")
        Probe.recordObservedParameterSetCodec(second, "hevc")
        assertEquals("hevc", Probe.codecIdentityFor(second)?.verifiedCodec)
        assertNull(Probe.codecIdentityFor(first))
    }

    @Test fun retiredGenerationCallbacksAndRecordingToggleCannotContaminateCurrentEvidence() {
        val old = Probe.newCodecGeneration()
        Probe.recordVideoFormat(old, "video/avc")
        Probe.recordObservedParameterSetCodec(old, "avc")
        val current = Probe.newCodecGeneration()
        Probe.recordVideoFormat(current, "video/hevc")
        Probe.recordObservedParameterSetCodec(current, "hevc")

        // Late callbacks from retired generation rejected.
        Probe.recordVideoFormat(old, "video/avc")
        Probe.recordObservedParameterSetCodec(old, "avc")
        assertEquals("video/hevc", Probe.codecIdentityFor(current)?.formatMime)
        assertEquals("hevc", Probe.codecIdentityFor(current)?.verifiedCodec)

        // Starting explicit diagnostics mid-session (Probe.configure(true)) must
        // preserve the still-active encoder generation's verified evidence.
        Probe.configure(true)
        assertEquals(current, Probe.currentCodecGeneration())
        assertEquals("video/hevc", Probe.codecIdentityFor(current)?.formatMime)
        assertEquals("hevc", Probe.codecIdentityFor(current)?.verifiedCodec)

        // Stopping diagnostics / release clears evidence so a restart inherits nothing.
        Probe.configure(false)
        Probe.clearCodecIdentity()
        assertEquals(0L, Probe.currentCodecGeneration())
        assertNull(Probe.codecIdentityFor(current))
        val restarted = Probe.newCodecGeneration()
        assertTrue(restarted > current)
        assertNull(Probe.codecIdentityFor(restarted)?.formatMime)
        assertNull(Probe.codecIdentityFor(restarted)?.verifiedCodec)
    }

    @Test fun classicBaseEstablishesGenerationBeforeFormatCallbacksAndFencesResetAndStop() {
        val b = classicBase()
        val prepareStart = b.indexOf("public boolean prepareVideo(int width, int height, int fps, int bitrate, int rotation, int dpi,")
        val prepareEncoder = b.indexOf("videoEncoder.prepareVideoEncoder(", prepareStart)
        val beginInPrepare = b.indexOf("beginCodecEvidenceGeneration();", prepareStart)
        assertTrue("prepareVideo must establish codec generation", beginInPrepare in prepareStart until prepareEncoder)
        assertTrue(b.contains("if (!videoInitialized) {\n        clearCodecEvidenceGeneration();"))
        assertTrue(b.contains("public void stopStream() {\n    // A recording that stays active keeps its live codec generation."))
        val resetStart = b.indexOf("public boolean resetVideoEncoder()")
        val resetEnd = b.indexOf("public boolean resetAudioEncoder()", resetStart)
        val resetBody = b.substring(resetStart, resetEnd)
        assertTrue(resetBody.contains("clearCodecEvidenceGeneration();"))
        assertTrue(resetBody.contains("videoEncoder.setDiagnosticGenerationHook("))
        assertTrue(resetBody.contains("beginCodecEvidenceGeneration()"))
        assertTrue(b.contains("private void beginCodecEvidenceGeneration()"))
        assertTrue(b.contains("long generation = VideoPipelineProbe.beginOwnerCodecGeneration(codecOwnerId);"))
        assertTrue(b.contains("codecEvidenceGeneration = generation;"))
        assertTrue(b.contains("public android.media.MediaFormat diagnosticVideoFormat(long generation)"))
        assertTrue(b.contains("return generation > 0L && generation == codecEvidenceGeneration ? diagnosticVideoFormat : null;"))
        val formatBody = b.substring(b.indexOf("public void onVideoFormat("))
        assertTrue("onVideoFormat must fence to positive codecEvidenceGeneration",
            formatBody.contains("long generation = codecEvidenceGeneration;") &&
                formatBody.contains("if (generation <= 0L) return;"))
        assertTrue("onVideoInfo must fence to codecEvidenceGeneration",
            b.substring(b.indexOf("public void onVideoInfo(")).contains("long generation = codecEvidenceGeneration;"))
    }

    @Test fun streamBaseUsesUniqueGenerationsOnPrepareResetAndStop() {
        val s = streamBase()
        assertTrue(s.contains(".beginOwnerCodecGeneration(codecOwnerId)") && s.contains("VideoPipelineProbe"))
        assertTrue(s.contains("fun diagnosticVideoFormat(generation: Long): MediaFormat?"))
        assertTrue(s.contains("clearDiagnosticCodecGeneration()"))
        assertTrue(s.contains("beginDiagnosticCodecGeneration()"))
        assertTrue("classic onVideoFormat must fence to the active generation",
            s.contains("val generation = diagnosticCodecGeneration") &&
                s.contains("if (generation <= 0L) return") &&
                s.contains("VideoPipelineProbe") && s.contains(".recordOwnerVideoFormat(codecOwnerId, generation, mime"))
        val prepare = s.substring(s.indexOf("fun prepareVideo("), s.indexOf("fun prepareAudio("))
        assertTrue(prepare.indexOf("beginDiagnosticCodecGeneration()") <
            prepare.indexOf("videoEncoder.prepareVideoEncoder("))
        val reset = s.substring(s.indexOf("fun resetVideoEncoder()"), s.indexOf("fun resetAudioEncoder()"))
        assertTrue(reset.contains("clearDiagnosticCodecGeneration()"))
        assertTrue(reset.contains("beginDiagnosticCodecGeneration()"))
        val stop = s.substring(s.indexOf("fun stopStream(): Boolean"), s.indexOf("fun startRecord("))
        assertTrue(stop.contains("clearDiagnosticCodecGeneration()"))
        assertTrue(stop.contains("reprepareEncodersWithFreshGeneration()"))
        val release = s.substring(s.indexOf("fun release()"), s.indexOf("fun resetAudioEncoder()"))
        assertTrue(release.contains("clearDiagnosticCodecGeneration()"))
    }

    @Test fun ledgerCapacityUsesAuthoritativeMaxDestinationsAndStableExtraSlots() {
        val svc = service()
        assertTrue(svc.contains(".DestinationFailureLedger(\n            com.jubersaleem.mobilegamingstreamer.destinations.CustomDestinationPolicy.MAX_DESTINATIONS)"))
        assertTrue(svc.contains("DiagnosticDestination(status, slot.index + 3, slot.index + 2)"))
        assertTrue(svc.contains("diagnosticFailureLedger.counter(destinationSlot)?.observe("))
        assertFalse(svc.contains("diagnosticFailureLedger.counter(index)"))
        assertTrue(recording().contains(".CustomDestinationPolicy.MAX_DESTINATIONS).map { d ->"))
        assertFalse(recording().contains("val safe = values.take(3)"))
    }
}
