package com.jubersaleem.mobilegamingstreamer.capture

import android.graphics.Bitmap
import android.graphics.Canvas
import android.opengl.GLES20
import android.opengl.GLUtils
import com.arcstream.studio.ui.model.SceneState
import com.jubersaleem.mobilegamingstreamer.sceneengine.ProgrammeRenderer

/** EGL-owner confined. One shared capture, but a distinct composition at each encoder's exact size.
 * This preserves the reference bitmap compositor; it is not advertised as zero-copy rendering.
 */
internal class DestinationSceneGlRenderer {
    private val program = OutputGlProgram(externalTexture = false)
    private val compositor = ProgrammeRenderer()
    private val buffers = mutableMapOf<String, Bitmap>()
    private var texture = 0
    private val bitmapTransform = floatArrayOf(
        1f, 0f, 0f, 0f, 0f, -1f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f, 1f, 0f, 1f)

    fun build(): Boolean {
        if (!program.build()) return false
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        texture = ids[0]
        if (texture == 0) return false
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return true
    }

    fun draw(id: String, width: Int, height: Int, scene: SceneState, transition: com.arcstream.studio.ui.model.TransitionFrame? = null) {
        val previous = buffers[id]
        val bitmap = if (previous != null && previous.width == width && previous.height == height) previous
        else Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            previous?.recycle(); buffers[id] = it
        }
        compositor.draw(Canvas(bitmap), width, height, scene, transition)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        program.draw(texture, bitmapTransform, 0f, 0f, 1f, 1f,
            width, height, 0, 0, width, height)
        check(GLES20.glGetError() == GLES20.GL_NO_ERROR) { "Destination scene texture upload failed" }
    }

    fun release() {
        compositor.release()
        buffers.values.forEach { it.recycle() }; buffers.clear()
        if (texture != 0) GLES20.glDeleteTextures(1, intArrayOf(texture), 0)
        texture = 0
        program.release()
    }
}
