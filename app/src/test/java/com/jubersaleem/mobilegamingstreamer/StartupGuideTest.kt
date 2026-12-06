package com.jubersaleem.mobilegamingstreamer

import com.jubersaleem.mobilegamingstreamer.capture.*
import com.jubersaleem.mobilegamingstreamer.destinations.*
import org.junit.Assert.*
import org.junit.Test

class StartupGuideTest {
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
