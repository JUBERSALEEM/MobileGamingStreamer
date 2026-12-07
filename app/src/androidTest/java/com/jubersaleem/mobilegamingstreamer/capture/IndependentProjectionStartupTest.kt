package com.jubersaleem.mobilegamingstreamer.capture

import android.content.Intent
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.jubersaleem.mobilegamingstreamer.scene.ProjectionProbeActivity
import com.jubersaleem.mobilegamingstreamer.scene.ProjectionProbeService
import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/** Real projection/VirtualDisplay/SurfaceTexture startup through the independent production engine.
 * No codec/network fixture: isolate whether capture actually reaches updateTexImage before its timeout.
 * Does not certify Samsung startup, encoder throughput, RTMP delivery or physical-device FPS.
 */
@RunWith(AndroidJUnit4::class)
class IndependentProjectionStartupTest {
    @Test fun landscapeCaptureStartsWhenInitialSceneSizeIsPortrait() = probe(true, 1080, 1920)
    @Test fun portraitCaptureStartsWhenInitialSceneSizeIsLandscape() = probe(false, 1920, 1080)

    @Test fun repeatedPortraitAndLandscapeConsentStartupAndTeardown() {
        repeat(2) {
            probe(true, 1080, 1920)
            probe(false, 1920, 1080)
        }
    }

    @Test fun repeatedNativeDisplayResizeResumesFreshAcquisition() = probe(true, 1080, 1920, true)

    @Test fun repeatedNativeResizeWithChangingPixelsResumesFreshAcquisition() =
        probe(true, 1080, 1920, true, true)

