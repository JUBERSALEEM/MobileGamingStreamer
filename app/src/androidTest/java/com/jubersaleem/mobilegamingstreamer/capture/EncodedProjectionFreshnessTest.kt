package com.jubersaleem.mobilegamingstreamer.capture

import android.content.Intent
import android.graphics.Color
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.opengl.*
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Surface
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.arcstream.studio.ui.model.*
import com.jubersaleem.mobilegamingstreamer.scene.ProjectionProbeActivity
import com.jubersaleem.mobilegamingstreamer.scene.ProjectionProbeService
import com.jubersaleem.mobilegamingstreamer.scene.ProjectionConsentProbe
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Real consent/projection -> OES -> production Scene renderer + fenced handoff ->
 * two actual AVC codecs -> actual decoders -> decoded luma change and monotonic PTS.
 * Synthetic colors only, no user pixels, no RTMP/receiver/physical FPS claim.
 * Software codecs are intentionally permitted for deterministic emulator coverage.
 */
@RunWith(AndroidJUnit4::class)
class EncodedProjectionFreshnessTest {
    private class Endpoint(val width: Int, val height: Int) {
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var decoder: MediaCodec? = null
        var input: Surface? = null
        var presenter: IsolatedEncoderSurface? = null
        var lastDecodedPts = -1L
        var matched = false
        private val info = MediaCodec.BufferInfo()
        val encodedOutput = EncoderOutputCounter()
        fun start() {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 300_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, 10)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            }
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            input = encoder.createInputSurface(); encoder.start()
        }
        fun drain(green: Boolean, phasePts: Long) {
            while (true) {
                val index = encoder.dequeueOutputBuffer(info, 0)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val format = encoder.outputFormat
                    assertEquals(width, format.getInteger(MediaFormat.KEY_WIDTH))
                    assertEquals(height, format.getInteger(MediaFormat.KEY_HEIGHT))
                    format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                    decoder = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).also {
                        it.configure(format, null, null, 0); it.start()
                    }
                } else if (index >= 0) {
                    try {
                        if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                            encodedOutput.record(info.size)
                            val decode = checkNotNull(decoder)
                            val slot = decode.dequeueInputBuffer(1_000_000)
                            check(slot >= 0) { "Decoder input backpressure" }
                            val bytes = checkNotNull(encoder.getOutputBuffer(index)).duplicate()
                            bytes.position(info.offset); bytes.limit(info.offset + info.size)
                            checkNotNull(decode.getInputBuffer(slot)).apply { clear(); put(bytes) }
                            decode.queueInputBuffer(slot, 0, info.size, info.presentationTimeUs, 0)
                        }
                    } finally { encoder.releaseOutputBuffer(index, false) }
                } else break
            }
            val decode = decoder ?: return
            val output = MediaCodec.BufferInfo()
            while (true) {
                val index = decode.dequeueOutputBuffer(output, 0)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue
                if (index < 0) break
                try {
                    if (output.size > 0) {
                        assertTrue("Decoded PTS not monotonic", output.presentationTimeUs > lastDecodedPts)
                        lastDecodedPts = output.presentationTimeUs
                        val image = checkNotNull(decode.getOutputImage(index)) { "Decoded pixels unavailable" }
                        try {
                            val plane = image.planes[0]
                            val crop = image.cropRect
                            val x = crop.left + crop.width() / 2; val y = crop.top + crop.height() / 2
                            val luma = plane.buffer.get(y * plane.rowStride + x * plane.pixelStride).toInt() and 255
                            if (output.presentationTimeUs >= phasePts &&
                                (if (green) luma in 115..190 else luma in 50..110)) matched = true
                        } finally { image.close() }
                    }
                } finally { decode.releaseOutputBuffer(index, false) }
            }
        }
        fun release() {
            val steps = CleanupSteps()
            steps.attempt { presenter?.retireProducer() }
            // Stop codec to release a window swap, then join before EGL parent retirement.
            steps.attempt { encoder.stop() }; steps.attempt { encoder.release() }
            steps.attempt { presenter?.awaitCompletion() }
            decoder?.let { codec -> steps.attempt { codec.stop() }; steps.attempt { codec.release() } }
            steps.attempt { input?.release() }
            steps.finish()
        }
    }
    @Test fun changingProjectionPixelsSurviveOrientationAndTwoEncodedCanvases() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        ProjectionProbeActivity.clearEvents()
        ProjectionProbeActivity.grant = null
        ProjectionProbeActivity.probeColor = Color.RED
        ProjectionProbeActivity.serviceReady = CountDownLatch(1)
        val scenario = ActivityScenario.launch<ProjectionProbeActivity>(Intent(context, ProjectionProbeActivity::class.java).putExtra("landscape", true))
        val events = HandlerThread("encoded-projection-events").apply { start() }
        var projection: MediaProjection? = null
        var vd: android.hardware.display.VirtualDisplay? = null
        var source: SurfaceTexture? = null; var sourceSurface: Surface? = null
        var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        var parent: EGLContext = EGL14.EGL_NO_CONTEXT
        var scratch: EGLSurface = EGL14.EGL_NO_SURFACE
        val endpoints = ArrayList<Endpoint>()
        val error = AtomicReference<String?>()
        val sizes = CaptureSizeMailbox()
        val arrival = AtomicBoolean(false)
        val arrivalLock = Any()
        val consumerFence = CaptureConsumerFence<SurfaceTexture>()
        val renderer = DirectSceneGlRenderer()
        var primaryFailure: Throwable? = null
        try {
            ProjectionConsentProbe.approve(UiDevice.getInstance(instrumentation))
            assertTrue(ProjectionProbeActivity.serviceReady.await(10, TimeUnit.SECONDS))
            val grant = checkNotNull(ProjectionProbeActivity.grant)
            projection = context.getSystemService(MediaProjectionManager::class.java).getMediaProjection(grant.first, grant.second)
            projection!!.registerCallback(object : MediaProjection.Callback() {
                override fun onCapturedContentResize(width: Int, height: Int) {
                    sizes.offer(width, height, CaptureSizeMailbox.Requester.PROJECTION_CONTENT)
                }
            }, Handler(events.looper))
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2); assertTrue(EGL14.eglInitialize(display, version, 0, version, 1))
            val configs = arrayOfNulls<EGLConfig>(1); val count = IntArray(1)
            assertTrue(EGL14.eglChooseConfig(display, intArrayOf(EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8, 0x3142, 1, EGL14.EGL_NONE), 0, configs, 0, 1, count, 0))
            val config = checkNotNull(configs[0])
            parent = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            scratch = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 16, EGL14.EGL_HEIGHT, 16, EGL14.EGL_NONE), 0)
            assertTrue(EGL14.eglMakeCurrent(display, scratch, scratch, parent))
            assertTrue(renderer.build())
            val names = IntArray(1); GLES20.glGenTextures(1, names, 0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, names[0])
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            fun installConsumer(width: Int, height: Int): SurfaceTexture {
                val next = SurfaceTexture(names[0])
                next.setDefaultBufferSize(width, height)
                next.setOnFrameAvailableListener({
                    synchronized(arrivalLock) {
                        if (consumerFence.accepts(next)) arrival.set(true)
                    }
                }, Handler(events.looper))
                synchronized(arrivalLock) { consumerFence.replace(next) }
                source = next
                sourceSurface = Surface(next)
                return next
            }
            var texture = installConsumer(640, 360)
            vd = projection!!.createVirtualDisplay("Synthetic-encoded-projection", 640, 360,
                context.resources.displayMetrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, sourceSurface, null, null)
            assertNotNull(vd)
            for ((w, h) in listOf(160 to 96, 96 to 160)) {
                val endpoint = Endpoint(w, h); endpoints.add(endpoint); endpoint.start()
                val window = EGL14.eglCreateWindowSurface(display, config, endpoint.input, intArrayOf(EGL14.EGL_NONE), 0)
                endpoint.presenter = IsolatedEncoderSurface(display, config, parent, window, w, h, {}, { error.set("Encoder presentation failed") })
            }
            val scene = SceneState("encoded-fixture", "Synthetic", sources = listOf(SceneLayer("screen", "Screen", SceneSourceKind.SCREEN, 0f, 0f, 1f, 1f)))
            val matrix = FloatArray(16)
            val asi = AsiCoordinator()
            val evidence = EncoderOutputEvidence()
            var postCommandWindow: EncoderOutputEvidence.Window? = null
            val epoch = System.nanoTime(); var pts = 0L
            var sw = 640; var sh = 360
            for ((phase, color) in listOf(Color.RED, Color.GREEN, Color.RED).withIndex()) {
                endpoints.forEach { it.matched = false }
                if (phase == 1) {
                    val at = SystemClock.elapsedRealtime()
                    val result = AsiManualBitrateActuation.apply(at, asi, listOf(
                        AsiManualBitrateActuation.Group(AsiCoordinator.ManualBitrateRequest(
                            "codec", 200_000, 300_000, false), listOf("codec"))),
                        clock = { SystemClock.elapsedRealtime() }) { _, target ->
                        endpoints.first().encoder.setParameters(android.os.Bundle().apply {
                            putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, target)
                        })
                        true
                    }
                    assertEquals(200_000, result.submittedGroups["codec"])
                    // Baseline is after the setter returns; this does not infer rate-control efficacy.
                    evidence.sample(SystemClock.elapsedRealtime() + 1, endpoints.first().encodedOutput.snapshot())
                }
                ProjectionProbeActivity.probeColor = color
                if (phase > 0) scenario.onActivity { it.requestedOrientation = if (phase == 1)
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
                var phasePts = (System.nanoTime() - epoch) / 1000
                var transitionCount = 0
                var expectedSizeApplied = phase == 0
                val deadline = SystemClock.elapsedRealtime() + 20_000
                var next = 0L
                while ((endpoints.any { !it.matched } || !expectedSizeApplied || phase == 1 && postCommandWindow == null) && SystemClock.elapsedRealtime() < deadline) {
                    assertNull(error.get())
                    sizes.take()?.let { size ->
                        if (size.width != sw || size.height != sh) {
                            // Mirror the production handoff: one projection/display,
                            // a new BufferQueue, and no old callback may prove freshness.
                            endpoints.forEach { it.presenter!!.invalidate() }
                            vd!!.setSurface(null)
                            synchronized(arrivalLock) { consumerFence.replace(null); arrival.set(false) }
                            texture.setOnFrameAvailableListener(null)
                            sourceSurface?.release(); sourceSurface = null
                            texture.release(); source = null
                            texture = installConsumer(size.width, size.height)
                            vd!!.resize(size.width, size.height, context.resources.displayMetrics.densityDpi)
                            sw = size.width; sh = size.height
                            vd!!.setSurface(checkNotNull(sourceSurface))
                            transitionCount++
                            // Discard earlier decoded matches: only an encoded
                            // frame submitted after this handoff can pass.
                            phasePts = (System.nanoTime() - epoch) / 1000
                            endpoints.forEach { it.matched = false }
                        }
                        if (phase > 0 && transitionCount > 0 && ((sw > sh) == (phase == 2))) expectedSizeApplied = true
                    }
                    val now = System.nanoTime()
                    if (synchronized(arrivalLock) { arrival.getAndSet(false) }) {
                        texture.updateTexImage(); texture.getTransformMatrix(matrix)
                        if (now >= next) {
                            pts = maxOf(pts + 1, now - epoch); next = now + 100_000_000
                            for ((i, endpoint) in endpoints.withIndex()) endpoint.presenter!!.submit(pts) {
                                renderer.draw("encoded-$i", endpoint.width, endpoint.height, scene, null, names[0], matrix, sw, sh)
                            }
                        }
                    }
                    endpoints.forEach { it.drain(color == Color.GREEN, phasePts) }
                    if (phase == 1 && postCommandWindow == null) {
                        val window = evidence.sample(SystemClock.elapsedRealtime(), endpoints.first().encodedOutput.snapshot())
                        if (window != null && window.frames > 0 && window.bytes > 0) {
                            postCommandWindow = window
                            asi.observeEncodedOutput("codec", window)
                        }
                    }
                    SystemClock.sleep(5) // test drain cadence, not production scheduling
                }
                assertTrue("Fresh phase $phase never decoded on both output canvases after expected resize; " +
                    "size=${sw}x$sh transitions=$transitionCount expectedSizeApplied=$expectedSizeApplied " +
                    "matched=${endpoints.map { it.matched }} probeEvents=${ProjectionProbeActivity.eventSummary()}",
                    expectedSizeApplied && endpoints.all { it.matched })
                if (phase == 1) {
                    assertNotNull("No compressed codec output observed after bitrate setter", postCommandWindow)
                    val result = asi.snapshot().manualBitrates.getValue("codec")
                    assertNotNull("Full post-command window not attached", asi.snapshot().executedBitrates.getValue("codec").output)
                    assertEquals("SETTER_RETURNED_UNVERIFIED", result.result)
                }
            }
        } catch (failure: Throwable) {
            primaryFailure = failure
            throw failure
        } finally {
            vd?.release()
            synchronized(arrivalLock) { consumerFence.replace(null); arrival.set(false) }
            val cleanup = CleanupSteps()
            endpoints.asReversed().forEach { endpoint -> cleanup.attempt { endpoint.release() } }
            cleanup.attempt {
                val probe = com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe
                assertEquals("Presentation workers leaked after encoded fixture", 0,
                    probe.resourceCounts().getValue(com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe.Resource.ENCODER_PRESENT_WORKER))
            }
            cleanup.attempt { renderer.release() }
            cleanup.attempt { sourceSurface?.release(); source?.release() }
            if (display != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(display, scratch); EGL14.eglDestroyContext(display, parent); EGL14.eglTerminate(display)
            }
            cleanup.attempt { projection?.stop() }
            events.quitSafely(); events.join()
            ProjectionProbeActivity.probeColor = null
            cleanup.attempt { context.stopService(Intent(context, ProjectionProbeService::class.java)); scenario.close() }
            try { cleanup.finish() } catch (failure: Throwable) {
                if (primaryFailure == null) throw failure else primaryFailure.addSuppressed(failure)
            }
        }
    }
}
