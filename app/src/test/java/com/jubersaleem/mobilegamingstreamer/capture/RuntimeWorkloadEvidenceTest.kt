package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeWorkloadEvidenceTest {
    @Test fun sustainedRepresentativeWorkAndOverloadAreSeparatedFromUnknown() {
        val evidence = RuntimeWorkloadEvidence()
        fun sample(n: Int, offered: Long, submitted: Long, encoded: Long) = evidence.sample(
            n * 2_000L, 30, RuntimeWorkloadEvidence.Counts(offered, submitted, encoded), true)
        assertEquals(RuntimeWorkloadEvidence.State.UNKNOWN, sample(0, 0, 0, 0).state)
        for (n in 1..14) assertFalse(sample(n, n * 60L, n * 60L, n * 60L).recoveryClear)
        assertTrue(sample(15, 900, 900, 900).recoveryClear)
        for (n in 16..18) {
            val r = sample(n, 900 + (n - 15) * 60L, 900 + (n - 15) * 60L, 900 + (n - 15) * 10L)
            assertEquals(n == 18, r.pressured)
        }
        val sparse = sample(19, 1081, 1081, 931)
        assertEquals(RuntimeWorkloadEvidence.State.UNKNOWN, sparse.state)
        assertFalse(sparse.recoveryClear)
    }

    @Test fun changesGapsResetAndCaptureUnknownNeverCertify() {
        val e = RuntimeWorkloadEvidence(); val c = RuntimeWorkloadEvidence.Counts(0, 0, 0)
        e.sample(0, 30, c, true)
        assertEquals(RuntimeWorkloadEvidence.State.UNKNOWN, e.sample(2_000, 15, c, true).state)
        assertEquals(RuntimeWorkloadEvidence.State.UNKNOWN, e.sample(12_000, 15, c, true).state)
        assertEquals(RuntimeWorkloadEvidence.State.UNKNOWN, e.sample(14_000, 15, c, false).state)
        assertEquals(RuntimeWorkloadEvidence.State.UNKNOWN, e.sample(13_000, 15, c, true).state)
        assertEquals(RuntimeWorkloadEvidence.State.UNKNOWN, e.sample(15_000, 15, c, true).state)
    }

    @Test fun noMailboxProgressTriggersPressureOnlyOnRepresentativeDemand() {
        val e = RuntimeWorkloadEvidence()
        e.sample(0, 30, RuntimeWorkloadEvidence.Counts(0, 0, 0), true)
        repeat(3) { i ->
            val r = e.sample((i + 1) * 2_000L, 30, RuntimeWorkloadEvidence.Counts((i + 1) * 60L, 0, 0), true)
            assertEquals(i == 2, r.pressured)
        }
    }
}
