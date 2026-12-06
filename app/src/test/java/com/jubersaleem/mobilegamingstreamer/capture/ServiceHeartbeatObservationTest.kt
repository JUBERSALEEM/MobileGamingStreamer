package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class ServiceHeartbeatObservationTest {
    @Test fun delayedFutureOrMissingHeartbeatNeverEstablishesServiceDeath() {
        val unknown = ServiceHeartbeatObservation.State.UNKNOWN
        assertEquals(unknown, ServiceHeartbeatObservation.assess(true, 0, 10_000))
        assertEquals(unknown, ServiceHeartbeatObservation.assess(true, 1_000, 9_001))
        assertEquals(unknown, ServiceHeartbeatObservation.assess(true, 10_001, 10_000))
        assertEquals(ServiceHeartbeatObservation.State.ACTIVE, ServiceHeartbeatObservation.assess(true, 1_000, 9_000))
        assertEquals(ServiceHeartbeatObservation.State.INACTIVE, ServiceHeartbeatObservation.assess(false, 1_000, 9_000))
    }
}
