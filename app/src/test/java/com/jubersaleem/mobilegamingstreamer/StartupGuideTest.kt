package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.capture.*
import com.jubersaleem.mobilegamingstreamer.destinations.*
import org.junit.Assert.*
import org.junit.Test

class StartupGuideTest {
    @Test fun autoNavigationOmitsOptionalTuningButKeepsMetadataAndOrientation() {
        assertEquals(listOf("DESTINATIONS", "METADATA", "ORIENTATION", "SCENES", "OUTPUT"),
            StartupGuide.stepsFor(StreamingMode.AUTO))
        assertEquals("METADATA", StartupGuide.next("DESTINATIONS", StreamingMode.AUTO))
        assertEquals("ORIENTATION", StartupGuide.next("METADATA", StreamingMode.AUTO))
        assertEquals("ORIENTATION", StartupGuide.previous("SCENES", StreamingMode.AUTO))
        assertEquals("Step 3 / 5 · Orientation", StartupGuide.label("ORIENTATION", StreamingMode.AUTO))
        assertEquals("Optional tuning · Resolution", StartupGuide.label("RESOLUTION", StreamingMode.AUTO))
    }

    @Test fun setupNavigationIsBidirectionalAndStopsBeforeConsent() {
        assertEquals(null, StartupGuide.previous("DESTINATIONS"))
        assertEquals(null, StartupGuide.next("OUTPUT"))
        StartupGuide.steps.zipWithNext().forEach { (a,b) ->
            assertEquals(b,StartupGuide.next(a))
            assertEquals(a,StartupGuide.previous(b))
        }
        assertEquals(null,StartupGuide.next("ENCODER"))
        assertFalse(StartupGuide.isSetup("LIVE"))
    }
    @Test fun consentIncludesEveryReviewedMetadataAndPictureValue() {
        val review=StartupGuideReview()
        val meta=BroadcastMetadata(title="Title",description="Description",tags="tag")
        val base=review.consentDetail(meta,"STANDARD")
        assertFalse(base==review.consentDetail(meta.copy(title="Other"),"STANDARD"))
        assertFalse(base==review.consentDetail(meta.copy(description="Other"),"STANDARD"))
        assertFalse(base==review.consentDetail(meta.copy(tags="other"),"STANDARD"))
        assertFalse(base==review.consentDetail(meta,"ENHANCED"))
        assertTrue(base.contains("local only, not published"))
    }
    @Test fun sessionDemandIsPartOfTheReviewAndCannotBeMistakenForNetworkQualification() {
        val evidence = DeviceEncoderEvidence(true, listOf(AvcEncoderFacts("codec", SizeRateQuery { _, _, _ -> true }, 1)))
        val p = DestinationProfile(quality = "720p", fps = 30, videoBitrateKbps = 3000)
        val report = StreamingProfileSelector.selectAll(listOf(StreamRequest("a", "A", p), StreamRequest("b", "B", p)), StreamingMode.AUTO, evidence)
        val review = StartupGuideReview(resourceNote = report.resourceEstimate!!.summary())
        val detail = review.consentDetail(BroadcastMetadata(), "STANDARD")
        assertTrue(detail.contains("6256 kbps combined media targets"))
        assertTrue(detail.contains("1 video encoder group"))
        assertTrue(detail.contains("capacity, destination reachability and sustained device performance are not measured"))
        assertFalse(detail == review.copy(resourceNote = null).consentDetail(BroadcastMetadata(), "STANDARD"))
    }
    @Test fun networkSnapshotIsNeverAnUplinkOrDestinationCertification() {
        assertEquals(StartupNetworkEvidence.State.UNKNOWN, StartupNetworkEvidence.classify(false, true, true))
        assertEquals(StartupNetworkEvidence.State.UNKNOWN, StartupNetworkEvidence.classify(true, false, true))
        assertEquals(StartupNetworkEvidence.State.NO_INTERNET_CAPABILITY, StartupNetworkEvidence.classify(true))
        assertEquals(StartupNetworkEvidence.State.INTERNET_UNVALIDATED, StartupNetworkEvidence.classify(true, true))
        assertEquals(StartupNetworkEvidence.State.VALIDATED, StartupNetworkEvidence.classify(true, true, true))
        assertEquals(StartupNetworkEvidence.State.CAPTIVE_PORTAL, StartupNetworkEvidence.classify(true, true, false, true))
        assertEquals(StartupNetworkEvidence.State.UNKNOWN, StartupNetworkEvidence.classify(true, true, true, true))
        StartupNetworkEvidence.State.entries.forEach { state ->
            val note = StartupNetworkEvidence.describe(state)
            assertTrue(note.contains("not a destination connection test"))
            assertTrue(note.contains("upload capacity and receiver playback are not measured"))
            assertTrue(note.contains("can change before publication"))
        }
        val unknown = StartupGuideReview(networkNote = StartupNetworkEvidence.describe(StartupNetworkEvidence.State.UNKNOWN))
        val validated = unknown.copy(networkNote = StartupNetworkEvidence.describe(StartupNetworkEvidence.State.VALIDATED))
        assertFalse(unknown.consentDetail(BroadcastMetadata(), "STANDARD") == validated.consentDetail(BroadcastMetadata(), "STANDARD"))
    }
    @Test fun profileReadbackIncludesGeometryFpsAndBitrate() {
        val text=StartupGuide.profileLine(DestinationProfile(orientation=OutputOrientation.PORTRAIT,quality="1080p",fps=60,videoBitrateKbps=9000))
        for(value in listOf("PORTRAIT","1080","1920","60 FPS","9000 kbps","manual target")) assertTrue(text.contains(value))
    }
    @Test fun consentChangesForEverySelectedAudioAndEncoderSetting() {
        val evidence = DeviceEncoderEvidence(true, listOf(AvcEncoderFacts("codec", SizeRateQuery { _, _, _ -> true }, 1)))
        fun detail(profile: DestinationProfile): String {
            val selection = StreamingProfileSelector.selectOne("one", "One", profile, StreamingMode.CUSTOM, evidence)
            val output = StartupGuideOutput("one", "One", profile, profile, selection, "shared encoder")
            return StartupGuideReview(outputs = listOf(output)).consentDetail(BroadcastMetadata(), "STANDARD")
        }
        val original = DestinationProfile(quality = "1080p", fps = 30, videoBitrateKbps = 6000)
        val base = detail(original)
        for (changed in listOf(original.copy(audioStereo = false), original.copy(audioSampleRate = 44100),
            original.copy(audioBitrateKbps = 192), original.copy(encoderName = "codec"))) {
            assertFalse(base == detail(changed))
        }
        assertTrue(base.contains("48000 Hz"))
        assertTrue(base.contains("128 kbps"))
    }
}
