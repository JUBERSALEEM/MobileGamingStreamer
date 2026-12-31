package com.jubersaleem.mobilegamingstreamer.capture

import android.content.Context
import android.opengl.GLES20
import android.opengl.Matrix
import com.pedro.encoder.input.gl.render.BaseRenderOffScreen
import com.pedro.encoder.input.gl.render.filters.BaseFilterRender
import com.pedro.encoder.utils.gl.GlUtil
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Enhanced SDR grade: ONE GPU pass (brightness → contrast →
 * saturation/vibrance → gamma → optional luminance micro-sharpness) installed
 * at position 0 of the RootEncoder filter chain. A single combined
 * shader — not stacked library filters — so enhancement can never
 * apply twice and costs one fullscreen pass.
 *
 * Sharpness is set to 0 by the service on ReferenceSceneSource /
 * DirectSceneGlRenderer paths (and dual OutputGlProgram paths): the
 * compositor already applied the single [PixelClarity] unsharp pass
 * on captured game pixels. Only legacy SceneSource / ScreenSource
 * (SceneCompositorGL, without compositor clarity) use the floor.
 *
 * Position trade-off (documented, not hidden): the library chain
 * runs AFTER the app's scene compositor output, so the grade sees
 * the composited frame (game + overlays). The alternative —
 * grading inside `SceneCompositorGL` — would split the ScreenSource
 * fallback path (no enhancement there) and touch the fragile
 * latch-rendezvous compositor. Mitigation: the grade is curve-only
 * plus small-radius, halo-clamped luminance sharpness; flat UI
 * colors and text barely move, and overlay readability is an M7
 * device gate (M5 methodology in docs/M_VISUAL_QUALITY.md).
 *
 * Color honesty: this is a grade inside the working SDR space, NOT
 * a color-space conversion and NOT high dynamic range. Input and
 * output stay SDR;
 * luma uses BT.709 weights. Neutral settings are a pixel no-op
 * (modulo float precision).
 *
 * Threading mirrors the library filters: setters may be called from
 * any thread ([apply] from the service), values are volatile, the GL
 * thread reads them during [drawFilter]. Device-gated (GLES20 cannot
 * execute on the JVM): verified by Android compilation, lint, CI
 * packaging, and the M-device visual gates.
 */
class EnhancedSdrFilterRender : BaseFilterRender() {

    companion object {
        private val VERTEX_DATA = floatArrayOf(
            // X, Y, Z, U, V
            -1f, -1f, 0f, 0f, 0f, // bottom left
            1f, -1f, 0f, 1f, 0f, // bottom right
            -1f, 1f, 0f, 0f, 1f, // top left
            1f, 1f, 0f, 1f, 1f // top right
        )

        private const val VERTEX_SHADER =
            "attribute vec4 aPosition;\n" +
                "attribute vec4 aTextureCoord;\n" +
                "varying vec2 vTextureCoord;\n" +
                "uniform mat4 uMVPMatrix;\n" +
                "uniform mat4 uSTMatrix;\n" +
                "void main() {\n" +
                "  gl_Position = uMVPMatrix * aPosition;\n" +
                "  vTextureCoord = (uSTMatrix * aTextureCoord).xy;\n" +
                "}\n"

        private const val FRAGMENT_SHADER =
            "#ifdef GL_FRAGMENT_PRECISION_HIGH\n" +
                "precision highp float;\n" +
                "#else\n" +
                "precision mediump float;\n" +
                "#endif\n" +
                "varying vec2 vTextureCoord;\n" +
                "uniform sampler2D uSampler;\n" +
                "uniform float uBrightness;\n" +
                "uniform float uContrast;\n" +
                "uniform float uSaturation;\n" +
                "uniform float uVibrance;\n" +
                "uniform float uGamma;\n" +
                "uniform float uSharpness;\n" +
                "uniform vec2 uTexel;\n" +
                "void main() {\n" +
                "  vec3 c = texture2D(uSampler, vTextureCoord).rgb;\n" +
                "  vec3 lumaW = vec3(0.2126, 0.7152, 0.0722);\n" +
                "  if (uSharpness > 0.0) {\n" +
                "    // Unsharp runs on the UNGRADED sample before the color curve so the\n" +
                "    // halo never mixes graded center luma with raw neighbour luma.\n" +
                "    float l0 = dot(c, lumaW);\n" +
                "    float lx1 = dot(texture2D(uSampler, vTextureCoord - vec2(uTexel.x, 0.0)).rgb, lumaW);\n" +
                "    float lx2 = dot(texture2D(uSampler, vTextureCoord + vec2(uTexel.x, 0.0)).rgb, lumaW);\n" +
                "    float ly1 = dot(texture2D(uSampler, vTextureCoord - vec2(0.0, uTexel.y)).rgb, lumaW);\n" +
                "    float ly2 = dot(texture2D(uSampler, vTextureCoord + vec2(0.0, uTexel.y)).rgb, lumaW);\n" +
                "    float raw = (l0 - (lx1 + lx2 + ly1 + ly2) * 0.25) * uSharpness;\n" +
                "    float delta = raw / (1.0 + abs(raw) / 0.06);\n" +
                "    c = clamp(c + delta, 0.0, 1.0);\n" +
                "  }\n" +
                "  c += uBrightness;\n" +
                "  c = (c - 0.5) * uContrast + 0.5;\n" +
                "  float luma = dot(clamp(c, 0.0, 1.0), lumaW);\n" +
                "  float cmax = max(max(c.r, c.g), c.b);\n" +
                "  float cmin = min(min(c.r, c.g), c.b);\n" +
                "  float sat = (cmax - cmin) / max(cmax, 1e-4);\n" +
                "  float amt = uSaturation + uVibrance * (1.0 - clamp(sat, 0.0, 1.0));\n" +
                "  c = mix(vec3(luma), c, amt);\n" +
                "  c = pow(clamp(c, 0.0, 1.0), vec3(uGamma));\n" +
                "  gl_FragColor = vec4(clamp(c, 0.0, 1.0), 1.0);\n" +
                "}\n"
    }

