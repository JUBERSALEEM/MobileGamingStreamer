package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.*
import org.junit.Assert.*
import org.junit.Test

class EncoderGroupPlanTest {
    private val p=DestinationProfile()
    private fun m(id:String, profile:DestinationProfile=p, iframe:Int=2)=EncoderGroupPlan.Member(id,profile,iframe)
    @Test fun twoCompatibleDestinationsAndPortraitUseTwoActualGroups() {
        val groups=EncoderGroupPlan.groups(listOf(m("a"),m("b"),m("c",p.copy(orientation=OutputOrientation.PORTRAIT))))
        assertEquals(listOf(listOf("a","b"),listOf("c")),groups.map { it.map { m->m.id } })
    }
    @Test fun everyMaterialFieldPreventsFalseSharing() {
        val variants=listOf(p.copy(quality="720p"),p.copy(fps=30),p.copy(videoBitrateKbps=1234),
            p.copy(encoderName="different"),p.copy(sceneId="other"),p.copy(scaling=ScalingMode.CROP),
            p.copy(cropPanPercent=10),p.copy(cropTiltPercent=10),p.copy(audioSampleRate=44100),p.copy(audioStereo=false))
        for (v in variants) if(v!=p) assertEquals(2,EncoderGroupPlan.groups(listOf(m("a"),m("b",v))).size)
        assertEquals(2,EncoderGroupPlan.groups(listOf(m("a"),m("b",iframe=4))).size)
    }
    @Test fun defaultAndExplicitEquivalentBitratesShare() {
        assertEquals(1,EncoderGroupPlan.groups(listOf(m("a"),m("b",p.copy(videoBitrateKbps=p.effectiveVideoBitrateKbps())))).size)
    }
    @Test fun retirementAndReadmissionNeverMutateExistingSnapshot() {
        val original=listOf(m("a"),m("b"),m("c",p.copy(sceneId="portrait")))
        val before=EncoderGroupPlan.groups(original)
        val after=EncoderGroupPlan.groups(original.filter { it.id!="a" });assertEquals("b",after[0][0].id)
        assertEquals("a",before[0][0].id);assertEquals(before,EncoderGroupPlan.groups(original))
    }
}
