package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationPlanCodec
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaConfigurationIntegrationTest {
    private val url = "rtmps://test.invalid/live/secret"
    private val selected = DestinationProfile(quality = "1080p", fps = 30, videoBitrateKbps = 6000,
        encoderName = "vendor.codec", audioBitrateKbps = 192, audioSampleRate = 44100,
        audioStereo = false, sceneId = "scene/test")
    private fun plan(vararg profiles: DestinationProfile) = DestinationPlanCodec.build(profiles.mapIndexed { i, p ->
        DestinationPlanCodec.BoundOutput("id$i", p, profiles.size > 1, url)
    })
    private fun validate(plan: DestinationPlanCodec.Decoded, independent: Boolean) = MediaExecutionConfig.problem(
        plan.entries.map { MediaExecutionConfig.Output(it.label, it.toProfile()) }, independent, true)

    @Test fun reviewedProfileSurvivesTheActualWireAndBoundary() {
        val wire = DestinationPlanCodec.encode(plan(selected))
        val decoded = DestinationPlanCodec.decode(wire)!!
        assertTrue(decoded.completeConfiguration)
        assertEquals(selected, decoded.entries.single().toProfile())
        assertNull(validate(decoded, true))
        assertNotNull(validate(decoded, false)) // shared RootEncoder cannot select a named codec
        assertFalse(decoded.toString().contains("secret"))
        assertFalse(decoded.entries.single().toString().contains("secret"))
    }
    @Test fun allOutputsMustHaveCompatibleAudioEvenWithIndependentVideo() {
        val other = selected.copy(quality = "720p", videoBitrateKbps = 4000)
        val good = DestinationPlanCodec.decode(DestinationPlanCodec.encode(plan(selected, other)))!!
        assertNull(validate(good, true))
        for (changed in listOf(other.copy(audioStereo = true), other.copy(audioSampleRate = 48000), other.copy(audioBitrateKbps = 128))) {
            val routed = DestinationRouting.route(listOf(
                DestinationRouting.Requested("a", "A", selected, true), DestinationRouting.Requested("b", "B", changed, true)))
            assertFalse(routed.isStartable)
            assertTrue(routed.refusal!!.describe().contains("audio settings differ"))
            assertNotNull(validate(DestinationPlanCodec.decode(DestinationPlanCodec.encode(plan(selected, changed)))!!, true))
        }
    }
    @Test fun invalidOrMissingFieldsAndCorruptSecondOutputRefuseWholePlan() {
        val valid = DestinationPlanCodec.encode(plan(selected, selected))
        val lines = valid.lines().toMutableList()
        lines.removeAt(2)
        assertNull(DestinationPlanCodec.decode(lines.joinToString("\n")))
        val fields = valid.lines()[1].split("\t").toMutableList()
        fields[16] = ""
        assertNull(DestinationPlanCodec.decode(valid.lines()[0] + "\n" + fields.joinToString("\t") + "\n" + valid.lines()[2]))
        assertNotNull(MediaExecutionConfig.problem(listOf(
            MediaExecutionConfig.Output("Invalid audio", selected.copy(audioCodec = "opus"))
        ), independent = true, requireSelectedBitrate = true))
        assertNotNull(validate(DestinationPlanCodec.Decoded(listOf(plan(selected).entries.single().copy(videoBitrateKbps = 0))), true))
    }
    @Test fun legacyPlansAreDistinguishedFromCompletePlans() {
        val old = "v2\nid\tLabel\t1080p\t30\tLANDSCAPE\t6000\tFIT\t0\t0\tSHARED\trtmp%3A%2F%2Ftest.invalid%2Flive%2Fkey\t11"
        val decoded = DestinationPlanCodec.decode(old)!!
        assertFalse(decoded.completeConfiguration)
    }
    @Test fun savedManualBitrateIsAnActualAutoCeiling() {
        val evidence = DeviceEncoderEvidence(true, listOf(AvcEncoderFacts("any", SizeRateQuery { _, _, _ -> true }, 2)))
        val requested = selected.copy(quality = "1440p", fps = 60, videoBitrateKbps = 4000, encoderName = "")
        for (mode in listOf(StreamingMode.AUTO, StreamingMode.PERFORMANCE, StreamingMode.HIGH_QUALITY)) {
            val result = StreamingProfileSelector.selectOne("id", "A", requested, mode, evidence)
            assertTrue(result.selected != null && result.selected!!.videoBitrateKbps <= 4000)
        }
        assertTrue(StreamingProfileSelector.selectOne("id", "A", requested.copy(fps = 45), StreamingMode.AUTO, evidence).blocked)
        val impossible = requested.copy(videoBitrateKbps = 500)
        assertTrue(StreamingProfileSelector.selectOne("id", "A", impossible, StreamingMode.AUTO, evidence).blocked)
    }
}
