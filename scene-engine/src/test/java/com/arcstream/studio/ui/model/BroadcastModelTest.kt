package com.arcstream.studio.ui.model

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the output plan: the render plan that both renderers consume, the background model, and quality
 * resolution against encoder capabilities.
 *
 * These are the decisions that decide whether a stream is the shape and size the user asked for, so all three are
 * pure Kotlin and checked here without a device.
 */
class BroadcastModelTest {

    // ------------------------------------------------------------------ render plan

    private val scene = SceneState(
        id = "s1",
        name = "Test",
        aspect = SceneAspect.VERTICAL,
        sources = listOf(
            SceneLayer(id = "a", label = "Screen", kind = SceneSourceKind.SCREEN, x = 0f, y = 0f, w = 1f, h = 1f),
            SceneLayer(id = "b", label = "Photo", kind = SceneSourceKind.IMAGE, x = 0.25f, y = 0.25f, w = 0.5f, h = 0.5f),
            SceneLayer(
                id = "c", label = "Hidden", kind = SceneSourceKind.TEXT,
                x = 0f, y = 0f, w = 0.2f, h = 0.2f, visible = false
            )
        )
    )

    @Test
    fun `fractions become pixels at the output size`() {
        val plan = SceneRenderPlan.of(scene, 1080, 1920)
        assertEquals(1080, plan.width)
        assertEquals(1920, plan.height)
        val photo = plan.layers.first { it.layer.id == "b" }
        assertEquals(270f, photo.left, 0.01f)
        assertEquals(480f, photo.top, 0.01f)
        assertEquals(810f, photo.right, 0.01f)
        assertEquals(1440f, photo.bottom, 0.01f)
    }

    @Test
    fun `a hidden source is not in the plan`() {
        val plan = SceneRenderPlan.of(scene, 1080, 1920)
        assertEquals(2, plan.layers.size)
        assertNull(plan.layers.firstOrNull { it.layer.id == "c" })
        assertEquals(1, plan.hiddenCount)
    }

    @Test
    fun `z-order is preserved exactly as the model lists it`() {
        val plan = SceneRenderPlan.of(scene, 1080, 1920)
        assertEquals(listOf("a", "b"), plan.layers.map { it.layer.id })
    }

    @Test
    fun `the same scene at preview scale is the same composition`() {
        // This is the property the whole "preview equals broadcast" rule rests on: one plan, two sizes.
        val broadcast = SceneRenderPlan.of(scene, 1080, 1920)
        val preview = SceneRenderPlan.of(scene, 270, 480)
        val broadcastPhoto = broadcast.layers.first { it.layer.id == "b" }
        val previewPhoto = preview.layers.first { it.layer.id == "b" }
        val ratio = 4f
        assertEquals(broadcastPhoto.left / ratio, previewPhoto.left, 0.01f)
        assertEquals(broadcastPhoto.top / ratio, previewPhoto.top, 0.01f)
        assertEquals(broadcastPhoto.width / ratio, previewPhoto.width, 0.01f)
    }

    @Test
    fun `a degenerate output size is raised to something drawable rather than producing an empty frame`() {
        val plan = SceneRenderPlan.of(scene, 0, 0)
        assertTrue(plan.width >= 2)
        assertTrue(plan.height >= 2)
    }

    @Test
    fun `rotation is carried into the plan unchanged`() {
        val rotated = scene.copy(
            sources = listOf(
                SceneLayer(
                    id = "r", label = "Rotated", kind = SceneSourceKind.IMAGE,
                    x = 0.1f, y = 0.1f, w = 0.5f, h = 0.3f, rotation = 27f
                )
            )
        )
        val plan = SceneRenderPlan.of(rotated, 1080, 1920)
        assertEquals(27f, plan.layers.first().rotation, 0.001f)
    }

    // ------------------------------------------------------------------ fit maths

    @Test
    fun `fit letterboxes a wide picture inside a tall box`() {
        val placed = FitMath.place(100f, 200f, contentAspect = 2f, fit = LayerFit.FIT)
        assertEquals(100f, placed.width, 0.01f)
        assertEquals(50f, placed.height, 0.01f)
        // Centred vertically: (200 - 50) / 2 = 75.
        assertEquals(75f, placed.top, 0.01f)
        assertEquals(100f / 50f, placed.width / placed.height, 0.01f)
    }

    @Test
    fun `fill crops a wide picture to cover a tall box`() {
        val placed = FitMath.place(100f, 200f, contentAspect = 2f, fit = LayerFit.FILL)
        assertEquals(400f, placed.width, 0.01f)
        assertEquals(200f, placed.height, 0.01f)
        // Overflow is split evenly on both sides, which is what keeps the crop centred.
        assertEquals(-150f, placed.left, 0.01f)
    }

