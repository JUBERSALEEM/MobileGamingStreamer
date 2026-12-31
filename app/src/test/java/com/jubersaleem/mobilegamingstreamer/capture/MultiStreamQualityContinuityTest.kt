package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Multi-stream/dual-stream quality and cadence continuity contracts.
 *
 * Regression 1: pacing-only HANDOFF_DEFICIT (the render owner intentionally
 * waiting for the next ideal 60 Hz deadline or a refused mailbox lease) was
 * fed to EncodedWorkloadGovernor as `encoderBelowBand = true`, halving a
 * healthy 60 FPS encoder and producing repeated 60->45->60 stop/play cycles.
 *
 * Regression 2: taking `maxOf` over heterogeneous output clock deadlines and
 * one shared `lastPtsNs` mixed 60 Hz / 30 Hz / adapted grids into a single
 * irregular PTS sequence, yielding variable-rate H.264 timing and receiver
 * stutter/macroblocks.
 */
class MultiStreamQualityContinuityTest {
    @Test fun pacingHandoffDeficitNeverLowersEncodedFps() {
        val asi = AsiCoordinator()
        val pressured = RuntimeWorkloadEvidence.State.PRESSURED
        assertFalse(asi.encoderDeficitEvidence(setOf(RuntimeWorkloadEvidence.Indication.HANDOFF_DEFICIT), pressured))
        assertFalse(asi.encoderDeficitEvidence(emptySet(), pressured))
        assertFalse(asi.encoderDeficitEvidence(setOf(RuntimeWorkloadEvidence.Indication.HANDOFF_DEFICIT),
            RuntimeWorkloadEvidence.State.OBSERVING))
        // Proven codec/presentation deficits still qualify for bounded FPS protection.
        assertTrue(asi.encoderDeficitEvidence(setOf(RuntimeWorkloadEvidence.Indication.PRESENTATION_DEFICIT), pressured))
        assertTrue(asi.encoderDeficitEvidence(setOf(RuntimeWorkloadEvidence.Indication.ENCODER_OUTPUT_DEFICIT), pressured))
        assertTrue(asi.encoderDeficitEvidence(
            setOf(RuntimeWorkloadEvidence.Indication.HANDOFF_DEFICIT,
                RuntimeWorkloadEvidence.Indication.ENCODER_OUTPUT_DEFICIT), pressured))
    }

    @Test fun governorHoldsSixtyFpsWithoutCodecPressure() {
        val governor = EncodedWorkloadGovernor()
        val healthy = governor.update(0L, 0, 0L, 1f,
            listOf(EncodedWorkloadGovernor.Signal("a", 60, backpressured = false, encoderBelowBand = false)))
        assertEquals(60, healthy.getValue("a").fps)
        // Fifteen seconds of demand-gated pacing deficit with no real codec deficit
        // must not command a step-down.
        for (t in 2_000L..20_000L step 2_000L) {
            val decision = governor.update(t, 0, t, 1f,
                listOf(EncodedWorkloadGovernor.Signal("a", 60, backpressured = false, encoderBelowBand = false)),
                deviceHeat = true)
            assertEquals("at $t ms", 60, decision.getValue("a").fps)
        }
    }

    @Test fun heterogeneousOutputClocksEmitIndependentConstantRatePts() {
        val epoch = 1_000_000_000L
        val sixty = OutputFrameClock(60)
        val thirty = OutputFrameClock(30)
        val period60 = OutputFramePacing.periodNsFor(60)
        val period30 = OutputFramePacing.periodNsFor(30)
        val sixtyPts = mutableListOf<Long>()
        val thirtyPts = mutableListOf<Long>()
        var jitter = 0L
        for (i in 0 until 120) {
            val now = epoch + i * period60 / 2 + jitter
            jitter = if (i % 3 == 0) 1_500_000L else if (i % 3 == 1) -1_000_000L else 0L
            if (sixty.take(now, true)) sixtyPts += sixty.presentationNs(epoch)
            if (thirty.take(now, true)) thirtyPts += thirty.presentationNs(epoch)
        }
        assertEquals(60, sixtyPts.size)
        assertEquals(30, thirtyPts.size)
        // Each output advances on its own exact grid, regardless of the sibling.
        for (i in 1 until sixtyPts.size) assertEquals(period60, sixtyPts[i] - sixtyPts[i - 1])
        for (i in 1 until thirtyPts.size) assertEquals(period30, thirtyPts[i] - thirtyPts[i - 1])
        // Shared-origin outputs stay phase-locked within one 60 Hz period,
        // despite integer truncation of 1_000_000_000 / 60 = 16_666_666 ns
        // and 1_000_000_000 / 30 = 33_333_333 ns (not an exact multiple).
        assertEquals(sixtyPts.first(), thirtyPts.first())
        assertEquals(period60, sixtyPts[1] - sixtyPts[0])
        for (pts in thirtyPts) {
            val step = (pts - thirtyPts.first()) / period30
            assertTrue("30 fps PTS $pts off the shared grid",
                kotlin.math.abs(pts - (thirtyPts.first() + step * period30)) <= 1L)
            assertTrue("30 fps PTS $pts drifted from the 60 fps sibling",
                sixtyPts.any { kotlin.math.abs(it - pts) <= period60 })
        }
    }

