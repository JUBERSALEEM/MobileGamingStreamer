package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Phase 07 production integration: bounded per-orientation session cache over the
 * platform codec evidence.
 */
class ProductionCapabilityCacheTest {

    private fun readable() = DeviceEncoderEvidence(true, listOf(
        AvcEncoderFacts("hw.encoder", SizeRateQuery { w, h, f -> true }, 2)
    ))

    @Test
    fun readsOncePerOrientation() {
        var reads = 0
        val cache = ProductionCapabilityCache(readEvidence = { reads++; readable() }, nowMs = { 1_000L })
        val a = cache.evidence(false)
        val b = cache.evidence(false)
        assertEquals(reads, 1)
        assertEquals(a, b)
    }

    @Test
    fun readsPerOrientationSeparately() {
        var reads = 0
        val cache = ProductionCapabilityCache(readEvidence = { reads++; readable() }, nowMs = { 1_000L })
        cache.evidence(false)
        cache.evidence(true)
        assertEquals(2, reads)
    }

    @Test
    fun forceRefreshRedraws() {
        var reads = 0
        val cache = ProductionCapabilityCache(readEvidence = { reads++; readable() }, nowMs = { 1_000L })
        cache.evidence(false)
        cache.evidence(false, forceRefresh = true)
        assertEquals(2, reads)
    }

    @Test
    fun invalidateForcesReRead() {
        var reads = 0
        val cache = ProductionCapabilityCache(readEvidence = { reads++; readable() }, nowMs = { 1_000L })
        cache.evidence(false)
        cache.invalidate()
        cache.evidence(false)
        assertEquals(2, reads)
    }

    @Test
    fun readerExceptionBecomesHonestUnknown() {
        val cache = ProductionCapabilityCache(readEvidence = { throw IllegalStateException("boom") }, nowMs = { 1_000L })
        val evidence = cache.evidence(false)
        assertEquals(false, evidence.codecListReadable)
        assertEquals(0, evidence.hardwareAvcEncoders.size)
    }

    @Test
    fun lastRefreshedAtMsTracksRefresh() {
        val cache = ProductionCapabilityCache(readEvidence = { readable() }, nowMs = { 1_000L })
        assertNull(cache.lastRefreshedAtMs())
        cache.evidence(false)
        assertEquals(1_000L, cache.lastRefreshedAtMs())
    }
}
