package com.jubersaleem.mobilegamingstreamer.sceneengine

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class RgbaFramePackingTest {
    @Test fun packsPaddedRowsWithoutRequiringFinalPaddingOrChangingSourceCursor() {
        val input = ByteBuffer.wrap(byteArrayOf(99, 1, 2, 3, 4, 5, 6, 7, 8, 88, 88,
            9, 10, 11, 12, 13, 14, 15, 16))
        input.position(1)
        val output = ByteBuffer.allocateDirect(16)
        val packed = packRgbaRows(input, 2, 2, 10, output)
        val bytes = ByteArray(16); packed.get(bytes)
        assertArrayEquals(ByteArray(16) { (it + 1).toByte() }, bytes)
        assertEquals(1, input.position())
        assertEquals(19, input.limit())
    }

    @Test fun contiguousPathKeepsExactRgbaByteOrderAndAlpha() {
        val rgba = byteArrayOf(-1, 0, 0, -1, 0, -1, 0, 127, 0, 0, -1, 0)
        val packed = packRgbaRows(ByteBuffer.wrap(rgba), 3, 1, 12, ByteBuffer.allocateDirect(12))
        val result = ByteArray(12); packed.get(result)
        assertArrayEquals(rgba, result)
    }

    @Test fun reusedScratchHasNoTailFromPreviousFrame() {
        val out = ByteBuffer.allocateDirect(16)
        packRgbaRows(ByteBuffer.wrap(ByteArray(16) { 42 }), 2, 2, 8, out)
        val next = packRgbaRows(ByteBuffer.wrap(byteArrayOf(1, 2, 3, 4)), 1, 1, 4, out)
        assertEquals(4, next.remaining())
        assertEquals(1.toByte(), next.get())
    }

    @Test(expected = IllegalArgumentException::class)
    fun truncatedFinalPixelIsRejected() {
        packRgbaRows(ByteBuffer.allocate(17), 2, 2, 10, ByteBuffer.allocateDirect(16))
    }

    @Test(expected = IllegalArgumentException::class)
    fun tooSmallStrideIsRejected() {
        packRgbaRows(ByteBuffer.allocate(16), 2, 2, 7, ByteBuffer.allocateDirect(16))
    }
}
