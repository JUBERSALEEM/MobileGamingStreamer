package com.jubersaleem.mobilegamingstreamer.sceneengine

import android.graphics.Bitmap
import android.graphics.Color
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pixel contract for the native RGBA copy: red/blue cannot be interchanged. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RgbaBitmapInteropTest {
    @Test fun nativeCopyPreservesOpaqueRgbAcrossPaddedRows() {
        val input = ByteBuffer.wrap(byteArrayOf(
            -1, 0, 0, -1, 0, -1, 0, -1, 77, 77, 77, 77,
            0, 0, -1, -1, -1, -1, -1, -1))
        val rgba = packRgbaRows(input, 2, 2, 12, ByteBuffer.allocateDirect(16))
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        try {
            if (BitmapPixelLayout.acceptsRgba) bitmap.copyPixelsFromBuffer(rgba)
            else {
                val argb = com.arcstream.studio.capture.rgbaRowsToArgb(input, 2, 2, 4, 12)
                bitmap.setPixels(argb, 0, 2, 0, 0, 2, 2)
            }
            assertEquals(Color.RED, bitmap.getPixel(0, 0))
            assertEquals(Color.GREEN, bitmap.getPixel(1, 0))
            assertEquals(Color.BLUE, bitmap.getPixel(0, 1))
            assertEquals(Color.WHITE, bitmap.getPixel(1, 1))
        } finally { bitmap.recycle() }
    }
}
