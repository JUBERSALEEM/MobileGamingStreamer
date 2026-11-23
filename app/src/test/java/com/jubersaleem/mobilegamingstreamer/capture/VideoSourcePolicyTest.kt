package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P3 source-selection pins: ordinary streaming stays on the direct
 * pipeline; compositing runs only for explicit or real scene content.
 */
class VideoSourcePolicyTest {
    @Test fun noSceneContentUsesDirectPipeline() {
        assertFalse(
            VideoSourcePolicy.shouldUseSceneSource(
                explicitSceneExtra = false,
                streamableSpecCount = 0,
                legacyTextPresent = false,
                pristineDefaultScene = false
            )
        )
    }

    @Test fun pristineDefaultSceneUsesDirectPipeline() {
        // The untouched shipped Starter scene is capture-only intent:
        // its seeded watermark layer must not drag every GO LIVE
        // through the GL compositor.
        assertFalse(
            VideoSourcePolicy.shouldUseSceneSource(
                explicitSceneExtra = false,
                streamableSpecCount = 1,
                legacyTextPresent = false,
                pristineDefaultScene = true
            )
        )
    }

    @Test fun userSceneContentUsesCompositor() {
        assertTrue(
            VideoSourcePolicy.shouldUseSceneSource(
                explicitSceneExtra = false,
                streamableSpecCount = 2,
                legacyTextPresent = false,
                pristineDefaultScene = false
            )
        )
    }

    @Test fun explicitOverrideAlwaysComposites() {
        assertTrue(
            VideoSourcePolicy.shouldUseSceneSource(
                explicitSceneExtra = true,
                streamableSpecCount = 0,
                legacyTextPresent = false,
                pristineDefaultScene = true
            )
        )
    }

    @Test fun legacyOverlayTextComposites() {
        assertTrue(
            VideoSourcePolicy.shouldUseSceneSource(
                explicitSceneExtra = false,
                streamableSpecCount = 0,
                legacyTextPresent = true,
                pristineDefaultScene = false
            )
        )
    }

    @Test fun pristineComparisonNeedsBothSides() {
        assertFalse(VideoSourcePolicy.isPristineDefaultEncoding(null, "abc"))
        assertFalse(VideoSourcePolicy.isPristineDefaultEncoding("abc", null))
        assertFalse(VideoSourcePolicy.isPristineDefaultEncoding("", ""))
        assertFalse(VideoSourcePolicy.isPristineDefaultEncoding("a", "b"))
        assertTrue(VideoSourcePolicy.isPristineDefaultEncoding("same", "same"))
    }
}

/**
 * P3 no-frame fallback pins: a started-but-silent compositor falls
 * back to the direct source instead of wedging on starting.
 */
class SceneNoFramePolicyTest {
    @Test fun silentSceneSourceFallsBack() {
        assertTrue(
            SceneNoFramePolicy.shouldFallbackToDirectSource(
                activeIsSceneSource = true,
                anyOutputConfirmed = false,
                fallbackAlreadyDone = false,
                stopping = false,
                hasDisplay = true
            )
        )
    }

    @Test fun confirmedOutputNeverFallsBack() {
        assertFalse(
            SceneNoFramePolicy.shouldFallbackToDirectSource(
                activeIsSceneSource = true,
                anyOutputConfirmed = true,
                fallbackAlreadyDone = false,
                stopping = false,
                hasDisplay = true
            )
        )
    }

    @Test fun fallbackRunsAtMostOnce() {
        assertFalse(
            SceneNoFramePolicy.shouldFallbackToDirectSource(
                activeIsSceneSource = true,
                anyOutputConfirmed = false,
                fallbackAlreadyDone = true,
                stopping = false,
                hasDisplay = true
            )
        )
    }

    @Test fun directSourceNeverFallsBack() {
        assertFalse(
            SceneNoFramePolicy.shouldFallbackToDirectSource(
                activeIsSceneSource = false,
                anyOutputConfirmed = false,
                fallbackAlreadyDone = false,
                stopping = false,
                hasDisplay = true
            )
        )
    }

    @Test fun stoppingOrGoneDisplayNeverFallsBack() {
        assertFalse(
            SceneNoFramePolicy.shouldFallbackToDirectSource(
                activeIsSceneSource = true,
                anyOutputConfirmed = false,
                fallbackAlreadyDone = false,
                stopping = true,
                hasDisplay = true
            )
        )
        assertFalse(
            SceneNoFramePolicy.shouldFallbackToDirectSource(
                activeIsSceneSource = true,
                anyOutputConfirmed = false,
                fallbackAlreadyDone = false,
                stopping = false,
                hasDisplay = false
            )
        )
    }
}
