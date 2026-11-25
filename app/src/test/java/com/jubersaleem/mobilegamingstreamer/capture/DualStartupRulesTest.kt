package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Behaviour of the rules that decide LIVE and startup rollback. These are
 * the pure part of the dual path; the MediaCodec and RTMP parts are verified
 * only on a device.
 */
class DualStartupRulesTest {

    private fun set(vararg states: Pair<String, PipelineState>): PipelineSet =
        PipelineSet(
            states.map { (id, state) ->
                PipelineLifecycle(
                    id = id,
                    state = state,
                    failure = if (state == PipelineState.FAILED) FailureReason.TRANSPORT_FAILED else null
                )
            }
        )

    @Test
    fun aSessionIsAllLiveOnlyWhenEveryOutputIsLive() {
        assertTrue(set("a" to PipelineState.LIVE, "b" to PipelineState.LIVE).allLive)
    }

    @Test
    fun oneOutputStillConnectingMeansTheSessionIsNotAllLive() {
        // This is what keeps a half-connected dual session from reporting LIVE.
        assertFalse(set("a" to PipelineState.LIVE, "b" to PipelineState.STARTING).allLive)
    }

    @Test
    fun aFailedOutputMeansTheSessionIsNotAllLive() {
        assertFalse(set("a" to PipelineState.LIVE, "b" to PipelineState.FAILED).allLive)
    }

    @Test
    fun anEmptySetIsNeverAllLive() {
        assertFalse(PipelineSet(emptyList()).allLive)
    }

    @Test
    fun anAllStartingSetIsNotLiveAndStillActive() {
        val starting = set("a" to PipelineState.STARTING, "b" to PipelineState.STARTING)
        assertFalse(starting.allLive)
        assertFalse(starting.anyLive)
        assertTrue(starting.sessionShouldContinue)
    }

    @Test
    fun theSessionEndsWhenEveryOutputHasFailed() {
        val failed = set("a" to PipelineState.FAILED, "b" to PipelineState.FAILED)
        assertFalse(failed.sessionShouldContinue)
        assertTrue(failed.allEnded)
    }

    @Test
    fun aSingleLiveSurvivorKeepsTheSessionAliveAfterStartupWithoutBeingAllLive() {
        // After startup, one output dropping must not end the session while
        // another is still delivering. It is no longer "all live", so the
        // service reports the reduced count rather than full LIVE.
        val survivor = set("a" to PipelineState.LIVE, "b" to PipelineState.FAILED)
        assertTrue(survivor.sessionShouldContinue)
        assertTrue(survivor.anyLive)
        assertFalse(survivor.allLive)
        assertEquals(1, survivor.pipelines.count { it.state == PipelineState.LIVE })
    }
}