    @Test
    fun `stretch gives the box's own rectangle whatever the picture's shape`() {
        val placed = FitMath.place(100f, 200f, contentAspect = 2f, fit = LayerFit.STRETCH)
        assertEquals(0f, placed.left)
        assertEquals(0f, placed.top)
        assertEquals(100f, placed.width, 0.01f)
        assertEquals(200f, placed.height, 0.01f)
    }

    @Test
    fun `fit on a picture of the box's own shape fills it exactly`() {
        val placed = FitMath.place(100f, 50f, contentAspect = 2f, fit = LayerFit.FIT)
        assertEquals(0f, placed.left, 0.01f)
        assertEquals(0f, placed.top, 0.01f)
        assertEquals(100f, placed.width, 0.01f)
        assertEquals(50f, placed.height, 0.01f)
    }

    @Test
    fun `fit and fill never distort the picture's aspect`() {
        for (fit in listOf(LayerFit.FIT, LayerFit.FILL)) {
            val placed = FitMath.place(100f, 200f, contentAspect = 1.5f, fit = fit)
            val ratio = placed.width / placed.height
            assertTrue("$fit kept the content aspect", abs(ratio - 1.5f) < 0.01f)
        }
    }

    // ------------------------------------------------------------------ background

    @Test
    fun `the default background is the studio dark the canvas always had`() {
        val background = SceneBackground()
        assertEquals(BackgroundMode.SOLID, background.mode)
        assertEquals(SceneBackground.DEFAULT_COLOR, background.color)
    }

    @Test
    fun `only the blurred capture mode needs the live capture`() {
        assertTrue(SceneBackground(mode = BackgroundMode.BLUR).needsCapture)
        assertFalse(SceneBackground(mode = BackgroundMode.SOLID).needsCapture)
        assertFalse(SceneBackground(mode = BackgroundMode.GRADIENT).needsCapture)
        assertFalse(SceneBackground(mode = BackgroundMode.IMAGE).needsCapture)
        assertFalse(SceneBackground(mode = BackgroundMode.TRANSPARENT).needsCapture)
    }

    @Test
    fun `every preset is a solid colour a user can pick`() {
        assertTrue(SceneBackground.PRESETS.size >= 6)
        assertTrue(SceneBackground.PRESETS.all { it.second in 0..0xFFFFFFFFL })
    }

    @Test
    fun `a gradient direction has distinct endpoints so the wash has a direction`() {
        val topDown = GradientDirection.TOP_DOWN
        assertEquals(topDown.startX, topDown.endX, 0f)
        assertTrue(topDown.endY > topDown.startY)
        val leftRight = GradientDirection.LEFT_RIGHT
        assertTrue(leftRight.endX > leftRight.startX)
        assertEquals(leftRight.startY, leftRight.endY, 0f)
    }

    @Test
    fun `a transparent background still resolves to a colour before encoding`() {
        val transparent = SceneBackground(mode = BackgroundMode.TRANSPARENT)
        // H.264 over RTMP has no alpha; the fallback is what the frame becomes.
        assertEquals(SceneBackground.BLACK, transparent.fallback)
        assertFalse(transparent.usesColour)
    }

    // ------------------------------------------------------------------ output resolution

    @Test
    fun `a portrait canvas offers only portrait outputs`() {
        val portrait = OutputResolution.forCanvas(SceneAspect.VERTICAL)
        assertEquals(3, portrait.size)
        assertTrue(portrait.all { it.portrait })
        assertEquals(OutputResolution.P1440, portrait.first())
    }

    @Test
    fun `a landscape canvas offers only landscape outputs`() {
        val landscape = OutputResolution.forCanvas(SceneAspect.HORIZONTAL)
        assertEquals(3, landscape.size)
        assertTrue(landscape.none { it.portrait })
        assertEquals(OutputResolution.L1440, landscape.first())
    }

    @Test
    fun `every output resolution is a real 9 by 16 or 16 by 9 shape`() {
        for (resolution in OutputResolution.entries) {
            val expected = if (resolution.portrait) 9f / 16f else 16f / 9f
            assertTrue(
                "${resolution.pixels} is ${resolution.pixels}",
                abs(resolution.ratio - expected) < 0.001f
            )
        }
    }

    // ------------------------------------------------------------------ quality resolution

    private object Capable1080 : BroadcastQuality.EncoderCapabilities {
        override val maxWidth = 1920
        override val maxHeight = 1920
        override val maxFps = 60
        override val maxBitrate: Int? = 40_000_000
    }

    private object CapableOnly720 : BroadcastQuality.EncoderCapabilities {
        override val maxWidth = 1280
        override val maxHeight = 1280
        override val maxFps = 30
        override val maxBitrate: Int? = 8_000_000
    }

