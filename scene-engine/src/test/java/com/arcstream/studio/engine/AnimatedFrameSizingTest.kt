package com.arcstream.studio.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class AnimatedFrameSizingTest {
    @Test
    fun largeLandscapeFramesAreBoundedAndKeepAspect() {
        assertEquals(1024 to 576, animatedFrameSize(3840, 2160, 1024))
    }

    @Test
    fun portraitFramesAreBoundedWithoutUpscaling() {
        assertEquals(512 to 1024, animatedFrameSize(512, 1024, 2048))
    }

    @Test
    fun tinyFramesRemainAtNativeSize() {
        assertEquals(12 to 8, animatedFrameSize(12, 8, 1024))
    }
}
