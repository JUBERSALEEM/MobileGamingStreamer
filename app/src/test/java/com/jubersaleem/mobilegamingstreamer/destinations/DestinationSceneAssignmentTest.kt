package com.jubersaleem.mobilegamingstreamer.destinations

import com.jubersaleem.mobilegamingstreamer.capture.DestinationRouting
import com.jubersaleem.mobilegamingstreamer.capture.DualOutputPlan
import org.junit.Assert.*
import org.junit.Test

class DestinationSceneAssignmentTest {
    @Test fun sceneAssignmentSurvivesPreferenceCodecWithoutRewritingLegacyRecords() {
        val profiles = mapOf("youtube" to DestinationProfile(sceneId = "landscape scene"),
            "rtmp" to DestinationProfile(orientation = OutputOrientation.PORTRAIT, sceneId = "portrait/scene"))
        assertEquals(profiles, DestinationProfileCodec.decode(DestinationProfileCodec.encode(profiles)))
        val legacy = DestinationProfileCodec.encode(mapOf("legacy" to DestinationProfile()))
        assertEquals("", DestinationProfileCodec.decode(legacy).getValue("legacy").sceneId)
    }
    @Test fun sceneAssignmentSurvivesActualServicePlanHandoff() {
        val profiles = listOf("youtube" to DestinationProfile(sceneId = "wide"),
            "rtmp" to DestinationProfile(orientation = OutputOrientation.PORTRAIT, sceneId = "tall"))
        val plan = DestinationPlanCodec.build(profiles.map { (id, profile) ->
            DestinationPlanCodec.BoundOutput(id, profile, true, "rtmps://example.invalid/live/test")
        })
        val decoded = requireNotNull(DestinationPlanCodec.decode(DestinationPlanCodec.encode(plan)))
        assertEquals(listOf("wide", "tall"), decoded.entries.map { it.toProfile().sceneId })
        assertEquals(listOf(false, true), decoded.entries.map { it.isPortrait() })
    }
    @Test fun differentScenesCannotSilentlyShareOneEncodedCompositionEvenAtSameGeometry() {
        val a = DestinationProfile(sceneId = "gameplay")
        val b = a.copy(sceneId = "brb")
        assertFalse(DestinationProfileRules.sameOutput(a, b))
        assertFalse(DualOutputPlan.sameRendering(a, b))
        val routed = DestinationRouting.route(listOf(
            DestinationRouting.Requested("a", "YouTube", a, true),
            DestinationRouting.Requested("b", "RTMP", b, true)), capabilityProbe = { true })
        assertTrue(routed.isStartable)
        assertTrue(routed.usesIndependentPipelines)
    }
    @Test fun sameSceneAndSameProfileCanStillShareEncoder() {
        val profile = DestinationProfile(sceneId = "same")
        val routed = DestinationRouting.route(listOf(
            DestinationRouting.Requested("a", "YouTube", profile, true),
            DestinationRouting.Requested("b", "RTMP", profile, true)), capabilityProbe = { true })
        assertTrue(routed.isStartable)
        assertFalse(routed.usesIndependentPipelines)
    }
}
