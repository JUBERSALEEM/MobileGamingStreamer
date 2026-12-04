package com.jubersaleem.mobilegamingstreamer.scene

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.arcstream.studio.capture.ScreenCaptureRegistry
import com.arcstream.studio.capture.ScreenCaptureService
import com.arcstream.studio.ui.model.SceneAspect
import com.arcstream.studio.ui.model.SceneBackground
import com.arcstream.studio.ui.model.SceneLayer
import com.arcstream.studio.ui.model.SceneSourceKind
import com.arcstream.studio.ui.model.SceneState
import com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner
import com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnership
import com.jubersaleem.mobilegamingstreamer.sceneengine.ProgrammeRenderer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** One consent/producer shared by independently edited landscape and portrait scene readers. */
@RunWith(AndroidJUnit4::class)
class LocalSceneDesignerServiceTest {
    @Test fun preBroadcastCaptureRendersReferenceSceneAndReleasesOwnership() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        ProjectionProbeActivity.grant = null
        ProjectionProbeActivity.serviceReady = CountDownLatch(1)
        val scenario = ActivityScenario.launch<ProjectionProbeActivity>(
            Intent(context, ProjectionProbeActivity::class.java).putExtra("landscape", true))
        val renderer = ProgrammeRenderer()
        try {
            val allow = device.wait(Until.findObject(By.text(Pattern.compile(
                "Start now|Start recording|Start", Pattern.CASE_INSENSITIVE))), 15_000)
            requireNotNull(allow).click()
            assertTrue(ProjectionProbeActivity.serviceReady.await(10, TimeUnit.SECONDS))
            val grant = requireNotNull(ProjectionProbeActivity.grant)
            context.startForegroundService(ScreenCaptureService.intentFor(context, grant.first, grant.second))
            await("Reference local capture did not produce input") { ScreenCaptureRegistry.frame.value != null }
            assertEquals(CaptureOwner.DESIGNER, CaptureOwnership.gate.holder())
            val screen = SceneLayer("screen", "Screen", SceneSourceKind.SCREEN, 0f, 0f, 1f, 1f / 3f)
            val scene = SceneState("local-test", "Local", SceneAspect.VERTICAL,
                sources = listOf(screen), background = SceneBackground(color = 0xFF000000))
            val first = Bitmap.createBitmap(216, 384, Bitmap.Config.ARGB_8888)
            renderer.draw(Canvas(first), 216, 384, scene)
            assertEquals(Color.BLACK, first.getPixel(108, 380))
            val updated = Bitmap.createBitmap(216, 384, Bitmap.Config.ARGB_8888)
            renderer.draw(Canvas(updated), 216, 384, scene.copy(sources = listOf(screen.copy(y = 2f / 3f))))
            assertEquals(Color.BLACK, updated.getPixel(108, 3))
            assertTrue("Captured source should draw coloured pixels", (260 until 380).any { y ->
                updated.getPixel(108, y) != Color.BLACK
            })
            // The very same capture feeds another canvas, without another permission/service start.
            val landscape = SceneState("landscape-reader", "Landscape", SceneAspect.HORIZONTAL,
                sources = listOf(screen.copy(id = "landscape-screen", h = 1f)),
                background = SceneBackground(color = 0xFF000000))
            val landscapeBitmap = Bitmap.createBitmap(384, 216, Bitmap.Config.ARGB_8888)
            renderer.draw(Canvas(landscapeBitmap), 384, 216, landscape)
            assertTrue("Shared input missing from landscape reader", (10 until 200).any { y ->
                landscapeBitmap.getPixel(192, y) != Color.BLACK
            })
            val hiddenPortrait = Bitmap.createBitmap(216, 384, Bitmap.Config.ARGB_8888)
            renderer.draw(Canvas(hiddenPortrait), 216, 384,
                scene.copy(sources = listOf(screen.copy(visible = false))))
            assertEquals(Color.BLACK, hiddenPortrait.getPixel(108, 20))
            assertTrue("Hiding one layer stopped the shared capture", ScreenCaptureRegistry.frame.value != null)
            assertEquals(CaptureOwner.DESIGNER, CaptureOwnership.gate.holder())
            renderer.draw(Canvas(landscapeBitmap), 384, 216, landscape)
            assertTrue("Editing portrait affected landscape", (10 until 200).any { y ->
                landscapeBitmap.getPixel(192, y) != Color.BLACK
            })
            ScreenCaptureService.stop(context)
            await("Local capture did not release ownership") { CaptureOwnership.gate.holder() == null }
        } finally {
            renderer.release()
            ScreenCaptureService.stop(context)
            context.stopService(Intent(context, ProjectionProbeService::class.java))
            scenario.close()
        }
    }
    private fun await(message: String, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 15_000L
        while (!predicate() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50L)
        assertTrue(message, predicate())
    }
}
