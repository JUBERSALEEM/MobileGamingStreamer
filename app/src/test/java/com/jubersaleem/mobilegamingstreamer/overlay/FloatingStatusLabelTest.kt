package com.jubersaleem.mobilegamingstreamer.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingStatusLabelTest {

    @Test
    fun everyStateHasItsOwnWord() {
        assertEquals("IDLE", FloatingStatus.IDLE.label())
        assertEquals("STARTING", FloatingStatus.STARTING.label())
        assertEquals("RECONNECTING", FloatingStatus.RECONNECTING.label())
        assertEquals("LIVE", FloatingStatus.LIVE.label())
        assertEquals("STOPPING", FloatingStatus.STOPPING.label())
        assertEquals("ERROR", FloatingStatus.ERROR.label())
    }
}
