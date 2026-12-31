package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeApiRequestLedgerTest {
    private fun expectIllegalState(block: () -> Unit) {
        try {
            block()
            fail("expected IllegalStateException")
        } catch (_: IllegalStateException) {
            // Expected.
        }
    }
    @Test
    fun separatesReservationsAttemptsResponsesAndAmbiguousOutcomes() {
        val ledger = YouTubeApiRequestLedger()
        ledger.reservationAccepted("videos.list", 1)
        ledger.requestStarted("videos.list")
        ledger.responseObserved("videos.list", success = false)
        ledger.reservationAccepted("liveChatMessages.list", 5)
        ledger.requestStarted("liveChatMessages.list")
        ledger.attemptOutcomeUnknown("liveChatMessages.list")

        val snapshot = ledger.snapshot()
        assertEquals(2, snapshot.reservations)
        assertEquals(6, snapshot.estimatedUnits)
        assertEquals(2, snapshot.transportAttempts)
        assertEquals(1, snapshot.observedResponses)
        assertEquals(1, snapshot.ambiguousAttempts)
        assertEquals(0, snapshot.pendingAttempts)
        assertEquals(0, snapshot.pendingReservations)
        assertEquals(0, snapshot.externallyConfirmedRequests)
        assertEquals(1, snapshot.methods.getValue("videos.list").errorResponses)
        assertEquals(1, snapshot.methods.getValue("liveChatMessages.list").ambiguousAttempts)
    }

    @Test
    fun localRefusalIsNotAnAttemptOrEstimatedReservation() {
        val ledger = YouTubeApiRequestLedger()
        ledger.localRefusal("liveChatMessages.insert")
        val snapshot = ledger.snapshot()
        assertEquals(0, snapshot.reservations)
        assertEquals(0, snapshot.estimatedUnits)
        assertEquals(0, snapshot.transportAttempts)
        assertEquals(1, snapshot.localRefusals)
    }

    @Test
    fun abandonedReservationStaysInTheConservativeEstimateButDoesNotBecomeAnAttempt() {
        val ledger = YouTubeApiRequestLedger()
        ledger.reservationAccepted("liveChatMessages.streamList", 5)
        ledger.reservationAbandoned("liveChatMessages.streamList")
        val snapshot = ledger.snapshot()
        assertEquals(1, snapshot.reservations)
        assertEquals(5, snapshot.estimatedUnits)
        assertEquals(1, snapshot.abandonedReservations)
        assertEquals(0, snapshot.transportAttempts)
        assertEquals(0, snapshot.pendingReservations)
    }

    @Test
    fun enforcesReservationBeforeAttemptAndAttemptBeforeOutcome() {
        val ledger = YouTubeApiRequestLedger()
        expectIllegalState { ledger.requestStarted("videos.list") }
        ledger.reservationAccepted("videos.list", 1)
        ledger.requestStarted("videos.list")
        expectIllegalState {
            ledger.responseObserved("videos.list", success = true)
            ledger.responseObserved("videos.list", success = true)
        }
        assertTrue(ledger.snapshot().methods.getValue("videos.list").successfulResponses == 1)
    }
}