    @Test
    fun `QHD 60 profile is independently evaluated in landscape and portrait`() {
        val bothOrientations = object : BroadcastQuality.EncoderCapabilities {
            override val maxWidth = 2560
            override val maxHeight = 2560
            override val maxFps = 60
            override val maxBitrate: Int? = 25_000_000
            override fun supports(width: Int, height: Int, fps: Int): Boolean =
                fps == 60 && ((width == 2560 && height == 1440) || (width == 1440 && height == 2560))
        }
        val landscape = BroadcastQuality.resolve(BroadcastProfile.QHD_60, SceneAspect.HORIZONTAL, bothOrientations)
        val portrait = BroadcastQuality.resolve(BroadcastProfile.QHD_60, SceneAspect.VERTICAL, bothOrientations)
        assertEquals(OutputResolution.L1440, landscape.resolution)
        assertEquals(OutputResolution.P1440, portrait.resolution)
        assertEquals(60, landscape.fps)
        assertEquals(60, portrait.fps)
        assertNull(landscape.adjustment)
        assertNull(portrait.adjustment)
    }

    @Test
    fun `QHD capability for one orientation does not imply support for the other`() {
        val landscapeOnly = object : BroadcastQuality.EncoderCapabilities {
            override val maxWidth = 2560
            override val maxHeight = 1440
            override val maxFps = 60
            override val maxBitrate: Int? = 25_000_000
            override fun supports(width: Int, height: Int, fps: Int): Boolean =
                width == 2560 && height == 1440 && fps == 60
        }
        assertTrue(landscapeOnly.supports(2560, 1440, 60))
        assertFalse(landscapeOnly.supports(1440, 2560, 60))
        val portrait = BroadcastQuality.resolve(BroadcastProfile.QHD_60, SceneAspect.VERTICAL, landscapeOnly)
        assertNotNull(portrait.adjustment)
        assertFalse(portrait.resolution == OutputResolution.P1440 && portrait.fps == 60 && portrait.adjustment == null)
    }

    @Test
    fun `a capable encoder gets exactly what the profile asks for`() {
        val output = BroadcastQuality.resolve(BroadcastProfile.HIGH, SceneAspect.VERTICAL, Capable1080)
        assertEquals(OutputResolution.P1080, output.resolution)
        assertEquals(30, output.fps)
        assertEquals(6000, output.bitrateKbps)
        assertNull(output.adjustment)
    }

    @Test
    fun `an encoder that cannot do 1080p is downgraded and says so`() {
        val output = BroadcastQuality.resolve(BroadcastProfile.HIGH, SceneAspect.VERTICAL, CapableOnly720)
        assertEquals(OutputResolution.P720, output.resolution)
        assertNotNull(output.adjustment)
        assertTrue(output.adjustment!!.contains("1080"))
    }

    @Test
    fun `an encoder that cannot do 60 fps is downgraded and the bitrate follows the frame rate`() {
        val output = BroadcastQuality.resolve(BroadcastProfile.HIGH_FPS, SceneAspect.VERTICAL, CapableOnly720)
        assertEquals(30, output.fps)
        // 5000 kbps was asked for at 60; at 30 the same picture needs half the bits. Integer division of
        // 5000 * 30 / 60 lands exactly on 2500.
        assertEquals(2500, output.bitrateKbps)
        assertTrue(output.adjustment!!.contains("60"))
    }

    @Test
    fun `a bitrate ceiling caps the request and is reported`() {
        val capped = object : BroadcastQuality.EncoderCapabilities {
            override val maxWidth = 1920
            override val maxHeight = 1920
            override val maxFps = 30
            override val maxBitrate: Int? = 3_000_000
        }
        val output = BroadcastQuality.resolve(BroadcastProfile.HIGH, SceneAspect.VERTICAL, capped)
        assertEquals(3000, output.bitrateKbps)
        assertTrue(output.adjustment!!.contains("capped"))
    }

    @Test
    fun `the conservative fallback assumes the lowest common denominator`() {
        val output = BroadcastQuality.resolve(
            BroadcastProfile.HIGH,
            SceneAspect.VERTICAL,
            BroadcastQuality.EncoderCapabilities.CONSERVATIVE
        )
        // 1920 tall is above the conservative 1280 limit, so it must come down rather than be attempted.
        assertEquals(OutputResolution.P720, output.resolution)
        assertTrue(output.fps <= 30)
    }

    @Test
    fun `the keyframe interval is expressed in frames for the encoder`() {
        val output = BroadcastOutput(OutputResolution.P1080, fps = 30, bitrateKbps = 6000, keyframeSeconds = 2)
        assertEquals(60, output.keyframeFrames)
    }

    @Test
    fun `a profile's target height picks the nearest resolution on either canvas`() {
        assertEquals(OutputResolution.P1080, BroadcastProfile.HIGH.resolutionFor(SceneAspect.VERTICAL))
        assertEquals(OutputResolution.P720, BroadcastProfile.LOW.resolutionFor(SceneAspect.VERTICAL))
        assertEquals(OutputResolution.L1080, BroadcastProfile.HIGH.resolutionFor(SceneAspect.HORIZONTAL))
        assertEquals(OutputResolution.L720, BroadcastProfile.HIGH_FPS.resolutionFor(SceneAspect.HORIZONTAL))
    }
}
