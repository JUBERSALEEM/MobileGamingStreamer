package com.arcstream.studio.capture

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ScreenFramePackingTest {
    @Test
    fun `display rotation fallback is used only before captured-content resize callbacks exist`() {
        assertEquals(true, usesDisplayRotationFallback(33))
        assertEquals(false, usesDisplayRotationFallback(34))
        assertEquals(false, usesDisplayRotationFallback(35))
    }

    @Test
    fun `converts padded RGBA rows when final row has no trailing padding`() {
        // Two 1-pixel RGBA rows, each begins four bytes apart, but the buffer ends immediately after row two.
        val plane = ByteBuffer.wrap(
            byteArrayOf(
                1, 2, 3, 4, 99, 99, 99, 99,
                5, 6, 7, 8
            )
        )

        assertArrayEquals(
            intArrayOf(0x04010203, 0x08050607),
            rgbaRowsToArgb(plane, width = 1, height = 2, pixelStride = 4, rowStride = 8)
        )
    }

    @Test
    fun `compacts inter-pixel padding without changing source buffer position`() {
        val plane = ByteBuffer.wrap(byteArrayOf(0, 10, 11, 12, 13, 99, 20, 21, 22, 23, 99))
        plane.position(1)
        val originalPosition = plane.position()

        assertArrayEquals(
            intArrayOf(0x0D0A0B0C, 0x17141516),
            rgbaRowsToArgb(plane, width = 2, height = 1, pixelStride = 5, rowStride = 10)
        )
        assertEquals(originalPosition, plane.position())
    }

    @Test
    fun `rejects truncated final image row instead of returning incomplete pixels`() {
        val plane = ByteBuffer.wrap(byteArrayOf(1, 2, 3, 4, 5, 6, 7))
        assertThrows(IllegalArgumentException::class.java) {
            rgbaRowsToArgb(plane, width = 1, height = 2, pixelStride = 4, rowStride = 4)
        }
    }
}
