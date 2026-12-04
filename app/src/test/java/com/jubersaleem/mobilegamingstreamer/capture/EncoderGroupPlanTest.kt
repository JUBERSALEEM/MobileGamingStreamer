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
    /** Video picture/bitstream differences must each open their own group. */
    @Test fun everyVideoFieldPreventsFalseSharing() {
        val variants=listOf(p.copy(quality="720p"),p.copy(fps=30),p.copy(videoBitrateKbps=1234),
            p.copy(encoderName="different"),p.copy(sceneId="other"),p.copy(scaling=ScalingMode.CROP),
            p.copy(cropPanPercent=10),p.copy(cropTiltPercent=10))
        for (v in variants) if(v!=p) assertEquals(2,EncoderGroupPlan.groups(listOf(m("a"),m("b",v))).size)
        assertEquals(2,EncoderGroupPlan.groups(listOf(m("a"),m("b",iframe=4))).size)
    }
    /**
     * T18: audio policy is a single shared session-level AAC encoder, so audio-only
     * differences must NOT force a second video encoder group. They share one video
     * group; the UI still reports the audio difference via sameOutput.
     */
    @Test fun audioOnlyDifferencesDoNotSplitVideoEncoderGroups() {
        val audioVariants=listOf(p.copy(audioBitrateKbps=192),p.copy(audioSampleRate=44100),
            p.copy(audioStereo=false),p.copy(audioCodec="aac"))
        for (v in audioVariants) {
            assertEquals("audio-only field must not split the video encoder group",
                1,EncoderGroupPlan.groups(listOf(m("a"),m("b",v))).size)
        }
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
