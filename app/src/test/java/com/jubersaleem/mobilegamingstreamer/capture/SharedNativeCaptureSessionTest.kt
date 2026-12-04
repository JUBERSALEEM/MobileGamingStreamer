package com.jubersaleem.mobilegamingstreamer.capture

import com.arcstream.studio.capture.ScreenCapture
import org.junit.Assert.assertEquals
import org.junit.Test

class SharedNativeCaptureSessionTest {
    @Test fun multipleReadersDoNotBecomeCaptureOwnersAndOldCleanupCannotEndNewRead() {
        val first = NativeScenePreviewRegistry.beginCapture()
        NativeScenePreviewRegistry.publishCapture(first, 1920, 1080)
        assertEquals(ScreenCapture.State.LIVE, NativeScenePreviewRegistry.captureSession.value.state)
        val second = NativeScenePreviewRegistry.beginCapture()
        NativeScenePreviewRegistry.publishCapture(second, 1080, 1920)
        NativeScenePreviewRegistry.endCapture(first)
        NativeScenePreviewRegistry.publishCapture(first, 1, 1)
        assertEquals(1080, NativeScenePreviewRegistry.captureSession.value.width)
        assertEquals(1920, NativeScenePreviewRegistry.captureSession.value.height)
        NativeScenePreviewRegistry.endCapture(second)
        NativeScenePreviewRegistry.publishCapture(second, 1, 1)
        assertEquals(ScreenCapture.State.ENDED, NativeScenePreviewRegistry.captureSession.value.state)
    }
}
