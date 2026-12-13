package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EncoderVideoConfigTest {
    @Test fun configurationIsOnlyAvailableForItsOwningGeneration() {
        val config = EncoderVideoConfig(4, byteArrayOf(1), byteArrayOf(2))
        assertNull(config.forGeneration(3))
        assertEquals(config, config.forGeneration(4))
        assertNull(config.forGeneration(5))
    }
}
