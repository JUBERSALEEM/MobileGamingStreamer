package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class SceneBufferGateTest {
    @Test fun noUninitializedPresentationOrQueuedAccumulation() {
        val gate = SceneBufferGate<Int>()
        assertFalse(gate.hasFrame); assertFalse(gate.ready())
        gate.submit(1, 1)
        assertFalse(gate.ready())
        try { gate.submit(2, 2); fail("must refuse a second pending frame") } catch (_: IllegalStateException) {}
        gate.signal(); assertTrue(gate.ready()); gate.latched()
        assertTrue(gate.hasFrame); assertEquals(1, gate.last); assertNull(gate.pending)
        gate.submit(2, 3); assertEquals(1, gate.last)
        gate.signal(); gate.latched(); assertEquals(2, gate.last)
    }
    @Test fun signalBeforeOwnerRecordsSubmissionIsNotLost() {
        val gate = SceneBufferGate<Int>(); gate.signal(); gate.submit(1, 1)
        assertTrue(gate.ready()); gate.latched(); assertEquals(1, gate.last)
    }
    @Test fun stalledProducerIsBoundedAndDoesNotBlockSibling() {
        val slow = SceneBufferGate<Int>(); val fast = SceneBufferGate<Int>()
        slow.submit(1, 100)
        repeat(120) { frame -> fast.submit(frame, frame.toLong()); fast.signal(); fast.latched() }
        assertEquals(119, fast.last); assertTrue(slow.timedOut(2_000_000_100))
        assertFalse(slow.timedOut(2_000_000_099))
    }
    @Test fun releaseInvalidatesOldCallbacksAndRecreatedOutputRemainsIndependent() {
        val old = SceneBufferGate<Int>(); old.submit(1, 1); old.close(); old.close(); old.signal()
        assertFalse(old.ready()); assertFalse(old.hasFrame); assertNull(old.last)
        val fresh = SceneBufferGate<Int>(); fresh.submit(2, 2)
        old.signal(); assertFalse(fresh.ready())
        fresh.signal(); fresh.latched(); assertEquals(2, fresh.last)
    }
}
