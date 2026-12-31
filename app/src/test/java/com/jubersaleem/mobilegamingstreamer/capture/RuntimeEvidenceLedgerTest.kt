package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 07 production integration: bounded per-config frame-production ledger.
 * Every expectation is a concrete value from the model.
 */
class RuntimeEvidenceLedgerTest {

    @Test
    fun degenerateWindowIsDropped() {
        val ledger = RuntimeEvidenceLedger()
        assertNull(ledger.noteWindow("1280x720@30", 30, 500, 10, 0, 1_000, 1))
        assertTrue(ledger.snapshot().isEmpty())
    }

    @Test
    fun freshWindowBuildsRollingRuntimeWindow() {
        val ledger = RuntimeEvidenceLedger()
        // Two 2 s healthy windows (60 frames each at 30 fps).
        ledger.noteWindow("1280x720@30", 30, 2_000, 60, 0, 1_000, 1)
        val w = ledger.noteWindow("1280x720@30", 30, 2_000, 60, 0, 3_000, 1)
        assertEquals(4_000L, w?.runtimeWindowMs)
        assertEquals(120L, w?.runtimeFrames)
        assertEquals(4_000L, w?.sustainedMs)
    }

    @Test
    fun unhealthyWindowResetsRollingRuntimeWindowButKeepsPendingMonotonicity() {
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow("1280x720@30", 30, 2_000, 60, 0, 1_000, 1)
        // 0.5x expected rate (15 frames): not healthy.
        val w = ledger.noteWindow("1280x720@30", 30, 2_000, 15, 0, 3_000, 1)
        assertEquals(0L, w?.runtimeWindowMs)
        assertEquals(0L, w?.sustainedMs)
    }

    @Test
    fun stallsResetTheStreak() {
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow("1280x720@30", 30, 2_000, 60, 0, 1_000, 1)
        val w = ledger.noteWindow("1280x720@30", 30, 2_000, 60, 1, 3_000, 1)
        assertEquals(0L, w?.sustainedMs)
        assertEquals(0L, w?.runtimeWindowMs)
    }

    @Test
    fun nonMonotonicTimeIsDropped() {
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow("1280x720@30", 30, 2_000, 60, 0, 3_000, 1)
        assertNull(ledger.noteWindow("1280x720@30", 30, 2_000, 60, 0, 2_000, 1))
    }

    @Test
    fun codecGenerationChangeInvalidateAllEvidence() {
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow("1280x720@30", 30, 2_000, 60, 0, 1_000, 1)
        ledger.noteWindow("1280x720@30", 30, 2_000, 60, 0, 3_000, 1)
        // New generation invalidates the old window, and the new generation's
        // first window is the ONLY remaining entry.
        ledger.noteWindow("1280x720@30", 30, 2_000, 60, 0, 5_000, 2)
        assertEquals(1, ledger.snapshot().size)
        val w = ledger.snapshot()["1280x720@30"]!!
        assertEquals(2L, w.codecGeneration)
        assertEquals(2_000L, w.runtimeWindowMs)
    }

    @Test
    fun staleGenerationIsDropped() {
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow("1280x720@30", 30, 2_000, 60, 0, 1_000, 5)
        assertNull(ledger.noteWindow("1280x720@30", 30, 2_000, 60, 0, 2_000, 4))
    }

    @Test
    fun sustainedMapRequiresFullSustainedWindow() {
        val ledger = RuntimeEvidenceLedger()
        for (i in 0 until 60) {
            ledger.noteWindow("1280x720@30", 30, 2_000, 60, 0, 1_000L + i * 2_000L, 1)
        }
        val runtime = ledger.runtimeMap()
        assertEquals(120_000L, runtime["1280x720@30"]!!.windowMs)
        assertEquals("1280x720@30", ledger.sustainedMap().keys.iterator().next())
    }

    @Test
    fun runtimeMapAndSustainedMapExcludeEmptyRuns() {
        val ledger = RuntimeEvidenceLedger()
        // only a degenerate window — nothing survives
        ledger.noteWindow("1280x720@30", 30, 500, 10, 0, 1_000, 1)
        assertTrue(ledger.runtimeMap().isEmpty())
        assertTrue(ledger.sustainedMap().isEmpty())
    }

    @Test
    fun boundKeepsAtMostMaxKeys() {
        val ledger = RuntimeEvidenceLedger(maxKeys = 4)
        for (i in 0 until 10) {
            ledger.noteWindow("${1280 + i * 10}x720@30", 30, 2_000, 60, 0, 1_000L + i * 2_000L, 1)
        }
        assertEquals(4, ledger.snapshot().size)
    }

    @Test
    fun invalidateForgetsEverything() {
        val ledger = RuntimeEvidenceLedger()
        ledger.noteWindow("1280x720@30", 30, 2_000, 60, 0, 1_000, 1)
        ledger.invalidate()
        assertTrue(ledger.snapshot().isEmpty())
        // After invalidate, the ledger accepts a fresh window again with generation 1.
        ledger.noteWindow("1280x720@30", 30, 2_000, 60, 0, 2_000, 1)
        assertEquals(1, ledger.snapshot().size)
    }
}
