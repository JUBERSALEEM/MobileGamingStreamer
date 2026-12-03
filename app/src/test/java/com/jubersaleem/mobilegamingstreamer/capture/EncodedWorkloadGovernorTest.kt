package com.jubersaleem.mobilegamingstreamer.capture
import org.junit.Assert.*
import org.junit.Test
class EncodedWorkloadGovernorTest {
    private fun signal(id: String = "a", pressure: Boolean = false, fps: Int = 60) = EncodedWorkloadGovernor.Signal(id, fps, pressure)
    @Test fun normalAndUnknownObservationsDoNotInventPressure() {
        val g = EncodedWorkloadGovernor()
        assertEquals(60, g.update(0, null, null, listOf(signal())).getValue("a").fps)
        assertEquals(60, g.update(20_000, 4, 0, listOf(signal())).getValue("a").fps)
    }
    @Test fun criticalEvidenceImmediatelyBoundsActualEncodedAdmission() {
        val d = EncodedWorkloadGovernor().update(10, 4, 10, listOf(signal())).getValue("a")
        assertEquals(15, d.fps); assertEquals(EncodedWorkloadGovernor.Tier.CRITICAL, d.tier)
        assertTrue(d.message.contains("15 FPS admission cap"))
    }
    @Test fun sustainedLocalConsumerPressureDoesNotDegradeHealthySibling() {
        val g = EncodedWorkloadGovernor(); val signals = listOf(signal(pressure=true), signal("b"))
        assertEquals(60, g.update(0, 0, 0, signals).getValue("a").fps)
        val d = g.update(10_000, 0, 10_000, signals)
        assertEquals(30, d.getValue("a").fps); assertEquals(60, d.getValue("b").fps)
    }
    @Test fun warningCannotOscillateQualityAndThermalRecoveryNeedsFreshCoolEvidence() {
        val g = EncodedWorkloadGovernor()
        g.update(0, 4, 0, listOf(signal()))
        assertEquals(15, g.update(200_000, null, null, listOf(signal())).getValue("a").fps)
        g.update(210_000, 0, 210_000, listOf(signal()))
        assertEquals(15, g.update(329_999, 0, 329_999, listOf(signal())).getValue("a").fps)
        assertEquals(30, g.update(330_000, 0, 330_000, listOf(signal())).getValue("a").fps)
        assertEquals(45, g.update(450_000, 0, 450_000, listOf(signal())).getValue("a").fps)
        assertEquals(60, g.update(570_000, 0, 570_000, listOf(signal())).getValue("a").fps)
    }
    @Test fun capNeverRaisesLowRequestedProfiles() {
        assertEquals(10, EncodedWorkloadGovernor().update(0, 4, 0, listOf(signal(fps=10))).getValue("a").fps)
    }
    @Test fun removedOutputDoesNotContaminateNewSessionIdentity() {
        val g = EncodedWorkloadGovernor(); g.update(0, 4, 0, listOf(signal()))
        g.update(1, 0, 1, emptyList())
        assertEquals(60, g.update(2, 0, 2, listOf(signal())).getValue("a").fps)
    }
}
