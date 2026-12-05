package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
}
