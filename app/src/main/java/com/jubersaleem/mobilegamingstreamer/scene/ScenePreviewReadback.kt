package com.jubersaleem.mobilegamingstreamer.scene

import android.graphics.Bitmap
import android.opengl.GLES20
import android.os.SystemClock
import java.nio.ByteBuffer

/** GL-thread-only, subscriber-gated 320px/4Hz readback; never reads full encoder frames. */
internal class ScenePreviewReadback {
    private val owner = Any()
    private var claimed = false
    private var texture = 0
    private var framebuffer = 0
    private var width = 0
    private var height = 0
    private var bytes: ByteBuffer? = null
    private var lastAt = 0L
    private var disabled = false

    fun capture(sourceWidth: Int, sourceHeight: Int, draw: (Int, Int) -> Unit) {
        if (disabled || sourceWidth <= 0 || sourceHeight <= 0 || !SceneCapturePreview.wantsFrames()) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastAt < 250L) return
        lastAt = now
        if (!claimed) { SceneCapturePreview.begin(owner); claimed = true }
        val oldFbo = IntArray(1); val viewport = IntArray(4)
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, oldFbo, 0)
        GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, viewport, 0)
        val blending = GLES20.glIsEnabled(GLES20.GL_BLEND)
        val scissoring = GLES20.glIsEnabled(GLES20.GL_SCISSOR_TEST)
        try {
            GLES20.glDisable(GLES20.GL_BLEND)
            GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
            val scale = minOf(1.0, 320.0 / maxOf(sourceWidth, sourceHeight))
            val w = maxOf(2, (sourceWidth * scale).toInt())
            val h = maxOf(2, (sourceHeight * scale).toInt())
            if (w != width || h != height || framebuffer == 0) {
                deleteBuffers()
                val ids = IntArray(1)
                GLES20.glGenTextures(1, ids, 0); texture = ids[0]
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
                GLES20.glGenFramebuffers(1, ids, 0); framebuffer = ids[0]
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer)
                GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, texture, 0)
                check(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE)
                width = w; height = h; bytes = ByteBuffer.allocateDirect(w * h * 4)
            }
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer)
            GLES20.glViewport(0, 0, width, height)
            draw(width, height)
            val buffer = requireNotNull(bytes); buffer.clear()
            GLES20.glReadPixels(0, 0, width, height, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer)
            check(GLES20.glGetError() == GLES20.GL_NO_ERROR)
            buffer.rewind()
            val pixels = IntArray(width * height)
            for (y in 0 until height) for (x in 0 until width) {
                val r = buffer.get().toInt() and 255; val g = buffer.get().toInt() and 255
                val b = buffer.get().toInt() and 255; val a = buffer.get().toInt() and 255
                pixels[(height - 1 - y) * width + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            SceneCapturePreview.publish(owner, Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888), sourceWidth, sourceHeight)
        } catch (_: RuntimeException) {
            // Preview failure is isolated from broadcast/recovery. Do not retry a broken GL path every frame.
            disabled = true
            SceneCapturePreview.end(owner)
        } catch (_: OutOfMemoryError) {
            disabled = true
            SceneCapturePreview.end(owner)
        } finally {
            if (blending) GLES20.glEnable(GLES20.GL_BLEND) else GLES20.glDisable(GLES20.GL_BLEND)
            if (scissoring) GLES20.glEnable(GLES20.GL_SCISSOR_TEST) else GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, oldFbo[0])
            GLES20.glViewport(viewport[0], viewport[1], viewport[2], viewport[3])
        }
    }

    private fun deleteBuffers() {
        if (framebuffer != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(framebuffer), 0)
        if (texture != 0) GLES20.glDeleteTextures(1, intArrayOf(texture), 0)
        framebuffer = 0; texture = 0; bytes = null; width = 0; height = 0
    }
    fun release() { SceneCapturePreview.end(owner); deleteBuffers(); claimed = false }
}
