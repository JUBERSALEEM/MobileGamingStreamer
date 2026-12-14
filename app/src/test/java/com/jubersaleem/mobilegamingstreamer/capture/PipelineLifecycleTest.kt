package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class PipelineLifecycleTest {
    @Test fun locallyDeferredReconnectDoesNotConsumeNetworkRetryBudget() {
        val initial = PipelineLifecycle("output").start().beginReconnect(FailureReason.TRANSPORT_FAILED)
        val deferred = initial.reconnectAttemptStarted().reconnectAttemptDeferred()
        assertEquals(PipelineState.RECONNECTING, deferred.state)
        assertEquals(0, deferred.reconnectAttempts)
        assertEquals(1, deferred.reconnectAttemptStarted().reconnectAttempts)
    }

    @Test fun deferringCannotChangeTerminalStateOrUnderflowBudget() {
        val pending = PipelineLifecycle("output").start().beginReconnect(FailureReason.TRANSPORT_FAILED)
        assertEquals(0, pending.reconnectAttemptDeferred().reconnectAttempts)
        val stopped = pending.reconnectAttemptStarted().stop()
        assertEquals(stopped, stopped.reconnectAttemptDeferred())
    }
}
