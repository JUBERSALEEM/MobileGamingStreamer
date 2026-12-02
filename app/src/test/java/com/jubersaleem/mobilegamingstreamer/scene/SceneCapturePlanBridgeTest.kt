package com.jubersaleem.mobilegamingstreamer.scene

import com.jubersaleem.mobilegamingstreamer.capture.OutputTransform
import com.jubersaleem.mobilegamingstreamer.destinations.ScalingMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SceneCapturePlanBridgeTest {
    @Test fun preservesLegacyViewportAndCropAcrossOrientationScalingAndPan() {
        val sizes = listOf(2400 to 1080, 1080 to 2400, 1920 to 1080, 1080 to 1920)
        for ((sw, sh) in sizes) for ((ow, oh) in sizes) {
            for (mode in ScalingMode.values()) for (pan in listOf(-100, 0, 100)) {
                val legacy = (OutputTransform.resolve(sw, sh, ow, oh, mode,
                    cropPanPercent = pan, cropTiltPercent = -pan) as OutputTransform.Result.Success).placement
                val bridged = requireNotNull(SceneCapturePlanBridge.resolve(sw, sh, ow, oh, mode, pan, -pan))
                assertEquals(legacy.destination, bridged.viewport)
                val crop = legacy.sourceCrop
                assertArrayEquals(floatArrayOf(crop.left.toFloat() / sw,
                    1f - crop.bottom.toFloat() / sh, crop.width.toFloat() / sw,
                    crop.height.toFloat() / sh), bridged.producerCrop(), 0.000001f)
                assertEquals(legacy.destination.width.toDouble(), bridged.normalizedBox.width * ow, 0.000001)
            }
        }
    }

    @Test fun invalidCaptureReturnsNoReplacementPlan() {
        assertNull(SceneCapturePlanBridge.resolve(0, 100, 1080, 1920, ScalingMode.FIT, 0, 0))
        assertNull(SceneCapturePlanBridge.resolve(100, 100, 0, 1920, ScalingMode.FIT, 0, 0))
    }
}
