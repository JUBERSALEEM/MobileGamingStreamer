package com.jubersaleem.mobilegamingstreamer.capture

import android.opengl.GLES11Ext
import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Phase 2 (Android layer): the GL program that draws ONE shared camera
 * texture into ONE encoder surface with THAT output's own transform.
 *
 * This is deliberately tiny and stateless-per-instance. All of the
 * geometry decisions live in [OutputTransform] (pure, tested); this class
 * only turns a resolved [OutputTransform.Placement] into a texture
 * matrix and a viewport, which is the mechanical part.
 *
 * Why a texture matrix and not a vertex rewrite: the crop of the shared
 * frame is expressed as UV coordinates into the same texture. That means
 * one captured frame can be sampled twice with different crops without
 * copying it — no readback, no second capture, no bitmap.
 */
internal class OutputGlProgram(
    private val externalTexture: Boolean = true,
    /** True for the compositor draw; false for the encoder-surface 1:1 blit
     * so the single clarity pass is never applied twice. */
    private val applyClarity: Boolean = true
) {

    private var program = 0
    private var aPosition = 0
    private var aTexCoord = 0
    private var uSTMatrix = 0
    private var uTexel = 0
    private var uClarity = 0

    private val quad = floatBufferOf(
        -1f, -1f,
        1f, -1f,
        -1f, 1f,
        1f, 1f
    )
    private val texCoords = floatBufferOf(
        0f, 0f,
        1f, 0f,
        0f, 1f,
        1f, 1f
    )
    private val stMatrix = FloatArray(16)

    private val vertexShader = """
        attribute vec4 aPosition;
        attribute vec4 aTextureCoord;
        uniform mat4 uSTMatrix;
        varying vec2 vTextureCoord;
        void main() {
            gl_Position = aPosition;
            vTextureCoord = (uSTMatrix * aTextureCoord).xy;
        }
    """.trimIndent()

    private val fragmentShader = """
        #extension GL_OES_EGL_image_external : require
        #ifdef GL_FRAGMENT_PRECISION_HIGH
        precision highp float;
        #else
        precision mediump float;
        #endif
        varying vec2 vTextureCoord;
        uniform samplerExternalOES sTexture;
        uniform vec2 uTexel;
        uniform float uClarity;
        void main() {
            vec4 c = texture2D(sTexture, vTextureCoord);
            if (uClarity > 0.0) {
                vec3 w = vec3(0.2126, 0.7152, 0.0722);
                float l0 = dot(c.rgb, w);
                float l1 = dot(texture2D(sTexture, vTextureCoord + vec2(uTexel.x, 0.0)).rgb, w);
                float l2 = dot(texture2D(sTexture, vTextureCoord - vec2(uTexel.x, 0.0)).rgb, w);
                float l3 = dot(texture2D(sTexture, vTextureCoord + vec2(0.0, uTexel.y)).rgb, w);
                float l4 = dot(texture2D(sTexture, vTextureCoord - vec2(0.0, uTexel.y)).rgb, w);
                float raw = (l0 - (l1 + l2 + l3 + l4) * 0.25) * uClarity;
                float delta = raw / (1.0 + abs(raw) / 0.06);
                c.rgb = clamp(c.rgb + delta, 0.0, 1.0);
            }
            gl_FragColor = c;
        }
    """.trimIndent()

    fun build(): Boolean {
        val vs = compile(GLES20.GL_VERTEX_SHADER, vertexShader)
        val source = if (externalTexture) fragmentShader else fragmentShader
            .replace("#extension GL_OES_EGL_image_external : require", "")
            .replace("samplerExternalOES", "sampler2D")
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, source)
        if (vs == 0 || fs == 0) return false
        program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (status[0] != GLES20.GL_TRUE) {
            GLES20.glDeleteProgram(program)
            program = 0
            return false
        }
        aPosition = GLES20.glGetAttribLocation(program, "aPosition")
        aTexCoord = GLES20.glGetAttribLocation(program, "aTextureCoord")
        uSTMatrix = GLES20.glGetUniformLocation(program, "uSTMatrix")
        uTexel = GLES20.glGetUniformLocation(program, "uTexel")
        uClarity = GLES20.glGetUniformLocation(program, "uClarity")
        return true
    }

    /**
     * Draw one frame.
     *
     * @param oesTextureId the shared camera texture
     * @param srcCrop the region of the SOURCE to sample (from
     *   [OutputTransform]): expressed as a UV rectangle.
     * @param destLeft/toRight etc. the viewport on the encoder surface.
     */
    fun draw(
        oesTextureId: Int,
        producerTransform: FloatArray,
        cropLeft: Float,
        cropTop: Float,
        cropRight: Float,
        cropBottom: Float,
        outputWidth: Int,
        outputHeight: Int,
        destLeft: Int,
        destTop: Int,
        destWidth: Int,
        destHeight: Int
    ) {
        if (program == 0) return
        GLES20.glUseProgram(program)

        // The crop is a UV sub-rectangle: scale/offset the unit quad's
        // texture coordinates to sample exactly that region.
        CaptureTextureTransform.compose(
            stMatrix, producerTransform,
            cropLeft, cropTop,
            cropRight - cropLeft,
            cropBottom - cropTop
        )
        GLES20.glUniformMatrix4fv(uSTMatrix, 1, false, stMatrix, 0)
        // The quad spans destWidth/destHeight output pixels across the drawn
        // crop's UV range (after the producer transform). Express the 1.5 px
        // kernel in that same UV space so portrait/landscape crops stay sharp.
        GLES20.glUniform2f(uTexel,
            PixelClarity.texelStep(destWidth, cropRight - cropLeft),
            PixelClarity.texelStep(destHeight, cropBottom - cropTop))
        GLES20.glUniform1f(uClarity,
            if (applyClarity && destWidth > 0 && destHeight > 0) PixelClarity.UNSHARP_STRENGTH else 0f)

        // Clear the ENTIRE canvas first (full-output viewport), otherwise
        // letterbox bars would keep whatever the previous frame left there.
        GLES20.glViewport(0, 0, outputWidth, outputHeight)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        // Then draw the picture into its own destination rectangle.
        // Placement is top-left pixels; GL's viewport origin is bottom-left.
        val glViewport = OutputTransform.bottomLeftViewport(
            outputWidth, outputHeight,
            OutputTransform.Rect(destLeft, destTop, destWidth, destHeight)
        )
        GLES20.glViewport(glViewport.left, glViewport.top, glViewport.width, glViewport.height)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(if (externalTexture) GLES11Ext.GL_TEXTURE_EXTERNAL_OES else GLES20.GL_TEXTURE_2D, oesTextureId)

        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glEnableVertexAttribArray(aTexCoord)
        GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 0, texCoords)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPosition)
        GLES20.glDisableVertexAttribArray(aTexCoord)
    }

    fun release() {
        if (program != 0) {
            GLES20.glDeleteProgram(program)
            program = 0
        }
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) return 0
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] != GLES20.GL_TRUE) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun floatBufferOf(vararg values: Float): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(values)
                position(0)
            }
}
