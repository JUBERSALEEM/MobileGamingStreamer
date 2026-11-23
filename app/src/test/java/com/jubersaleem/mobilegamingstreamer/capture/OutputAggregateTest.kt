package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * N4 aggregate pins: any-output-live truth, failure isolation (a
 * dead output never sinks a live session), last-output exhaustion,
 * and the honest per-output dashboard line.
 */
class OutputAggregateTest {
    private fun out(
        label: String,
        state: OutputAggregate.OutputState,
        bitrate: Long = 0L,
        detail: String = ""
    ) = OutputAggregate.OutputStatus(
        label = label, state = state, bitrateBps = bitrate, detail = detail
    )

    @Test fun singleOutputPassesThrough() {
        val live = OutputAggregate.combine(out("Manual", OutputAggregate.OutputState.LIVE, 6_100_000), null)
        assertTrue(live.live)
        assertTrue(live.alive)
        assertEquals("Manual live 6100 kbps", live.outputsLine)
        assertFalse(
            OutputAggregate.sessionExhausted(out("M", OutputAggregate.OutputState.LIVE), null)
        )
        assertTrue(
            OutputAggregate.sessionExhausted(out("M", OutputAggregate.OutputState.FAILED, detail = "auth"), null)
        )
    }

    @Test fun failedOutputNeverSinksLiveSession() {
        val agg = OutputAggregate.combine(
            out("YouTube", OutputAggregate.OutputState.FAILED, detail = "auth refused"),
            out("Manual", OutputAggregate.OutputState.LIVE, 6_000_000)
        )
        assertTrue(agg.live)
        assertTrue(agg.alive)
        assertFalse(
            OutputAggregate.sessionExhausted(
                out("Y", OutputAggregate.OutputState.FAILED),
                out("M", OutputAggregate.OutputState.LIVE)
            )
        )
        assertEquals(
            "YouTube failed (auth refused)  •  Manual live 6000 kbps",
            agg.outputsLine
        )
    }

    @Test fun lastOutputExhaustionEndsSession() {
        assertTrue(
            OutputAggregate.sessionExhausted(
                out("Y", OutputAggregate.OutputState.FAILED),
                out("M", OutputAggregate.OutputState.FAILED)
            )
        )
        // A retrying output keeps the session alive.
        assertFalse(
            OutputAggregate.sessionExhausted(
                out("Y", OutputAggregate.OutputState.FAILED),
                out("M", OutputAggregate.OutputState.RECONNECTING, detail = "retry 2/5")
            )
        )
        val agg = OutputAggregate.combine(
            out("YouTube", OutputAggregate.OutputState.CONNECTING),
            out("Manual", OutputAggregate.OutputState.RECONNECTING, detail = "retry 2/5")
        )
        assertFalse(agg.live)
        assertTrue(agg.alive)
        assertEquals(
            "YouTube connecting…  •  Manual retrying (retry 2/5)",
            agg.outputsLine
        )
    }

    @Test fun idleSecondaryIsOmitted() {
        val agg = OutputAggregate.combine(
            out("Manual", OutputAggregate.OutputState.LIVE, 5_000_000),
            out("Manual 2", OutputAggregate.OutputState.IDLE)
        )
        assertEquals("Manual live 5000 kbps", agg.outputsLine)
    }
}