    /** Runtime regression: a stopped grant cannot be reused, while the same
     * engine must acquire a frame from a separately consented projection. This
     * capture-only fixture does not assert codec, audio or receiver continuity. */
    @Test fun freshConsentReattachesCaptureWithoutRecreatingEngine() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        device.wakeUp()
        ProjectionProbeActivity.grant = null
        ProjectionProbeActivity.serviceReady = CountDownLatch(1)
        val first = ActivityScenario.launch<ProjectionProbeActivity>(
            Intent(context, ProjectionProbeActivity::class.java).putExtra("landscape", true).putExtra("moving", true))
        var second: ActivityScenario<ProjectionProbeActivity>? = null
        var oldProjection: MediaProjection? = null
        var newProjection: MediaProjection? = null
        var engine: DualOutputEngine? = null
        try {
            com.jubersaleem.mobilegamingstreamer.scene.ProjectionConsentProbe.approve(device)
            assertTrue(ProjectionProbeActivity.serviceReady.await(10, TimeUnit.SECONDS))
            val grant = requireNotNull(ProjectionProbeActivity.grant)
            oldProjection = context.getSystemService(MediaProjectionManager::class.java).getMediaProjection(grant.first, grant.second)
            val stopped = CountDownLatch(1)
            oldProjection!!.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopped.countDown() }
            }, android.os.Handler(android.os.Looper.getMainLooper()))
            val frames = java.util.concurrent.LinkedBlockingQueue<Any>()
            val capture = DualOutputEngine(emptyList(), null, 128_000, 48_000,
                mediaProjection = oldProjection, densityDpi = context.resources.displayMetrics.densityDpi,
                referenceContext = context, callbacks = object : DualOutputEngine.Callbacks {
                    override fun onCaptureFrame(projection: Any) { frames.offer(projection) }
                    override fun onPipelineLive(id: String) = Unit
                    override fun onPipelineFailed(id: String, reason: FailureReason) = Unit
                    override fun onPipelineReconnecting(id: String, attempt: Int, reason: FailureReason) = Unit
                    override fun onRenderFps(fps: Double) = Unit
                    override fun onAllPipelinesEnded() = Unit
                })
            engine = capture
            var started = false
            instrumentation.runOnMainSync { started = capture.start(1080, 1920) }
            assertTrue(started)
            assertTrue("old projection did not produce an acquired frame", frames.poll(10, TimeUnit.SECONDS) === oldProjection)
            oldProjection!!.stop()
            assertTrue("Android stop callback not delivered", stopped.await(10, TimeUnit.SECONDS))
            assertTrue("capture detach failed", capture.suspendCapture().get(10, TimeUnit.SECONDS))
            assertTrue("engine terminated while capture was detached", capture.isRunning)
            first.close()
            ProjectionProbeActivity.grant = null
            ProjectionProbeActivity.serviceReady = CountDownLatch(1)
            second = ActivityScenario.launch<ProjectionProbeActivity>(
                Intent(context, ProjectionProbeActivity::class.java).putExtra("landscape", true).putExtra("moving", true))
            com.jubersaleem.mobilegamingstreamer.scene.ProjectionConsentProbe.approve(device)
            assertTrue(ProjectionProbeActivity.serviceReady.await(10, TimeUnit.SECONDS))
            val freshGrant = requireNotNull(ProjectionProbeActivity.grant)
            newProjection = context.getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(freshGrant.first, freshGrant.second)
            assertTrue("new consent reused old projection", newProjection !== oldProjection)
            assertTrue("new projection attachment failed", capture.attachCapture(requireNotNull(newProjection)).get(10, TimeUnit.SECONDS))
            assertTrue("fresh projection did not produce an acquired frame", frames.poll(10, TimeUnit.SECONDS) === newProjection)
            assertTrue("engine terminated during reattachment", capture.isRunning)
        } finally {
            engine?.releaseAsync()?.get(15, TimeUnit.SECONDS)
            newProjection?.stop()
            oldProjection?.stop()
            second?.close()
            first.close()
            context.stopService(Intent(context, ProjectionProbeService::class.java))
        }
    }

    private fun probe(landscape: Boolean, initialWidth: Int, initialHeight: Int, resize: Boolean = false,
        moving: Boolean = false) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        device.wakeUp()
        ProjectionProbeActivity.clearEvents()
        ProjectionProbeActivity.grant = null
        ProjectionProbeActivity.serviceReady = CountDownLatch(1)
        var projection: MediaProjection? = null
        var engine: DualOutputEngine? = null
        val scenario = ActivityScenario.launch<ProjectionProbeActivity>(
            Intent(context, ProjectionProbeActivity::class.java).putExtra("landscape", landscape).putExtra("moving", moving))
        var primaryFailure: Throwable? = null
        try {
            com.jubersaleem.mobilegamingstreamer.scene.ProjectionConsentProbe.approve(device)
            assertTrue(ProjectionProbeActivity.serviceReady.await(10, TimeUnit.SECONDS))
            val grant = requireNotNull(ProjectionProbeActivity.grant)
            projection = context.getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(grant.first, grant.second)
            Probe.configure(true)
            val events = java.util.concurrent.LinkedBlockingQueue<String>()
            val capture = DualOutputEngine(emptyList(), null, 128_000, 48_000,
                mediaProjection = projection, densityDpi = context.resources.displayMetrics.densityDpi,
                referenceContext = context, callbacks = object : DualOutputEngine.Callbacks {
                    override fun onCaptureEvent(detail: String) { events.offer(detail) }
                    override fun onPipelineLive(id: String) = Unit
                    override fun onPipelineFailed(id: String, reason: FailureReason) = Unit
                    override fun onPipelineReconnecting(id: String, attempt: Int, reason: FailureReason) = Unit
                    override fun onRenderFps(fps: Double) = Unit
                    override fun onAllPipelinesEnded() = Unit
                })
            engine = capture
            var started = false
            // Production start runs on the service/main looper. In particular, initial resize
            // callbacks must survive that looper waiting for EGL-owner setup to finish.
            instrumentation.runOnMainSync { started = capture.start(initialWidth, initialHeight) }
            assertTrue("Independent capture setup failed", started)
            assertTrue("Engine does not own its VirtualDisplay", capture.ownsCapture)
            val deadline = SystemClock.elapsedRealtime() + 7_000
            var acquisitions = 0
            while (SystemClock.elapsedRealtime() < deadline && acquisitions < 3) {
                acquisitions = Probe.snapshot().firstOrNull { it.stage == Probe.Stage.CAPTURE_ACQUIRE }?.events ?: 0
                if (acquisitions < 3) SystemClock.sleep(20)
            }
            assertTrue("Independent projection never latched real frames; stages=" +
                Probe.snapshot().joinToString { "${it.stage}:${it.events}" } + " captureLifecycle=" + events.joinToString(";") +
                " fixtureLifecycle=" + ProjectionProbeActivity.eventSummary(), acquisitions >= 3)
            if (resize) {
                // Drive the ACTUAL production requester for this Android version.
                // On34+ a synthetic fallback size may correctly be superseded by
                // Android's authoritative content bounds (observed in47125133006).
                // No permission-token reuse, extra VD, or manufactured video.
                for ((w,h) in List(3) { listOf(360 to 640, 640 to 360, 540 to 960, 960 to 540) }.flatten()) {
                    events.clear()
                    val contentCallback = android.os.Build.VERSION.SDK_INT >= 34
                    if (contentCallback) scenario.onActivity { activity ->
                        activity.requestedOrientation = if (w > h)
                            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    } else capture.onDisplaySizeChanged(w,h)
                    val until = SystemClock.elapsedRealtime() + 7_000
                    val observed = java.util.ArrayDeque<String>()
                    var applied = false
                    var requesterObserved = !contentCallback
                    var acquiredAfter = false
                    while (SystemClock.elapsedRealtime() < until && !acquiredAfter) {
                        val event = events.poll(100, TimeUnit.MILLISECONDS) ?: continue
                        if (observed.size == 8) observed.removeFirst()
                        observed.addLast(event)
                        if (event.contains("requester=PROJECTION_CONTENT")) requesterObserved = true
                        val dimensions = Regex("source=(\\d+)x(\\d+)").find(event)
                        val actualWidth = dimensions?.groupValues?.get(1)?.toIntOrNull()
                        val actualHeight = dimensions?.groupValues?.get(2)?.toIntOrNull()
                        val correctSize = if (contentCallback) actualWidth != null && actualHeight != null &&
                            (actualWidth > actualHeight) == (w > h)
                        else actualWidth == w && actualHeight == h
                        if (event.contains("stage=resize_applied ") && correctSize) applied = true
                        if (applied && correctSize && event.contains("stage=first_frame_after_resize ")) acquiredAfter = true
                        assertTrue("Capture deadline or acquisition failure: $event",
                            !event.contains("stage=frame_deadline ") && !event.contains("stage=latch_failed "))
                    }
                    assertTrue("No applied ${w}x$h resize followed by real capture acquisition; applied=$applied running=${capture.isRunning}; events=" + observed.joinToString(";"), requesterObserved && applied && acquiredAfter)
                    assertTrue("Capture worker terminated during resize", capture.isRunning)
                }
            }
        } catch (error: Throwable) {
            primaryFailure = error
            throw error
        } finally {
            val cleanup = CleanupSteps()
            cleanup.attempt { engine?.releaseAsync()?.get(15, TimeUnit.SECONDS) }
            cleanup.attempt { projection?.stop() }
            cleanup.attempt { Probe.configure(false) }
            cleanup.attempt { context.stopService(Intent(context, ProjectionProbeService::class.java)) }
            cleanup.attempt { scenario.close() }
            try { cleanup.finish() } catch (error: Throwable) {
                if (primaryFailure == null) throw error
                primaryFailure.addSuppressed(error)
            }
        }
    }
}
