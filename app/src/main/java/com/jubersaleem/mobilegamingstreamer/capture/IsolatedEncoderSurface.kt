package com.jubersaleem.mobilegamingstreamer.capture

import android.opengl.*
import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** One bounded presentation worker per actual encoder. Parent composes immutable RGBA
 * slots; EGL fences transfer GPU ownership. Only this worker binds/swaps the codec
 * window. A blocked swap owns no parent EGL context and holds no mailbox monitor.
 * Native cleanup waits for the worker; it never destroys a still-current context.
 */
internal class IsolatedEncoderSurface(
    private val display: EGLDisplay, private val config: EGLConfig,
    private val parent: EGLContext, private val window: EGLSurface,
    private val width: Int, private val height: Int,
    private val onPresented: (Long) -> Unit, private val onFailure: () -> Unit,
    private val diagnosticLane: Int = 1,
    private val slotCount: Int = 2
) : RetireablePresenter {
    val mailbox = OutputFrameMailbox(slotCount)
    // Incremented only after a successful codec-window swap on the consumer.
    private val presented = java.util.concurrent.atomic.AtomicLong()
    fun presentedFrames(): Long = presented.get()
    private val textures = IntArray(slotCount)
    private val fbos = IntArray(slotCount)
    private val fences = arrayOfNulls<EGLSync>(slotCount)
    // Worker-confined; retain a failed destroy for teardown retry/quarantine.
    private var consumerFence: EGLSync? = null
    private val emptySyncAttribs = longArrayOf(EGL14.EGL_NONE.toLong())
    private val ready = CountDownLatch(1)
    private val producerRetired = CountDownLatch(1)
    @Volatile private var setupError: Throwable? = null
    private var producerClosed = false
    // An unproven producer completion must keep native resources quarantined.
    private var producerCompletionUnknown = false
    @Volatile private var cleanupSucceeded = false
    private val worker: Thread
    init {
        worker = Thread(::consume, "MGS-encoder-present").apply { isDaemon = true; start() }
        try {
            check(ready.await(2, TimeUnit.SECONDS) && setupError == null) { "Encoder EGL worker unavailable: ${setupError?.javaClass?.simpleName}" }
            GLES20.glGenFramebuffers(slotCount, fbos, 0)
            check(fbos.all { it != 0 } && GLES20.glGetError() == GLES20.GL_NO_ERROR)
            for (i in textures.indices) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbos[i])
                GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, textures[i], 0)
                check(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE)
            }
        } catch (error: Throwable) {
            retireProducer()
            // Startup only. Native completion retains the parent/capture lease even
            // if the outer startup deadline has already refused the session.
            awaitCompletion()
            throw error
        } finally { GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0) }
    }
    /** Called only on the producer owner. Never waits for a consumer or a free slot. */
    fun submit(ptsNs: Long, draw: () -> Boolean): Boolean =
        submit(ptsNs, null, draw)
    fun submit(ptsNs: Long, capturedAtNs: Long? = null, draw: () -> Boolean): Boolean {
        val lease = mailbox.acquire() ?: run {
            Probe.record(Probe.Stage.ENCODER_BACKPRESSURED, lane = diagnosticLane)
            return false
        }
        var published = false
        try {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbos[lease.slot])
            if (!draw()) return false
            val fence = EGL15.eglCreateSync(display, EGL15.EGL_SYNC_FENCE, emptySyncAttribs, 0)
            check(fence != EGL15.EGL_NO_SYNC) { "Encoder handoff fence unavailable" }
            fences[lease.slot] = fence
            GLES20.glFlush()
            val submittedNs = System.nanoTime()
            mailbox.publish(lease, ptsNs, submittedNs, capturedAtNs ?: submittedNs)
            published = true
            return true
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            if (!published) {
                // Draw may have enqueued writes even if it returned false or fence
                // creation/publication failed. This rare fallback executes only on
                // the producer owner; never hand the texture to teardown unproven.
                try {
                    GLES20.glFinish()
                    check(GLES20.glGetError() == GLES20.GL_NO_ERROR)
                    fences[lease.slot]?.let { check(EGL15.eglDestroySync(display, it)) }
                    fences[lease.slot] = null
                } catch (error: Throwable) {
                    producerCompletionUnknown = true
                    mailbox.close()
                    throw error
                } finally {
                    mailbox.abandon(lease)
                }
            }
        }
    }
    fun invalidate() = mailbox.invalidate()
    /** Parent FBO names are context-local; textures remain alive until consumer exit. */
    fun retireProducer() {
        if (producerClosed) return
        producerClosed = true
        mailbox.close()
        GLES20.glDeleteFramebuffers(slotCount, fbos, 0)
        // If producer completion could not be proven, do not let the worker
        // delete shared textures or let its parent EGL lease be released.
        if (!producerCompletionUnknown) producerRetired.countDown()
    }
    override fun awaitCompletion() {
        awaitWorkerExit(worker)
        check(cleanupSucceeded) { "Encoder EGL worker exited without proving native cleanup" }
    }
    private fun waitForFence(sync: EGLSync): Boolean = GpuCompletionWait.await({ timeout ->
        when (EGL15.eglClientWaitSync(display, sync, 0, timeout)) {
            EGL15.EGL_CONDITION_SATISFIED -> GpuCompletionWait.Result.SIGNALED
            EGL15.EGL_TIMEOUT_EXPIRED -> GpuCompletionWait.Result.TIMEOUT
            else -> GpuCompletionWait.Result.FAILED
        }
    }, System::nanoTime)

    private fun awaitConsumerGpu() {
        val at = Probe.start()
        val completion = EGL15.eglCreateSync(display, EGL15.EGL_SYNC_FENCE,
            emptySyncAttribs, 0)
        if (completion == EGL15.EGL_NO_SYNC) {
            // Conservative compatibility fallback, never early slot reuse.
            GLES20.glFinish()
            check(GLES20.glGetError() == GLES20.GL_NO_ERROR)
            Probe.record(Probe.Stage.GPU_FINISH_FALLBACK, at, lane = diagnosticLane)
            return
        }
        consumerFence = completion
        try {
            GLES20.glFlush()
            check(waitForFence(completion)) { "Consumer GPU completion unavailable; slot quarantined" }
        } finally {
            check(EGL15.eglDestroySync(display, completion)) { "Consumer fence destruction failed" }
            consumerFence = null
            Probe.record(Probe.Stage.GPU_COMPLETION_WAIT, at, lane = diagnosticLane)
        }
    }
    /** No timeout can prove a failed context has stopped touching shared objects.
     * Keep the worker (and the parent lease) alive rather than reporting cleanup. */
    private fun quarantineUnprovenCompletion(): Nothing {
        mailbox.close()
        try { onFailure() } catch (_: Throwable) { }
        val never = CountDownLatch(1)
        while (true) {
            try { never.await() } catch (_: InterruptedException) { /* remain quarantined */ }
        }
    }
    private fun consume() {
        Probe.resource(Probe.Resource.ENCODER_PRESENT_WORKER, 1)
        var context = EGL14.EGL_NO_CONTEXT
        // 1:1 blit of the already-sharpened producer slot into the codec window.
        // A second unsharp pass here would double halo overshoot and amplify
        // H.264 ringing/macroblocks on bright high-motion game effects.
        val program = OutputGlProgram(false, applyClarity = false)
        try {
            context = EGL14.eglCreateContext(display, config, parent, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            check(context != EGL14.EGL_NO_CONTEXT && EGL14.eglMakeCurrent(display, window, window, context))
            check(program.build())
            // Shared textures are created AND destroyed on this worker's context.
            // A failed context creation therefore cannot leak producer allocations.
            GLES20.glGenTextures(slotCount, textures, 0)
            check(textures.all { it != 0 } && GLES20.glGetError() == GLES20.GL_NO_ERROR)
            for (texture in textures) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            }
            check(GLES20.glGetError() == GLES20.GL_NO_ERROR)
            GLES20.glFinish() // startup allocation visibility, never the producer frame loop
            check(GLES20.glGetError() == GLES20.GL_NO_ERROR)
            ready.countDown()
            val identity = FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) }
            while (true) {
                val frame = mailbox.take() ?: break
                val takenAtNs = System.nanoTime()
                try {
                    val sync = checkNotNull(fences[frame.lease.slot])
                    // A stale frame has never been sampled by the consumer. Wait
                    // directly for its producer fence instead of submitting a GPU
                    // wait plus a second fence and flush to the consumer context.
                    if (mailbox.presentable(frame, takenAtNs)) {
                        val waitAt = Probe.start()
                        check(EGL15.eglWaitSync(display, sync, 0))
                        Probe.record(Probe.Stage.GPU_PRODUCER_WAIT, waitAt, lane = diagnosticLane)
                        program.draw(textures[frame.lease.slot], identity, 0f, 0f, 1f, 1f,
                            width, height, 0, 0, width, height)
                        awaitConsumerGpu() // fence completion, not an unscoped queue drain
                        // Resize/close or expiry can happen while the GPU fence
                        // is pending. Do not knowingly swap an invalidated frame.
                        // A swap already in flight cannot be revoked without
                        // blocking the producer owner on the codec window.
                        if (mailbox.presentable(frame, System.nanoTime())) {
                            check(EGLExt.eglPresentationTimeANDROID(display, window, frame.ptsNs))
                            val swapAt = Probe.start()
                            check(EGL14.eglSwapBuffers(display, window))
                            Probe.record(Probe.Stage.EGL_PRESENT, swapAt, lane = diagnosticLane, ptsNs = frame.ptsNs)
                            if (mailbox.recordPresented(frame)) {
                                presented.incrementAndGet()
                                onPresented(frame.ptsNs)
                            }
                        } else {
                            Probe.record(Probe.Stage.ENCODER_STALE, lane = diagnosticLane)
                        }
                    } else {
                        Probe.record(Probe.Stage.ENCODER_STALE, lane = diagnosticLane)
                        val waitAt = Probe.start()
                        check(waitForFence(sync)) { "Stale producer fence unavailable; slot quarantined" }
                        Probe.record(Probe.Stage.GPU_PRODUCER_WAIT, waitAt, lane = diagnosticLane)
                    }
                    check(EGL15.eglDestroySync(display, sync)) { "Producer fence destruction failed" }
                    fences[frame.lease.slot] = null
                } catch (error: Throwable) {
                    // Close BEFORE returning a lease: failed completion must never
                    // race a producer reacquiring a texture still in GPU use.
                    mailbox.close()
                    throw error
                } finally { mailbox.complete(frame) }
            }
        } catch (error: Throwable) {
            setupError = error
            mailbox.close()
            onFailure()
        } finally {
            ready.countDown()
            // Failure can race a producer draw. Only the producer owner retires its
            // FBOs and acknowledges it will never submit into these textures again.
            var interrupted = false
            // An interrupt is not evidence that the producer stopped using its
            // textures. Never let it skip the retirement barrier or cleanup.
            while (true) {
                try { producerRetired.await(); break }
                catch (_: InterruptedException) { interrupted = true }
            }
            try {
                // Wait for producer GPU work before deleting shared textures.
                for (sync in fences) {
                    if (sync != null) {
                        if (EGL15.eglClientWaitSync(display, sync, 0, EGL15.EGL_FOREVER) != EGL15.EGL_CONDITION_SATISFIED) {
                            quarantineUnprovenCompletion()
                        }
                        if (!EGL15.eglDestroySync(display, sync)) quarantineUnprovenCompletion()
                    }
                }
                consumerFence?.let {
                    if (!EGL15.eglDestroySync(display, it)) quarantineUnprovenCompletion()
                    consumerFence = null
                }
                if (context != EGL14.EGL_NO_CONTEXT) {
                    GLES20.glFinish() // teardown only; must prove completion
                    if (GLES20.glGetError() != GLES20.GL_NO_ERROR) quarantineUnprovenCompletion()
                    program.release()
                    GLES20.glDeleteTextures(slotCount, textures, 0)
                    check(GLES20.glGetError() == GLES20.GL_NO_ERROR)
                    check(EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT))
                }
                check(EGL14.eglDestroySurface(display, window))
                if (context != EGL14.EGL_NO_CONTEXT) check(EGL14.eglDestroyContext(display, context))
                cleanupSucceeded = true
            } catch (_: Throwable) {
                // An exception is not proof that a GL operation completed.
                quarantineUnprovenCompletion()
            } finally {
                if (interrupted) Thread.currentThread().interrupt()
            }
            Probe.resource(Probe.Resource.ENCODER_PRESENT_WORKER, -1)
        }
    }
}
