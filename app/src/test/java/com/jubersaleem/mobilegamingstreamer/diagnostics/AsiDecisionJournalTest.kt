package com.jubersaleem.mobilegamingstreamer.diagnostics

import com.jubersaleem.mobilegamingstreamer.capture.AsiCoordinator
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AsiDecisionJournalTest {
    @After fun cleanup() { AsiDecisionJournal.stop() }

    @Test fun recordsTransitionsBetweenSamplesAndCoalescesIdenticalPlans() {
        AsiDecisionJournal.start()
        val asi = AsiCoordinator(AsiDecisionJournal::record)
        fun input(t: Long, status: Int) = AsiCoordinator.ThermalInput(status, t, null, null, if (status >= 4) 15 else 60)
        asi.updateThermal(1, input(1, 0))
        asi.updateThermal(2, input(2, 0))
        asi.updateThermal(3, input(3, 4))
        val events = AsiDecisionJournal.snapshot().first
        assertEquals(2, events.size)
        assertEquals("CRITICAL", events.last().thermalRisk)
        assertEquals(15, events.last().previewFps)
        AsiDecisionJournal.stop()
        asi.updateThermal(4, input(4, 0))
        assertEquals(2, AsiDecisionJournal.snapshot().first.size)
    }

    @Test fun historyIsBoundedAndCountsEvictions() {
        AsiDecisionJournal.start()
        val asi = AsiCoordinator(AsiDecisionJournal::record)
        for (i in 1..200) {
            val t = i.toLong()
            val status = if (i % 2 == 0) 4 else 0
            asi.updateThermal(t, AsiCoordinator.ThermalInput(status, t, null, null, 15))
        }
        val (events, dropped) = AsiDecisionJournal.snapshot()
        assertEquals(128, events.size)
        assertTrue(dropped > 0)
    }
}