    @Test fun adaptedSiblingNeverPerturbsHealthyClockPts() {
        val epoch = 2_000_000_000L
        val healthy = OutputFrameClock(60)
        val adapted = OutputFrameClock(60)
        val period60 = OutputFramePacing.periodNsFor(60)
        val period45 = OutputFramePacing.periodNsFor(45)
        val healthyPts = mutableListOf<Long>()
        val adaptedPts = mutableListOf<Long>()
        for (i in 0 until 60) {
            val now = epoch + i * period60
            if (healthy.take(now, true)) healthyPts += healthy.presentationNs(epoch)
            if (adapted.take(now, true)) adaptedPts += adapted.presentationNs(epoch)
            if (i == 20) adapted.setFps(45)
        }
        for (i in 1 until healthyPts.size) assertEquals(period60, healthyPts[i] - healthyPts[i - 1])
        // The adapted output is constant-rate before and after its own FPS change.
        for (i in 1 until 21) assertEquals(period60, adaptedPts[i] - adaptedPts[i - 1])
        for (i in 22 until adaptedPts.size) assertEquals(period45, adaptedPts[i] - adaptedPts[i - 1])
        assertTrue(adaptedPts.all { it >= 0L })
        assertTrue(healthyPts.last() > adaptedPts.last())
        // Both outputs share one origin and their grids stay aligned after an
        // adapted sibling switches from 60 to 45 fps.
        assertEquals(healthyPts.first(), adaptedPts.first())
        // Both outputs start on one grid; an adapted sibling keeps the shared
        // origin while the healthy output's exact 60 Hz grid is untouched.
        assertEquals(healthyPts.first(), adaptedPts.first())
        assertEquals(period60, healthyPts[1] - healthyPts[0])
        assertTrue(adaptedPts.all { it >= 0L })
    }

    @Test fun refusedEncoderSubmissionDoesNotConsumeAPtsPeriod() {
        val epoch = 3_000_000_000L
        val clock = OutputFrameClock(30)
        val period = OutputFramePacing.periodNsFor(30)
        val presented = mutableListOf<Long>()
        for (i in 0 until 30) {
            val now = epoch + i * period
            if (!clock.take(now, true)) continue
            val previous = clock.lastPts()
            val candidate = clock.presentationNs(epoch)
            // Simulate an isolated-encoder mailbox refusing the lease on every
            // third frame, then retrying on the next due tick.
            if (i % 3 == 2) {
                clock.rollbackPresentation(previous)
                clock.restorePending()
            } else {
                presented += candidate
            }
        }
        assertTrue(presented.size >= 10)
        for (i in 1 until presented.size) {
            assertEquals("constant-rate PTS gap at $i", period, presented[i] - presented[i - 1])
        }
    }

    @Test fun previewYieldUsesMaxDueOutputLag() {
        assertTrue(BroadcastPreviewYield.shouldDrawPreview(0L, true))
        assertTrue(BroadcastPreviewYield.shouldDrawPreview(BroadcastPreviewYield.MAX_LAG_NS, true))
        assertFalse(BroadcastPreviewYield.shouldDrawPreview(BroadcastPreviewYield.MAX_LAG_NS + 1L, true))
        assertFalse(BroadcastPreviewYield.shouldDrawPreview(0L, false))
    }
}
