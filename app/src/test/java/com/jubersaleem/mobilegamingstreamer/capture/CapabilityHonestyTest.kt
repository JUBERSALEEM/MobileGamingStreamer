package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Honest capability states: UNKNOWN is never SUPPORTED. Pure, no Android. */
class CapabilityHonestyTest {

    @Test
    fun unreadableAnswersAreUnknownNeverSupported() {
        val states = VideoCapabilityGate.probeStates(portrait = false) { _, _, _ -> null }
        assertEquals(VideoCapabilityGate.QUALITIES.size * VideoCapabilityGate.FPS_MODES.size, states.size)
        assertTrue(states.values.all { it == CapabilityState.UNKNOWN })
        assertFalse(states.values.any { it == CapabilityState.SUPPORTED })
    }

    @Test
    fun explicitAnswersMapToSupportedAndUnsupported() {
        val states = VideoCapabilityGate.probeStates(portrait = false) { w, _, fps ->
            if (w >= 2560) false else fps == 30
        }
        assertEquals(CapabilityState.SUPPORTED, states.getValue("720p@30"))
        assertEquals(CapabilityState.UNSUPPORTED, states.getValue("720p@60"))
        assertEquals(CapabilityState.UNSUPPORTED, states.getValue("1440p@30"))
    }

    @Test
    fun throwingAnswerIsUnknownNotSupported() {
        val states = VideoCapabilityGate.probeStates(portrait = false) { _, _, _ ->
            throw IllegalStateException("codec query failed")
        }
        assertTrue(states.values.all { it == CapabilityState.UNKNOWN })
    }

    @Test
    fun probeFailureIsAllUnknown() {
        val states = VideoCapabilityGate.unknownStates()
        assertTrue(states.values.all { it == CapabilityState.UNKNOWN })
        assertFalse(states.values.any { it == CapabilityState.SUPPORTED })
    }

    @Test
    fun missingComboReadsUnknown() {
        assertEquals(CapabilityState.UNKNOWN, VideoCapabilityGate.stateOf(emptyMap(), "1080p", 30))
    }

    @Test
    fun unknownStaysSelectableWhileUnsupportedDoesNot() {
        val states = mapOf(
            "1080p@30" to CapabilityState.UNKNOWN,
            "1440p@60" to CapabilityState.UNSUPPORTED,
            "720p@30" to CapabilityState.SUPPORTED
        )
        assertTrue(VideoCapabilityGate.isSelectable(states, "1080p", 30))
        assertFalse(VideoCapabilityGate.isSelectable(states, "1440p", 60))
        assertTrue(VideoCapabilityGate.isSelectable(states, "720p", 30))
    }

    @Test
    fun defaultProfileStaysAt1080p30() {
        assertEquals(10_000_000, BitratePolicy.defaultBitrate("1080p", 30))
    }

    @Test
    fun userSelected2k60IsPreserved() {
        assertEquals(22_000_000, BitratePolicy.defaultBitrate("1440p", 60))
        assertEquals(18_000_000, BitratePolicy.clampBitrate("1440p", 60, 18_000_000))
    }
}
