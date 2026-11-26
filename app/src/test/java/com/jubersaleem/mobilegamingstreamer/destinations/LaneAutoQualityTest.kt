package com.jubersaleem.mobilegamingstreamer.destinations

import com.jubersaleem.mobilegamingstreamer.capture.CapabilityState
import org.junit.Assert.assertEquals
import org.junit.Test

class LaneAutoQualityTest {

    @Test
    fun landscapeUses1440p60OnlyWhenTheDevicePreCheckSupportsIt() {
        assertEquals(
            "1440p" to 60,
            LaneAutoQuality.forOrientation(false) { _, _ -> CapabilityState.SUPPORTED }
        )
        assertEquals(
            "1080p" to 60,
            LaneAutoQuality.forOrientation(false) { _, _ -> CapabilityState.UNKNOWN }
        )
        assertEquals(
            "1080p" to 60,
            LaneAutoQuality.forOrientation(false) { _, _ -> CapabilityState.UNSUPPORTED }
        )
    }

    @Test
    fun portraitIsAlways1080pAt60() {
        for (state in CapabilityState.values()) {
            assertEquals(
                "portrait must not depend on $state",
                "1080p" to 60,
                LaneAutoQuality.forOrientation(true) { _, _ -> state }
            )
        }
    }
}
