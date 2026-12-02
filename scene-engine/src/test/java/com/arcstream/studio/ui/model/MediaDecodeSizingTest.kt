package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaDecodeSizingTest {
    @Test
    fun `power of two subsampling puts large decode at or below requested long edge`() {
        for ((width, height) in listOf(4000 to 3000, 12000 to 9000, 2049 to 1024, 3840 to 2160)) {
            val sample = MediaDecodeSizing.sampleSize(width, height, 2048)
            assertTrue("sample size is a power of two", sample > 0 && Integer.bitCount(sample) == 1)
            assertTrue("decoded long edge is bounded", (maxOf(width, height).toLong() + sample - 1) / sample <= 2048)
        }
    }

    @Test
    fun `small images are not unnecessarily downsampled`() {
        assertEquals(1, MediaDecodeSizing.sampleSize(1920, 1080, 2048))
        assertEquals(1, MediaDecodeSizing.sampleSize(0, 100, 2048))
        assertEquals(1, MediaDecodeSizing.sampleSize(4096, 2160, 0))
    }
}
