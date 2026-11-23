package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Part E N-output aggregate pins: the primary plus any number of
 * extra outputs share the same live/alive/exhausted truth.
 */
class OutputAggregateExtrasTest {
    private fun status(
        label: String,
        state: OutputAggregate.OutputState
    ) = OutputAggregate.OutputStatus(label = label, state = state)

    @Test fun noExtrasMatchesLegacyCombine() {
        val primary = status("Manual RTMP", OutputAggregate.OutputState.LIVE)
        val legacy = OutputAggregate.combine(primary, null)
        val all = OutputAggregate.combineAll(primary, emptyList())
        assertEquals(legacy.live, all.live)
        assertEquals(legacy.alive, all.alive)
        assertEquals(legacy.outputsLine, all.outputsLine)
    }

    @Test fun secondaryAsFirstExtraMatchesLegacy() {
        val primary = status("YouTube", OutputAggregate.OutputState.CONNECTING)
        val secondary = status("Manual RTMP", OutputAggregate.OutputState.LIVE)
        val legacy = OutputAggregate.combine(primary, secondary)
        val all = OutputAggregate.combineAll(primary, listOf(secondary))
        assertEquals(legacy.outputsLine, all.outputsLine)
        assertTrue(all.live)
        assertTrue(all.alive)
    }

    @Test fun oneLiveExtraKeepsTheSessionAlive() {
        val primary = status("YouTube", OutputAggregate.OutputState.FAILED)
        val extras = listOf(
            status("Twitch", OutputAggregate.OutputState.FAILED),
            status("Kick", OutputAggregate.OutputState.LIVE)
        )
        val all = OutputAggregate.combineAll(primary, extras)
        assertTrue(all.live)
        assertTrue(all.alive)
        assertFalse(OutputAggregate.sessionExhaustedAll(primary, extras))
        assertTrue(all.outputsLine.contains("Kick"))
    }

    @Test fun allFailedExhausts() {
        val primary = status("YouTube", OutputAggregate.OutputState.FAILED)
        val extras = listOf(status("Twitch", OutputAggregate.OutputState.FAILED))
        assertFalse(OutputAggregate.combineAll(primary, extras).alive)
        assertTrue(OutputAggregate.sessionExhaustedAll(primary, extras))
    }

    @Test fun connectingExtraIsAliveButNotLive() {
        val primary = status("A", OutputAggregate.OutputState.FAILED)
        val extras = listOf(status("B", OutputAggregate.OutputState.CONNECTING))
        val all = OutputAggregate.combineAll(primary, extras)
        assertFalse(all.live)
        assertTrue(all.alive)
        assertFalse(OutputAggregate.sessionExhaustedAll(primary, extras))
    }

    @Test fun idleExtrasNeverJoinTheLine() {
        val primary = status("A", OutputAggregate.OutputState.LIVE)
        val all = OutputAggregate.combineAll(
            primary, listOf(status("parked", OutputAggregate.OutputState.IDLE))
        )
        assertFalse(all.outputsLine.contains("parked"))
        assertTrue(all.live)
    }
}
