package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class SharedOutputReadinessTest {
    @Test fun audioAndConfigurationAloneNeverQualifyAsVideo() {
        var now = 1_000L
        val stats = DeliveryStats { now }
        stats.reset()
        stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        stats.written(false, 500)
        assertFalse(SharedOutputReadiness.ready(stats.readinessSnapshot(), now))
        stats.written(true, 100, config = true)
        assertFalse(SharedOutputReadiness.ready(stats.readinessSnapshot(), now))
        stats.written(true, 1000, keyframe = true)
        assertTrue(SharedOutputReadiness.ready(stats.readinessSnapshot(), now))
        assertFalse(SharedOutputReadiness.ready(stats.readinessSnapshot(), now - 1))
        now += 15_001
        assertFalse(SharedOutputReadiness.ready(stats.readinessSnapshot(), now))
    }

    @Test fun failureAndNewTransportInvalidatePriorVideo() {
        var now = 100L
        val stats = DeliveryStats { now }
        stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        stats.written(true, 10, config = true); stats.written(true, 10, keyframe = true)
        assertTrue(SharedOutputReadiness.ready(stats.readinessSnapshot(), now))
        stats.event(DeliveryStats.Event.WRITE_FAILED)
        assertFalse(SharedOutputReadiness.ready(stats.readinessSnapshot(), now))
        now++
        stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        assertFalse(SharedOutputReadiness.ready(stats.readinessSnapshot(), now))
        stats.written(true, 10, keyframe = true)
        assertFalse(SharedOutputReadiness.ready(stats.readinessSnapshot(), now))
        stats.written(true, 10, config = true)
        assertTrue(SharedOutputReadiness.ready(stats.readinessSnapshot(), now))
    }
    @Test fun reconnectCannotUseOldConfirmationAndFreshAudioHealthToAuthorizeSharedIncrease() {
        var now = 1_000L
        val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        stats.written(true, 20, config = true); stats.written(true, 30, keyframe = true)
        fun destination() = SharedNetworkHealth.Destination(0, true, StreamHealth.HEALTHY, now,
            socketWriteBps = 3_000_000.0, sampledGeneration = stats.generation(), currentGeneration = stats.generation())
        fun assessed() = SharedNetworkHealth.assess(now, listOf(
            SharedOutputReadiness.constrain(destination(), stats.readinessSnapshot(), now)))
        assertTrue(assessed().healthy)
        now += 1; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        stats.written(false, 10_000) // current-generation progress alone may be audio
        assertFalse(assessed().healthy)
        assertEquals(listOf(0), assessed().unknownSlots)
        stats.written(true, 20, config = true); stats.written(true, 30, keyframe = true)
        assertTrue(assessed().healthy)
        val staleDestination = destination().copy(currentGeneration = stats.generation() + 1)
        assertFalse(SharedOutputReadiness.constrain(staleDestination, stats.readinessSnapshot(), now).ready)
    }

    @Test fun futurePublishAcceptanceCannotQualifyPastClockTick() {
        var now = 1_000L
        val stats = DeliveryStats { now }; stats.reset()
        stats.written(true, 20, config = true); stats.written(true, 30, keyframe = true)
        now += 10; stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
        assertFalse(SharedOutputReadiness.ready(stats.readinessSnapshot(), now - 1))
        assertTrue(SharedOutputReadiness.ready(stats.readinessSnapshot(), now))
    }

}
