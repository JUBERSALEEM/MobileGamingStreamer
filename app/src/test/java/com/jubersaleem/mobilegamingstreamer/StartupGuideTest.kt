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
    @Test fun profileReadbackIncludesGeometryFpsAndBitrate() {
        val text=StartupGuide.profileLine(DestinationProfile(orientation=OutputOrientation.PORTRAIT,quality="1080p",fps=60,videoBitrateKbps=9000))
        for(value in listOf("PORTRAIT","1080","1920","60 FPS","9000 kbps","manual target")) assertTrue(text.contains(value))
    }
}