    @Volatile private var brightness = 0f
    @Volatile private var contrast = 1f
    @Volatile private var saturation = 1f
    @Volatile private var vibrance = 0f
    @Volatile private var gamma = 1f
    @Volatile private var sharpness = 0f

    private var program = -1
    private var aPositionHandle = -1
    private var aTextureHandle = -1
    private var uMvpMatrixHandle = -1
    private var uStMatrixHandle = -1
    private var uSamplerHandle = -1
    private var uBrightnessHandle = -1
    private var uContrastHandle = -1
    private var uSaturationHandle = -1
    private var uVibranceHandle = -1
    private var uGammaHandle = -1
    private var uSharpnessHandle = -1
    private var uTexelHandle = -1

    init {
        squareVertex = ByteBuffer
            .allocateDirect(VERTEX_DATA.size * BaseRenderOffScreen.FLOAT_SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        squareVertex.put(VERTEX_DATA).position(0)
        Matrix.setIdentityM(MVPMatrix, 0)
        Matrix.setIdentityM(STMatrix, 0)
    }

    /** Apply clamped policy settings (any thread; takes effect next frame). */
    fun apply(settings: VisualQualitySettings) {
        val safe = VisualQualityPolicy.clamp(settings)
        brightness = safe.brightness
        contrast = safe.contrast
        saturation = safe.saturation
        vibrance = safe.vibrance
        gamma = safe.gamma
        sharpness = safe.sharpness
    }

    override fun initGlFilter(context: Context) {
        program = GlUtil.createProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPositionHandle = GLES20.glGetAttribLocation(program, "aPosition")
        aTextureHandle = GLES20.glGetAttribLocation(program, "aTextureCoord")
        uMvpMatrixHandle = GLES20.glGetUniformLocation(program, "uMVPMatrix")
        uStMatrixHandle = GLES20.glGetUniformLocation(program, "uSTMatrix")
        uSamplerHandle = GLES20.glGetUniformLocation(program, "uSampler")
        uBrightnessHandle = GLES20.glGetUniformLocation(program, "uBrightness")
        uContrastHandle = GLES20.glGetUniformLocation(program, "uContrast")
        uSaturationHandle = GLES20.glGetUniformLocation(program, "uSaturation")
        uVibranceHandle = GLES20.glGetUniformLocation(program, "uVibrance")
        uGammaHandle = GLES20.glGetUniformLocation(program, "uGamma")
        uSharpnessHandle = GLES20.glGetUniformLocation(program, "uSharpness")
        uTexelHandle = GLES20.glGetUniformLocation(program, "uTexel")
    }

    override fun drawFilter() {
        GLES20.glUseProgram(program)

        squareVertex.position(BaseRenderOffScreen.SQUARE_VERTEX_DATA_POS_OFFSET)
        GLES20.glVertexAttribPointer(
            aPositionHandle, 3, GLES20.GL_FLOAT, false,
            BaseRenderOffScreen.SQUARE_VERTEX_DATA_STRIDE_BYTES, squareVertex
        )
        GLES20.glEnableVertexAttribArray(aPositionHandle)

        squareVertex.position(BaseRenderOffScreen.SQUARE_VERTEX_DATA_UV_OFFSET)
        GLES20.glVertexAttribPointer(
            aTextureHandle, 2, GLES20.GL_FLOAT, false,
            BaseRenderOffScreen.SQUARE_VERTEX_DATA_STRIDE_BYTES, squareVertex
        )
        GLES20.glEnableVertexAttribArray(aTextureHandle)

        GLES20.glUniformMatrix4fv(uMvpMatrixHandle, 1, false, MVPMatrix, 0)
        GLES20.glUniformMatrix4fv(uStMatrixHandle, 1, false, STMatrix, 0)
        GLES20.glUniform1f(uBrightnessHandle, brightness)
        GLES20.glUniform1f(uContrastHandle, contrast)
        GLES20.glUniform1f(uSaturationHandle, saturation)
        GLES20.glUniform1f(uVibranceHandle, vibrance)
        GLES20.glUniform1f(uGammaHandle, gamma)
        GLES20.glUniform1f(uSharpnessHandle, sharpness)
        val w = getWidth()
        val h = getHeight()
        if (w > 0 && h > 0) {
            GLES20.glUniform2f(
                uTexelHandle,
                PixelClarity.texelStep(w),
                PixelClarity.texelStep(h)
            )
        } else {
            GLES20.glUniform2f(uTexelHandle, 0f, 0f)
        }

        GLES20.glUniform1i(uSamplerHandle, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, previousTexId)
    }

    override fun disableResources() {
        GlUtil.disableResources(aTextureHandle, aPositionHandle)
    }

    override fun release() {
        GLES20.glDeleteProgram(program)
    }
}
