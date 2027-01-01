package com.jubersaleem.mobilegamingstreamer.capture
import org.junit.Assert.*
import org.junit.Test
class EncodedWorkloadGovernorTest {
    @Test fun normalAndUnknownObservationsDoNotInventPressure() {
        val g = EncodedWorkloadGovernor()
        assertEquals(60, g.update(0, null, null, null, listOf(signal())).getValue("a").fps)
        assertEquals(60, g.update(20_000, 4, 0, null, listOf(signal())).getValue("a").fps)
    }
    @Test fun criticalEvidenceImmediatelyBoundsActualEncodedAdmission() {
        val d = EncodedWorkloadGovernor().update(10, 4, 10, null, listOf(signal())).getValue("a")
        assertEquals(15, d.fps); assertEquals(EncodedWorkloadGovernor.Tier.CRITICAL, d.tier)
        assertTrue(d.message.contains("15 FPS admission cap"))
    }
    @Test fun sustainedLocalConsumerPressureDoesNotDegradeHealthySibling() {
        val g = EncodedWorkloadGovernor(); val signals = listOf(signal(pressure=true), signal("b"))
        assertEquals(60, g.update(0, 0, 0, null, signals).getValue("a").fps)
        val d = g.update(10_000, 0, 10_000, null, signals)
        assertEquals(30, d.getValue("a").fps); assertEquals(60, d.getValue("b").fps)
    }
    @Test fun warningCannotOscillateQualityAndThermalRecoveryNeedsFreshCoolEvidence() {
        val g = EncodedWorkloadGovernor()
        g.update(0, 4, 0, null, listOf(signal()))
        assertEquals(15, g.update(200_000, null, null, null, listOf(signal())).getValue("a").fps)
        g.update(210_000, 0, 210_000, null, listOf(signal()))
        // OS-confirmed thermal recovery keeps the cautious 120 s step per rung.
        assertEquals(15, g.update(319_999, 0, 319_999, null, listOf(signal())).getValue("a").fps)
        assertEquals(30, g.update(320_000, 0, 320_000, null, listOf(signal())).getValue("a").fps)
        assertEquals(45, g.update(440_000, 0, 440_000, null, listOf(signal())).getValue("a").fps)
        assertEquals(60, g.update(560_000, 0, 560_000, null, listOf(signal())).getValue("a").fps)
    }
    @Test fun provenCodecDeficitStepsDownAndRecoversInBoundedSteps() {
        val g = EncodedWorkloadGovernor()
        val pressured = signal(encoderBelowBand = true)
        val healthy = signal()
        assertEquals(60, g.update(0, 0, 0, null, listOf(pressured)).getValue("a").fps)
        assertEquals(30, g.update(10_000, 0, 10_000, null, listOf(pressured)).getValue("a").fps)
        assertEquals(30, g.update(200_000, 0, 200_000, null, listOf(healthy)).getValue("a").fps)
        assertEquals(30, g.update(210_000, 0, 210_000, null, listOf(healthy)).getValue("a").fps)
        assertEquals(45, g.update(230_000, 0, 230_000, null, listOf(healthy)).getValue("a").fps)
        assertEquals(60, g.update(260_000, 0, 260_000, null, listOf(healthy)).getValue("a").fps)
    }
    private fun signal(id: String = "a", pressure: Boolean = false, fps: Int = 60,
                       encoderBelowBand: Boolean = false) =
        EncodedWorkloadGovernor.Signal(id, fps, pressure, encoderBelowBand = encoderBelowBand)
    @Test fun capNeverRaisesLowRequestedProfiles() {
        assertEquals(10, EncodedWorkloadGovernor().update(0, 4, 0, null, listOf(signal(fps=10))).getValue("a").fps)
    }
    @Test fun removedOutputDoesNotContaminateNewSessionIdentity() {
        val g = EncodedWorkloadGovernor(); g.update(0, 4, 0, null, listOf(signal()))
        g.update(1, 0, 1, null, emptyList())
        assertEquals(60, g.update(2, 0, 2, null, listOf(signal())).getValue("a").fps)
    }
    @Test fun freshnessRejectsExpiredFutureMissingAndInvalidHeadroom() {
        assertEquals(.95f, freshThermalHeadroom(15_000, .95f, 0)!!, .0001f)
        assertNull(freshThermalHeadroom(15_001, .95f, 0))
        assertNull(freshThermalHeadroom(10, .95f, 11))
        assertNull(freshThermalHeadroom(10, .95f, null))
        assertNull(freshThermalHeadroom(10, Float.NaN, 10))
        assertNull(freshThermalHeadroom(10, -1f, 10))
    }
    @Test fun forecastHeatProxyCannotStepDownAHealthyEncoder() {
        val g = EncodedWorkloadGovernor()
        val signals = listOf(signal(fps = 30))
        g.update(0, 0, 0, freshThermalHeadroom(0, .95f, 0), signals)
        assertEquals(30, g.update(10_000, 0, 10_000,
            freshThermalHeadroom(10_000, .95f, 10_000), signals).getValue("a").fps)
        assertEquals(30, g.update(400_000, 0, 400_000, null, signals).getValue("a").fps)
        val staleOnly = EncodedWorkloadGovernor()
        staleOnly.update(100_000, 0, 100_000, freshThermalHeadroom(100_000, .95f, 1), signals)
        assertEquals(30, staleOnly.update(120_000, 0, 120_000,
            freshThermalHeadroom(120_000, .95f, 1), signals).getValue("a").fps)
    }
    // T02: the sustained-severe cap must actually reduce a 30 FPS stream, not clamp at a flat 30.
    @Test fun sustainedSeverePressureReducesThirtyFpsStreamInsteadOfNoOp() {
        val g = EncodedWorkloadGovernor()
        val sig = signal(fps = 30)
        assertEquals(30, g.update(0, 3, 0, null, listOf(sig)).getValue("a").fps)
        // Sustained severe OS pressure (status 3 for >= 10s): 30 must drop to 15, not stay 30.
        val d = g.update(10_000, 3, 10_000, null, listOf(sig)).getValue("a")
        assertEquals(15, d.fps)
        assertEquals(EncodedWorkloadGovernor.Tier.CONSTRAINED, d.tier)
        assertTrue(d.message.contains("15 FPS admission cap (requested 30)"))
    }
    // T02: a higher-FPS stream still receives the established half-request severe reduction.
    @Test fun sustainedSeverePressureScalesCapWithRequest() {
        val g = EncodedWorkloadGovernor()
        val sig = signal(fps = 60)
        g.update(0, 3, 0, null, listOf(sig))
        assertEquals(30, g.update(10_000, 3, 10_000, null, listOf(sig)).getValue("a").fps)
        val g2 = EncodedWorkloadGovernor()
        val sig48 = signal(fps = 48)
        g2.update(0, 3, 0, null, listOf(sig48))
        assertEquals(24, g2.update(10_000, 3, 10_000, null, listOf(sig48)).getValue("a").fps)
    }
    // Heat forecast trims optional work (preview/effects/slots) but never halves
    // a proven-healthy 60 FPS encoder on its own.
    @Test fun forecastHeadroomNeverHalvesHealthyEncodedCadence() {
        val g = EncodedWorkloadGovernor()
        val sig = signal(fps = 30)
        assertEquals(30, g.update(0, null, null, 0.95f, listOf(sig)).getValue("a").fps)
        val d = g.update(10_000, null, null, 0.95f, listOf(sig)).getValue("a")
        assertEquals(30, d.fps)
        assertEquals(EncodedWorkloadGovernor.Tier.NORMAL, d.tier)
        // Forecast heat remains a diagnostic/optional-work proxy, never an
        // encoded admission constraint.
        assertTrue(d.message.contains("Encoded admission target 30 FPS"))
        assertFalse(d.message.contains("forecastPressure=true"))
    }
    @Test fun forecastPressureNeverDowngradesSixtyFpsOutput() {
        val g = EncodedWorkloadGovernor()
        val sig = signal(fps = 60)
        g.update(0, null, null, 0.95f, listOf(sig))
        val d = g.update(10_000, null, null, 0.95f, listOf(sig)).getValue("a")
        assertEquals(60, d.fps)
        assertEquals(EncodedWorkloadGovernor.Tier.NORMAL, d.tier)
    }
    // Forecast must never escalate to CRITICAL (OS-only signal) and low headroom is not pressure.
    @Test fun lowForecastIsNotPressureAndForecastNeverEscalatesToCritical() {
        val g = EncodedWorkloadGovernor()
        val sig = signal(fps = 60)
        g.update(0, null, null, 0.2f, listOf(sig))
        assertEquals(60, g.update(10_000, null, null, 0.2f, listOf(sig)).getValue("a").fps)
        // NaN / negative forecast is ignored, never treated as pressure.
        val g2 = EncodedWorkloadGovernor()
        g2.update(0, null, null, Float.NaN, listOf(sig))
        assertEquals(60, g2.update(10_000, null, null, Float.NaN, listOf(sig)).getValue("a").fps)
    }
}
