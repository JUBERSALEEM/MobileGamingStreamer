package com.jubersaleem.mobilegamingstreamer.sceneengine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.arcstream.studio.capture.ScreenCaptureRegistry
import com.arcstream.studio.ui.model.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Native pixel tests for the actual production prepared-frame renderer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProgrammePreparedFrameTest {
    private val renderer = ProgrammeRenderer()
    private fun scene(color: Long) = SceneState("test", "test", background = SceneBackground(color = color))
    @After fun cleanup() { renderer.release(); ScreenCaptureRegistry.ended("test ended") }

    @Test fun captureFrameGapDoesNotRemoveScreenFromPreparedScene() {
        val bitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GREEN)
        ScreenCaptureRegistry.beginning()
        ScreenCaptureRegistry.publish(com.arcstream.studio.capture.ScreenFrame(
            bitmap, 1f, 1L, 1L, 1L))
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(20))
        val source = scene(0xFF000000).copy(sources = listOf(
            SceneLayer("screen", "Screen", SceneSourceKind.SCREEN, 0f, 0f, 1f, 1f)))
        val prepared = renderer.prepare(20, 20, source)
        assertTrue(prepared.images.values.any { it === bitmap })
        ScreenCaptureRegistry.ended("revoked")
        assertTrue(renderer.prepare(20, 20, source).images.values.all { it == null })
    }

    @Test fun unchangedStaticSceneHasStableKeyAndEditsInvalidateIt() {
        val source = scene(0xFFFF0000)
        assertEquals(renderer.prepare(100, 100, source).key, renderer.prepare(100, 100, source).key)
        assertNotEquals(renderer.prepare(100, 100, source).key, renderer.prepare(100, 100, scene(0xFF0000FF)).key)
        assertNotEquals(renderer.prepare(100, 100, source).key, renderer.prepare(100, 200, source).key)
    }

    @Test fun removedOrReorderedLayersInvalidateThePreparedKey() {
        val a = SceneLayer("a", "Title", SceneSourceKind.TEXT, 0f, 0f, 1f, 0.2f)
        val b = a.copy(id = "b", label = "Other")
        val source = scene(0xFF000000).copy(sources = listOf(a, b))
        val first = renderer.prepare(100, 100, source).key
        assertNotEquals(first, renderer.prepare(100, 100, source.copy(sources = listOf(b, a))).key)
        assertNotEquals(first, renderer.prepare(100, 100, source.copy(sources = listOf(a))).key)
    }

    @Test fun timerBitmapGenerationInvalidatesWithoutSceneEdits() {
        val source = scene(0xFF000000).copy(sources = listOf(
            SceneLayer("timer", "Timer", SceneSourceKind.TIMER, 0f, 0f, 1f, 1f)))
        val first = renderer.prepare(100, 100, source)
        val bitmap = first.images.values.first()!!
        bitmap.eraseColor(Color.GREEN)
        assertNotEquals(first.key, renderer.prepare(100, 100, source).key)
    }

    @Test fun throughBlackMidpointReallyIsBlackRatherThanFullOutgoingScene() {
        val outgoing = scene(0xFFFF0000)
        val incoming = scene(0xFF0000FF).copy(id = "next")
        val frame = TransitionFrame(incoming, outgoing, SceneTransition.FADE_THROUGH_BLACK,
            0.5f, 0f, 0f, true)
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        try {
            renderer.draw(Canvas(bitmap), 32, 32, incoming, frame)
            assertEquals(Color.BLACK, bitmap.getPixel(16, 16))
        } finally { bitmap.recycle() }
    }

    @Test fun normalSceneAndPreparedSceneHaveIdenticalPixelsInBothOrientations() {
        for ((width, height) in listOf(80 to 40, 40 to 80)) {
            val a = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                val source = scene(0xFF2367AB)
                renderer.draw(Canvas(a), width, height, source)
                renderer.drawPrepared(Canvas(b), renderer.prepare(width, height, source))
                assertTrue(a.sameAs(b))
            } finally { a.recycle(); b.recycle() }
        }
    }
}
