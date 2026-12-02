package com.jubersaleem.mobilegamingstreamer.diagnostics

import org.junit.Assert.*
import org.junit.Test

class PipelineEventHistoryTest {
    @Test fun historyIsBoundedAndReportsDiscardedOldEvents() {
        val history = PipelineEventHistory(3)
        repeat(8) { history.record(PipelineEvent.OUTPUT_STATE_CHANGED, it.toLong(), 1,
            state = DiagnosticOutputState.RECONNECTING) }
        assertEquals(listOf(5L, 6L, 7L), history.snapshot().map { it.elapsedMs })
        assertEquals(5L, history.dropped)
        history.clear()
        assertEquals(0L, history.dropped)
        assertTrue(history.snapshot().isEmpty())
    }

    @Test fun cleanupAndReconnectAreDifferentStructuredCategories() {
        val history = PipelineEventHistory()
        history.record(PipelineEvent.CLEANUP_STARTED, 1L)
        history.record(PipelineEvent.OUTPUT_STATE_CHANGED, 2L, 2, state = DiagnosticOutputState.RECONNECTING)
        history.record(PipelineEvent.CLEANUP_COMPLETED, 4L, durationMs = 3L)
        val values = history.snapshot()
        assertEquals(2, values[1].slot)
        assertEquals(DiagnosticOutputState.RECONNECTING, values[1].state)
        assertEquals(3L, values[2].durationMs)
        assertNull(values[0].durationMs)
    }

    @Test fun concurrentWritersStayWithinTheBoundWithoutLosingDropAccounting() {
        val history = PipelineEventHistory(128)
        val threads = List(4) { slot -> Thread {
            repeat(100) { history.record(PipelineEvent.OUTPUT_STATE_CHANGED, it.toLong(), slot) }
        } }
        threads.forEach { it.start() }; threads.forEach { it.join(3000) }
        assertEquals(128, history.snapshot().size)
        assertEquals(272L, history.dropped)
    }

    @Test fun eventSchemaContainsNoFreeFormStringField() {
        assertTrue(PipelineEventEntry::class.java.declaredFields.none { it.type == String::class.java })
    }
}
