package com.jubersaleem.mobilegamingstreamer.capture

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.arcstream.studio.ui.model.SceneState
import com.jubersaleem.mobilegamingstreamer.sceneengine.ProgrammeRenderer
import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe

/** EGL-owner confined. Keep the reference Scene rules, not its full-output CPU bitmap.
 * HWUI composes into a GPU BufferQueue; the encoder samples the resulting OES texture.
 * One pending frame per destination; no explicit callback wait. Surface/HWUI and
 * texture latch calls may still block on GPU/BufferQueue work; measure them separately.
 */
internal class DestinationSceneGlRenderer {
    private val program = OutputGlProgram()
    private var callbackThread: HandlerThread? = null
    private var callbackHandler: Handler? = null
    private class Target(val texture: Int, val consumer: SurfaceTexture, val surface: Surface,
        val width: Int, val height: Int) {
        val compositor = ProgrammeRenderer()
        val gate = SceneBufferGate<ProgrammeRenderer.FrameKey>()
        val matrix = FloatArray(16)
        var lastSampledKey: ProgrammeRenderer.FrameKey? = null
        var released = false
    }
    private val targets = mutableMapOf<String, Target>()

    fun build(): Boolean {
        if (!program.build()) return false
        try {
            val thread = HandlerThread("MGS-scene-buffer-events").also { it.start() }
            callbackThread = thread
            callbackHandler = Handler(thread.looper)
            return true
        } catch (error: Throwable) { release(); throw error }
    }

    private fun target(id: String, width: Int, height: Int, diagnosticLane: Int): Target {
        targets[id]?.let {
            if (it.width == width && it.height == height) return it
            targets.remove(id)
            dispose(it)
        }
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        check(ids[0] != 0) { "Destination texture unavailable" }
        var consumer: SurfaceTexture? = null
        var surface: Surface? = null
        try {
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, ids[0])
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            consumer = SurfaceTexture(ids[0]).apply { setDefaultBufferSize(width, height) }
            surface = Surface(consumer)
            val target = Target(ids[0], consumer, surface, width, height)
            consumer.setOnFrameAvailableListener({
                target.gate.signal()
                Probe.record(Probe.Stage.SCENE_BUFFER_READY, lane = diagnosticLane)
            }, checkNotNull(callbackHandler))
            targets[id] = target
            return target
        } catch (error: Throwable) {
            surface?.release(); consumer?.release()
            GLES20.glDeleteTextures(1, ids, 0)
            throw error
        }
    }

    fun hasPendingFrame(id: String): Boolean = targets[id]?.gate?.pending != null

    /** False means no completed Scene frame yet: never present uninitialized pixels. */
    fun draw(id: String, width: Int, height: Int, scene: SceneState,
        transition: com.arcstream.studio.ui.model.TransitionFrame? = null, diagnosticLane: Int = 1): Boolean {
        val target = target(id, width, height, diagnosticLane)
        if (target.gate.ready()) {
            val latchAt = Probe.start()
            target.consumer.updateTexImage()
            target.consumer.getTransformMatrix(target.matrix)
            target.gate.latched()
            Probe.record(Probe.Stage.SCENE_LATCH, latchAt, lane = diagnosticLane)
        }
        check(!target.gate.timedOut(System.nanoTime())) {
            "Scene producer stopped delivering buffers"
        }
        // Do not submit a second frame until the consumer latched the first.
        // GPU/HWUI overload retains the last complete picture, not an ever-growing queue.
        if (target.gate.pending == null) {
            val prepared = target.compositor.prepare(width, height, scene, transition, diagnosticLane)
            val changed = !target.gate.hasFrame || target.gate.last != prepared.key ||
                prepared.key.plans.any { it.background.mode == com.arcstream.studio.ui.model.BackgroundMode.BLUR }
            if (changed) {
                val drawAt = Probe.start()
                val acquireAt = Probe.start()
                val canvas = target.surface.lockHardwareCanvas()
                Probe.record(Probe.Stage.SURFACE_ACQUIRE, acquireAt, lane = diagnosticLane)
                try {
                    val recordAt = Probe.start()
                    check(canvas.isHardwareAccelerated) { "Scene surface did not provide a hardware Canvas" }
                    target.compositor.drawPrepared(canvas, prepared)
                    Probe.record(Probe.Stage.SURFACE_RECORD, recordAt, lane = diagnosticLane)
                } finally {
                    val postAt = Probe.start()
                    target.surface.unlockCanvasAndPost(canvas)
                    Probe.record(Probe.Stage.SURFACE_POST, postAt, lane = diagnosticLane)
                }
                target.gate.submit(prepared.key, System.nanoTime())
                Probe.record(Probe.Stage.SCENE_DRAW, drawAt, lane = diagnosticLane,
                    ageNs = prepared.screenCapturedAtMs?.let {
                        (android.os.SystemClock.elapsedRealtime() - it).coerceAtLeast(0) * 1_000_000
                    } ?: -1)
            }
        }
        if (!target.gate.hasFrame) return false
        val sampleAt = Probe.start()
        program.draw(target.texture, target.matrix, 0f, 0f, 1f, 1f,
            width, height, 0, 0, width, height)
        check(GLES20.glGetError() == GLES20.GL_NO_ERROR) { "Destination scene GPU sampling failed" }
        Probe.record(Probe.Stage.SCENE_SAMPLE, sampleAt, lane = diagnosticLane)
        // Classify content rather than pretending every successful swap is a new picture.
        // This is the key actually latched, not the newer frame just posted to HWUI.
        val sampledKey = target.gate.last
        val fresh = sampledKey != target.lastSampledKey
        target.lastSampledKey = sampledKey
        Probe.record(if (fresh) Probe.Stage.SCENE_SAMPLE_FRESH else Probe.Stage.SCENE_SAMPLE_REPEAT,
            lane = diagnosticLane)
        return true
    }

    fun releaseOutput(id: String) { targets.remove(id)?.let(::dispose) }

    private fun dispose(target: Target) {
        if (target.released) return
        target.released = true
        target.gate.close()
        target.consumer.setOnFrameAvailableListener(null)
        target.surface.release()
        target.consumer.release()
        target.compositor.release()
        GLES20.glDeleteTextures(1, intArrayOf(target.texture), 0)
    }

    fun release() {
        targets.values.forEach(::dispose)
        targets.clear()
        callbackHandler?.removeCallbacksAndMessages(null)
        callbackHandler = null
        callbackThread?.quitSafely()
        callbackThread?.let { if (it !== Thread.currentThread()) it.join(2_000L) }
        callbackThread = null
        program.release()
    }
}
