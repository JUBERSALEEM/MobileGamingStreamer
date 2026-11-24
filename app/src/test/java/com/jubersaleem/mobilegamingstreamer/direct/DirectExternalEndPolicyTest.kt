package com.jubersaleem.mobilegamingstreamer.direct

import org.junit.Assert.assertEquals
import org.junit.Test

class DirectExternalEndPolicyTest {

    @Test
    fun externalCompleteDetected() {
        val d = DirectExternalEndPolicy.decide(
            lifecycle = "complete",
            broadcastMissing = false,
            stopping = false,
            alreadyHandled = false,
            apiError = false
        )
        assertEquals(DirectExternalEndPolicy.Action.EXTERNAL_COMPLETED, d.action)
    }

    @Test
    fun externalRevokedDetected() {
        val d = DirectExternalEndPolicy.decide(
            lifecycle = "revoked",
            broadcastMissing = false,
            stopping = false,
            alreadyHandled = false,
            apiError = false
        )
        assertEquals(DirectExternalEndPolicy.Action.EXTERNAL_COMPLETED, d.action)
    }

    @Test
    fun transientApiErrorDoesNotStopLiveBroadcast() {
        val d = DirectExternalEndPolicy.decide(
            lifecycle = null,
            broadcastMissing = false,
            stopping = false,
            alreadyHandled = false,
            apiError = true
        )
        assertEquals(DirectExternalEndPolicy.Action.NONE, d.action)
    }

    @Test
    fun completedWhileReconnectingStillStops() {
        // Reconnection state is caller's concern; confirmed completion must win.
        val d = DirectExternalEndPolicy.decide(
            lifecycle = "complete",
            broadcastMissing = false,
            stopping = false,
            alreadyHandled = false,
            apiError = false
        )
        assertEquals(DirectExternalEndPolicy.Action.EXTERNAL_COMPLETED, d.action)
    }

    @Test
    fun duplicateCompletionIgnored() {
        val d = DirectExternalEndPolicy.decide(
            lifecycle = "complete",
            broadcastMissing = false,
            stopping = false,
            alreadyHandled = true,
            apiError = false
        )
        assertEquals(DirectExternalEndPolicy.Action.NONE, d.action)
    }

    @Test
    fun stopInProgressIgnoresExternalSignal() {
        val d = DirectExternalEndPolicy.decide(
            lifecycle = "complete",
            broadcastMissing = false,
            stopping = true,
            alreadyHandled = false,
            apiError = false
        )
        assertEquals(DirectExternalEndPolicy.Action.NONE, d.action)
    }

    @Test
    fun liveLifecycleDoesNotStop() {
        val d = DirectExternalEndPolicy.decide(
            lifecycle = "live",
            broadcastMissing = false,
            stopping = false,
            alreadyHandled = false,
            apiError = false
        )
        assertEquals(DirectExternalEndPolicy.Action.NONE, d.action)
    }

    @Test
    fun missingBroadcastTreatedAsEnded() {
        val d = DirectExternalEndPolicy.decide(
            lifecycle = null,
            broadcastMissing = true,
            stopping = false,
            alreadyHandled = false,
            apiError = false
        )
        assertEquals(DirectExternalEndPolicy.Action.BROADCAST_MISSING, d.action)
    }
}
