package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingToggleTest {

    @Test
    fun aSwitchIsOnWhenItsLegIsNotMuted() {
        assertTrue(FloatingToggles.speakerSwitchOn(speakerMuted = false))
        assertFalse(FloatingToggles.speakerSwitchOn(speakerMuted = true))
        assertTrue(FloatingToggles.streamAudioSwitchOn(streamAudioMuted = false))
        assertFalse(FloatingToggles.streamAudioSwitchOn(streamAudioMuted = true))
        assertTrue(FloatingToggles.microphoneSwitchOn(micMuted = false))
        assertFalse(FloatingToggles.microphoneSwitchOn(micMuted = true))
    }

    @Test
    fun theStateWordMatchesTheSwitch() {
        assertEquals("ON", FloatingToggles.onOffLabel(true))
        assertEquals("OFF", FloatingToggles.onOffLabel(false))
    }
}
