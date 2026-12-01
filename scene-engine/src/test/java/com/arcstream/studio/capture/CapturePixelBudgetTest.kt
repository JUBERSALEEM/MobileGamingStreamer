package com.arcstream.studio.capture

import org.junit.Assert.assertEquals
import org.junit.Test

class CapturePixelBudgetTest {
    @Test fun fullHdOutputIsNotLimitedToPreviewBudget() {
        assertEquals(1080 to 1920, capturePixelSize(1080, 1920, 1920))
        assertEquals(1920 to 1080, capturePixelSize(1920, 1080, 1920))
    }
    @Test fun twoKOutputKeepsTwoKSourceDetail() {
        assertEquals(2560 to 1440, capturePixelSize(2560, 1440, 2560))
        assertEquals(1440 to 2560, capturePixelSize(1440, 2560, 2560))
    }
    @Test fun phoneAspectIsPreservedNotStretchedToEncoderAspect() {
        assertEquals(2560 to 1181, capturePixelSize(3120, 1440, 2560))
    }
    @Test fun nativeLowResolutionIsNeverUpsampledByReader() {
        assertEquals(640 to 360, capturePixelSize(640, 360, 2560))
    }
    @Test fun previewRetainsBoundedDefaultBudget() {
        assertEquals(810 to 1440, capturePixelSize(1080, 1920, 1440))
    }
}
