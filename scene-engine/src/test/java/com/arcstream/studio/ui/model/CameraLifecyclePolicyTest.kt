package com.arcstream.studio.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraLifecyclePolicyTest {
    @Test
    fun `camera opens only with source permission and visible app or active broadcast`() {
        assertEquals(
            CameraLifecyclePolicy.Action.NO_SOURCE,
            CameraLifecyclePolicy.action(false, false, true, false)
        )
        assertEquals(
            CameraLifecyclePolicy.Action.PERMISSION_REQUIRED,
            CameraLifecyclePolicy.action(true, false, true, false)
        )
        assertEquals(
            CameraLifecyclePolicy.Action.PAUSE,
            CameraLifecyclePolicy.action(true, true, false, false)
        )
        assertEquals(
            CameraLifecyclePolicy.Action.OPEN,
            CameraLifecyclePolicy.action(true, true, false, true)
        )
    }

    @Test
    fun `preview and programme share one camera frame freshness boundary`() {
        assertTrue(CameraLifecyclePolicy.isFrameFresh(0L))
        assertTrue(CameraLifecyclePolicy.isFrameFresh(CameraLifecyclePolicy.FRAME_STALE_AFTER_MS))
        assertFalse(CameraLifecyclePolicy.isFrameFresh(CameraLifecyclePolicy.FRAME_STALE_AFTER_MS + 1L))
        assertFalse(CameraLifecyclePolicy.isFrameFresh(-1L))
    }

    @Test
    fun `stale frames recover once per stalled session`() {
        assertFalse(CameraLifecyclePolicy.shouldRecover(1_000L, 1_500L, false))
        assertTrue(CameraLifecyclePolicy.shouldRecover(1_500L, 1_500L, false))
        assertFalse(CameraLifecyclePolicy.shouldRecover(2_000L, 1_500L, true))
    }
}
