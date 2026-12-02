package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.sceneengine.VideoPipelineProbe as Probe

import android.graphics.Bitmap
import android.graphics.Canvas
import android.opengl.GLES20
import android.opengl.GLUtils
import com.arcstream.studio.ui.model.SceneState
import com.jubersaleem.mobilegamingstreamer.sceneengine.ProgrammeRenderer

/** EGL-owner confined. Each output retains its own bitmap, Canvas and texture storage.
 * The reference compositor is preserved; this is not a zero-copy GPU compositor.
 */
internal class DestinationSceneGlRenderer {
    private val program = OutputGlProgram(externalTexture = false)
    private class Target(val bitmap: Bitmap, val texture: Int) {
        val canvas = Canvas(bitmap)
        val compositor = ProgrammeRenderer()
        var allocated = false
        var lastScene: SceneState? = null
        var lastScreenSequence = Long.MIN_VALUE
    }
    private val targets = mutableMapOf<String, Target>()
    private val bitmapTransform = floatArrayOf(
        1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f)

    fun build(): Boolean = program.build()

    private fun target(id: String, width: Int, height: Int): Target {
        targets[id]?.let {
            if (it.bitmap.width == width && it.bitmap.height == height) return it
            dispose(it)
            targets.remove(id)
        }
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        check(ids[0] != 0) { "Destination texture unavailable" }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, ids[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        val bitmap = try { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) }
        catch (error: Throwable) { GLES20.glDeleteTextures(1, ids, 0); throw error }
        return Target(bitmap, ids[0]).also { targets[id] = it }
    }

    fun draw(id: String, width: Int, height: Int, scene: SceneState, transition: com.arcstream.studio.ui.model.TransitionFrame? = null, diagnosticLane: Int = 1) {
        val target = target(id, width, height)
        val frame = com.arcstream.studio.capture.ScreenCaptureRegistry.frame.value
        val fresh = frame != null && android.os.SystemClock.elapsedRealtime() - frame.capturedAtMillis <=
            com.arcstream.studio.capture.ScreenCaptureRegistry.STALE_AFTER_MS
        val sequence = if (fresh) frame!!.sequence else -1L
        // Only cache sources whose pixels are fully determined by scene data
        // and screen sequence. Async images/cameras/video/widgets must redraw.
        val cacheable = transition == null &&
            scene.background.mode != com.arcstream.studio.ui.model.BackgroundMode.IMAGE &&
            scene.sources.all { !it.visible || it.kind == com.arcstream.studio.ui.model.SceneSourceKind.SCREEN ||
                it.kind == com.arcstream.studio.ui.model.SceneSourceKind.TEXT }
        val changed = !target.allocated || !cacheable || target.lastScene != scene ||
            target.lastScreenSequence != sequence
        if (changed) {
            val drawAt = Probe.start()
            target.compositor.draw(target.canvas, width, height, scene, transition)
            Probe.record(Probe.Stage.SCENE_DRAW, drawAt, lane = diagnosticLane,
                ageNs = frame?.let { (android.os.SystemClock.elapsedRealtime() - it.capturedAtMillis).coerceAtLeast(0) * 1_000_000 } ?: -1)
            val uploadAt = Probe.start()
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, target.texture)
            if (!target.allocated) {
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, target.bitmap, 0)
                target.allocated = true
            } else {
                GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, target.bitmap)
            }
            Probe.record(Probe.Stage.TEXTURE_UPLOAD, uploadAt, lane = diagnosticLane)
            target.lastScene = if (cacheable) scene else null
            target.lastScreenSequence = sequence
        }
        program.draw(target.texture, bitmapTransform, 0f, 0f, 1f, 1f,
            width, height, 0, 0, width, height)
        check(GLES20.glGetError() == GLES20.GL_NO_ERROR) { "Destination scene texture upload failed" }
    }

    fun releaseOutput(id: String) { targets.remove(id)?.let(::dispose) }

    private fun dispose(target: Target) {
        target.compositor.release()
        target.bitmap.recycle()
        GLES20.glDeleteTextures(1, intArrayOf(target.texture), 0)
    }

    fun release() {
        targets.values.forEach(::dispose)
        targets.clear()
        program.release()
    }
}
