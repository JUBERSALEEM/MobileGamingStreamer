package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

/**
 * Ladder-derived actionable lower-FPS candidate — never a blind 30, never a thermal-cap
 * substitution, never an unsupported rung.
 */
class FpsStepDownCandidateTest {

    @Test fun sameResolution60FpsDerives30SameResolution() {
        val c = FpsStepDownCandidateDerivation.derive("1080p", 60, 5_000_000, { _, _ -> null })
        assertNotNull(c)
        assertEquals("1080p", c!!.quality)
        assertEquals(30, c.fps)
        assertEquals(FpsStepDownCandidate.CandidateSource.SAME_RESOLUTION_LOWER_FPS, c.source)
    }

    @Test fun atFloor30FpsNoSameResolutionCandidate() {
        // 30 is already the floor: no same-resolution FPS step-down; must fall to lower
        // resolution rung (720p@30) or none.
        val c = FpsStepDownCandidateDerivation.derive("1080p", 30, 5_000_000, { _, _ -> null })
        assertNotNull(c)
        assertEquals("720p", c!!.quality)
        assertEquals(30, c.fps)
        assertEquals(FpsStepDownCandidate.CandidateSource.LOWER_RESOLUTION_30_FPS, c.source)
    }

    @Test fun floor720pAt30HasNoLowerCandidate() {
        val c = FpsStepDownCandidateDerivation.derive("720p", 30, 5_000_000, { _, _ -> null })
        assertNull(c)
    }

    @Test fun unsupportedSameResolution30FallsToLowerQuality() {
        val c = FpsStepDownCandidateDerivation.derive("1080p", 60, 5_000_000, { q, f -> !(q == "1080p" && f == 30) })
        assertNotNull(c)
        assertEquals("720p", c!!.quality)
        assertEquals(30, c.fps)
    }

    @Test fun unsupportedLowerQualityYieldsNull() {
        val c = FpsStepDownCandidateDerivation.derive("1080p", 60, 5_000_000, { _, _ -> false })
        assertNull(c)
    }

    @Test fun explicitRateNeverRaisesCurrentOrExceedsRungMaximum() {
        val c = FpsStepDownCandidateDerivation.derive("1080p", 60, 20_000_000, { _, _ -> null })
        assertNotNull(c)
        assertTrue(c!!.videoBitrateKbps <= BitratePolicy.rangeFor("1080p", 30).maxBps / 1000)
    }

    @Test fun zeroExplicitRateUsesRungDefault() {
        val c = FpsStepDownCandidateDerivation.derive("1080p", 60, 0, { _, _ -> null })
        assertEquals(BitratePolicy.rangeFor("1080p", 30).defaultBps / 1000, c!!.videoBitrateKbps)
    }

    @Test fun explicitRateNeverExceedsRungMaximum() {
        val c = FpsStepDownCandidateDerivation.derive("1080p", 60, 20_000_000, { _, _ -> null })
        assertTrue(c!!.videoBitrateKbps <= BitratePolicy.rangeFor("1080p", 30).maxBps / 1000)
    }

    @Test fun noCandidateRaisesFpsBeyondActive() {
        val c = FpsStepDownCandidateDerivation.derive("1440p", 60, 5_000_000, { _, _ -> null })
        assertNotNull(c)
        assertTrue(c!!.fps <= 60)
        assertTrue(c.quality == "1440p" || c.quality == "1080p")
    }

    @Test fun zeroFpsInputHasNoCandidate() {
        assertNull(FpsStepDownCandidateDerivation.derive("1080p", 0, 5_000_000, { _, _ -> null }))
    }
}
