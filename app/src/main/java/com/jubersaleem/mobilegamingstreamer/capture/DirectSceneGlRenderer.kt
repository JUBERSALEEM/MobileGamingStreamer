package com.jubersaleem.mobilegamingstreamer.capture

import android.graphics.Bitmap
import android.graphics.Canvas
import android.opengl.GLES11Ext
import android.opengl.GLES20 as GL
import android.opengl.GLUtils
import com.arcstream.studio.engine.BroadcastSceneHolder
import com.arcstream.studio.engine.SceneCompositor
import com.arcstream.studio.engine.SourceImageProvider
import com.arcstream.studio.ui.model.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** EGL-owner confined Scene compositor. Screen pixels stay in the capture OES texture.
 * No ImageReader, screen Bitmap, HWUI Surface, post/latch gate or readback.
 * Imported media/widgets retain their provider ownership; uploads are revision cached.
 */
internal class DirectSceneGlRenderer {
    private data class ImageTexture(val bitmap: Bitmap, val generation: Int, val name: Int)
    /** Pre-resolved layer in one cached plan: the rendered layer plus its
     * geometry (quad + scissor), invalidated with the plan. */
    private data class PlannedLayer(val layer: RenderedLayer, val geometry: PlannedLayerGeometry) {
        val left get() = geometry.left
        val top get() = geometry.top
        val right get() = geometry.right
        val bottom get() = geometry.bottom
        val rotation get() = layer.rotation
        val centreX get() = layer.centreX
        val centreY get() = layer.centreY
        val clipW get() = geometry.clipW
        val clipH get() = geometry.clipH
        val skipScissor get() = geometry.skipScissor
    }
    private data class BackgroundTexture(val background: SceneBackground, val width: Int, val height: Int,
        val image: Bitmap?, val generation: Int, val bitmap: Bitmap)
    private class Target(val width: Int, val height: Int, val texture: Int, val framebuffer: Int)
    private val images = java.util.IdentityHashMap<Bitmap, ImageTexture>()
    private val used = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Bitmap, Boolean>())
    private val usedByOutput = mutableMapOf<String, MutableSet<Bitmap>>()
    private val retained = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Bitmap, Boolean>())
    private val backgrounds = mutableMapOf<String, BackgroundTexture>()
    private val buffers = RenderTargetCache<Target>(::dispose)
    private val transitioning = HashSet<String>()
    private data class CachedPlan(val scene: SceneState, val width: Int, val height: Int,
        val screenAspect: Float, val aspects: IntArray, val plan: SceneRenderPlan,
        val layers: List<PlannedLayer>)
    private val plans = mutableMapOf<String, CachedPlan>()
    private data class CachedStrategy(val scene: SceneState, val mode: SceneRenderStrategy.Mode)
    private val strategies = mutableMapOf<String, CachedStrategy>()
    private fun aspectsMatch(old: CachedPlan, scene: SceneState, aspect: Float): Boolean {
        val sources = scene.sources
        if (old.aspects.size != sources.size) return false
        for (index in 0 until sources.size) {
            val layer = sources[index]
            if (!layer.visible) continue
            val source = if (layer.kind == SceneSourceKind.SCREEN) aspect else BroadcastSceneHolder.sourceAspect(layer)
            val effective = (source?.let { layer.contentAspectFor(it) } ?: layer.croppedAspect)
                .takeIf { it.isFinite() && it > 0f } ?: layer.kind.aspect
            if (!(effective.toBits() == old.aspects[index])) return false
        }
        return true
    }
    private fun plan(id: String, scene: SceneState, width: Int, height: Int, aspect: Float): CachedPlan {
        val old = plans[id]
        if (old != null && old.scene === scene && old.width == width && old.height == height &&
            old.screenAspect == aspect && aspectsMatch(old, scene, aspect)) return old
        val resolved = com.jubersaleem.mobilegamingstreamer.sceneengine.nativeScenePlan(scene, width, height, aspect)
        val aspects = IntArray(scene.sources.size) { index ->
            val layer = scene.sources[index]
            if (!layer.visible) Int.MIN_VALUE else resolved.layers.first { it.layer === layer }.contentAspect.toBits()
        }
        // Resolve every per-layer rectangle once per plan, not once per frame.
        // skipScissor is set by the pure helper: it is a no-op scissor when the box
        // covers the full canvas and the geometry is axis-aligned (rotated/clipped
        // layers keep their scissor for byte-identical output).
        val planned = resolved.layers.map { layer ->
            val placement = FitMath.place(layer.width, layer.height, layer.contentAspect, layer.layer.fit)
            PlannedLayer(layer, PlannedLayerGeometry.of(
                layer.left, layer.top, layer.right, layer.bottom, width, height,
                placement.left, placement.top, placement.width, placement.height,
                layer.rotation))
        }
        plans[id] = CachedPlan(scene, width, height, aspect, aspects, resolved, planned)
        return plans[id]!!
    }

    private class Locations(val program: Int) {
        val position = GL.glGetAttribLocation(program, "position")
        val coord = GL.glGetAttribLocation(program, "coord")
        val transform = GL.glGetUniformLocation(program, "transform")
        val opacity = GL.glGetUniformLocation(program, "opacity")
        val step = GL.glGetUniformLocation(program, "stepUV")
        val dim = GL.glGetUniformLocation(program, "dimming")
        val wash = GL.glGetUniformLocation(program, "wash")
        val source = GL.glGetUniformLocation(program, "source")
        val texel = GL.glGetUniformLocation(program, "texel")
        val clarity = GL.glGetUniformLocation(program, "clarity")
    }
    private val locations = mutableMapOf<Int, Locations>()
    private var oesProgram = 0
    private var imageProgram = 0
    private val vertices = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val uv = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val identity = FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) }
    private val savedBinding = IntArray(1)
    private val quadPoints = FloatArray(8)
    /** Render-owner only: true when this draw actually sampled the screen texture. */
    var sampledScreen = false
        private set

    /** Actual geometry used by the most recent draw for one output, never a hypothetical transform. */
    data class ActualOutputGeometry(
        val outputWidth: Int, val outputHeight: Int,
        val screenLeft: Float, val screenTop: Float, val screenRight: Float, val screenBottom: Float,
        val basis: String
    )
    private val lastActualGeometry = mutableMapOf<String, ActualOutputGeometry>()
    fun diagnosticActualGeometry(outputId: String): ActualOutputGeometry? = synchronized(lastActualGeometry) {
        lastActualGeometry[outputId]
    }

    fun build(): Boolean {
        oesProgram = program(true)
        imageProgram = program(false)
        return oesProgram != 0 && imageProgram != 0
    }

    fun draw(id: String, width: Int, height: Int, scene: SceneState, transition: TransitionFrame?,
        screenTexture: Int, screenMatrix: FloatArray, screenWidth: Int, screenHeight: Int): Boolean {
        sampledScreen = false
        if (transition == null && transitioning.remove(id)) {
            releaseOutput("$id:out"); releaseOutput("$id:in")
        } else if (transition != null) transitioning.add(id)
        val strategy = strategies[id]?.takeIf { it.scene === scene }
            ?: CachedStrategy(scene, SceneRenderStrategy.mode(scene, false)).also { strategies[id] = it }
        if (transition == null && strategy.mode == SceneRenderStrategy.Mode.DIRECT_SCREEN) {
            // Exactly one opaque, untransformed stretch screen covers every pixel.
            // No plan, background bitmap/upload, blur target, blend, clear or scissor.
            GL.glViewport(0, 0, width, height)
            GL.glDisable(GL.GL_BLEND); GL.glDisable(GL.GL_SCISSOR_TEST)
            sampledScreen = true
            quad(screenTexture, true, true, screenMatrix, width, height,
                0f, 0f, width.toFloat(), height.toFloat())
            synchronized(lastActualGeometry) {
                lastActualGeometry[id] = ActualOutputGeometry(
                    width, height, 0f, 0f, width.toFloat(), height.toFloat(), "DIRECT_SCREEN_ACTUAL")
            }
            check(GL.glGetError() == GL.GL_NO_ERROR)
            // Retire complex-scene caches on a live transition to the cheap path.
            if (usedByOutput.containsKey(id) || plans.containsKey(id)) releaseOutput(id)
            return true
        }
        GL.glGetIntegerv(GL.GL_FRAMEBUFFER_BINDING, savedBinding, 0)
        val output = savedBinding[0]
        used.clear()
        GL.glEnable(GL.GL_BLEND)
        GL.glBlendFunc(GL.GL_ONE, GL.GL_ONE_MINUS_SRC_ALPHA)
        try {
            if (transition == null) {
                render(id, scene, width, height, output, screenTexture, screenMatrix, screenWidth, screenHeight)
            } else {
                // Whole-scene alpha requires offscreen GPU targets (never a CPU scene bitmap).
                val outgoing = target("$id:out", width, height)
                val incoming = target("$id:in", width, height)
                render("$id:out", transition.outgoing, width, height, outgoing.framebuffer,
                    screenTexture, screenMatrix, screenWidth, screenHeight)
                render("$id:in", transition.upcoming, width, height, incoming.framebuffer,
                    screenTexture, screenMatrix, screenWidth, screenHeight)
                bind(output, width, height)
                clear(0xff000000.toInt())
                quad(outgoing.texture, false, true, identity, width, height, 0f, 0f, width.toFloat(), height.toFloat(),
                    alpha = transition.outgoingAlpha)
                quad(incoming.texture, false, true, identity, width, height, 0f, 0f, width.toFloat(), height.toFloat(),
                    alpha = transition.incomingAlpha)
            }
            check(GL.glGetError() == GL.GL_NO_ERROR) { "Direct Scene GPU composition failed" }
            return true
        } finally {
            GL.glDisable(GL.GL_SCISSOR_TEST)
            GL.glDisable(GL.GL_BLEND)
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, output)
            // Bound by the sources used by this output, never an accumulating frame cache.
            val outputUsage = usedByOutput.getOrPut(id) {
                java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Bitmap, Boolean>())
            }
            outputUsage.clear(); outputUsage.addAll(used)
            retained.clear()
            usedByOutput.values.forEach { retained.addAll(it) }
            val iterator = images.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.key !in retained) { deleteTexture(entry.value.name); iterator.remove() }
            }
        }
    }

    private fun render(id: String, scene: SceneState, width: Int, height: Int, framebuffer: Int,
        screen: Int, matrix: FloatArray, sw: Int, sh: Int) {
        val aspect = sw.toFloat() / sh.coerceAtLeast(1)
        val cached = plan(id, scene, width, height, aspect)
        val plan = cached.plan
        // Record the screen layer's ACTUAL drawn pixels; not a hypothetical transform.
        val screenLayer = cached.layers.firstOrNull { it.layer.layer.kind == SceneSourceKind.SCREEN }
        if (screenLayer != null) {
            synchronized(lastActualGeometry) {
                lastActualGeometry[id] = ActualOutputGeometry(
                    width, height, screenLayer.left, screenLayer.top,
                    screenLayer.right, screenLayer.bottom, "SCENE_PLAN_ACTUAL")
            }
        }
        bind(framebuffer, width, height)
        clear(plan.background.fallback.toInt())
        if (plan.background.mode != BackgroundMode.BLUR) buffers.remove("$id:blur")
        if (plan.background.mode == BackgroundMode.BLUR ||
            (plan.background.mode == BackgroundMode.SOLID && (plan.background.color ushr 24 and 255) == 255L)) {
            backgrounds.remove(id)?.bitmap?.let { bitmap ->
                images.remove(bitmap)?.let { deleteTexture(it.name) }
                bitmap.recycle()
            }
        }
        if (plan.background.mode == BackgroundMode.BLUR) {
            val bg = plan.background
            val cover = FitMath.place(width.toFloat(), height.toFloat(), aspect, LayerFit.FILL)
            val blur = target("$id:blur", width, height)
            val radiusPx = DirectSceneBlur.radiusPixels(bg.blurRadiusFraction, width, height)
            bind(blur.framebuffer, width, height)
            clear(0xff000000.toInt())
            // Separable GPU blur at the requested output size, not a reduced-resolution stream.
            // Both passes must produce the same radius in OUTPUT pixels: pass 1 stretches
            // one unit of source UV across cover.width FBO pixels, pass 2 samples the
            // full-width FBO across height pixels. Dividing pass 1 by the capture width
            // instead over-blurred landscape captures on a portrait canvas.
            sampledScreen = true
            quad(screen, true, true, matrix, width, height, cover.left, cover.top,
                cover.left + cover.width, cover.top + cover.height,
                blurX = DirectSceneBlur.stepUv(radiusPx, cover.width))
            bind(framebuffer, width, height)
            clear(bg.fallback.toInt())
            quad(blur.texture, false, true, identity, width, height, 0f, 0f, width.toFloat(), height.toFloat(),
                blurY = DirectSceneBlur.stepUv(radiusPx, height.toFloat()),
                dim = bg.effectiveDim, tint = bg.tint?.toInt() ?: 0, tintAlpha = bg.effectiveTintAlpha)
        } else if (plan.background.mode == BackgroundMode.SOLID && (plan.background.color ushr 24 and 255) == 255L) {
            clear(plan.background.color.toInt())
        } else {
            val bitmap = background(id, plan)
            quad(texture(bitmap), false, false, identity, width, height, 0f, 0f, width.toFloat(), height.toFloat())
        }
        for (planned in cached.layers) {
            val layer = planned.layer
            if (layer.width <= 0f || layer.height <= 0f) continue
            val isScreen = layer.layer.kind == SceneSourceKind.SCREEN
            val bitmap = if (isScreen) null else BroadcastSceneHolder.layerBitmap(layer)
            if (!isScreen && (bitmap == null || bitmap.isRecycled)) continue
            if (planned.clipW <= 0 || planned.clipH <= 0) continue
            if (!planned.skipScissor) {
                GL.glEnable(GL.GL_SCISSOR_TEST)
                GL.glScissor(planned.geometry.clipX, planned.geometry.clipY, planned.clipW, planned.clipH)
            }
            val crop = layer.crop
            if (isScreen) sampledScreen = true
            quad(if (isScreen) screen else texture(checkNotNull(bitmap)), isScreen, isScreen,
                if (isScreen) matrix else identity, width, height,
                planned.left, planned.top, planned.right, planned.bottom,
                crop.left, crop.top, crop.right, crop.bottom,
                rotation = planned.rotation, centreX = planned.centreX, centreY = planned.centreY)
            if (!planned.skipScissor) GL.glDisable(GL.GL_SCISSOR_TEST)
        }
    }

    /** Non-capture backgrounds are rasterised only when their configuration/media changes. */
    private fun background(id: String, plan: SceneRenderPlan): Bitmap {
        val image = BroadcastSceneHolder.background(plan.background)
        val generation = image?.takeUnless { it.isRecycled }?.generationId ?: -1
        // No per-frame key construction: compare dimensions and generation directly.
        backgrounds[id]?.let { if (it.background == plan.background && it.width == plan.width &&
                it.height == plan.height && it.image === image && it.generation == generation) return it.bitmap }
        val bitmap = Bitmap.createBitmap(plan.width, plan.height, Bitmap.Config.ARGB_8888)
        val compositor = SceneCompositor(object : SourceImageProvider {
            override fun imageFor(layer: RenderedLayer): Bitmap? = null
            override fun backgroundImage(background: SceneBackground): Bitmap? = image
        })
        try { compositor.render(Canvas(bitmap), plan.copy(layers = emptyList())) }
        finally { compositor.release() }
        backgrounds.put(id, BackgroundTexture(plan.background, plan.width, plan.height, image, generation, bitmap))?.bitmap?.let { previous ->
            images.remove(previous)?.let { deleteTexture(it.name) }
            previous.recycle()
        }
        return bitmap
    }

    private fun texture(bitmap: Bitmap): Int {
        used.add(bitmap)
        images[bitmap]?.let { if (it.generation == bitmap.generationId) return it.name }
        val old = images.remove(bitmap)
        val name = old?.name ?: IntArray(1).also { GL.glGenTextures(1, it, 0) }[0]
        GL.glBindTexture(GL.GL_TEXTURE_2D, name)
        parameters(GL.GL_TEXTURE_2D)
        GLUtils.texImage2D(GL.GL_TEXTURE_2D, 0, bitmap, 0)
        images[bitmap] = ImageTexture(bitmap, bitmap.generationId, name)
        return name
    }

    private fun target(id: String, width: Int, height: Int): Target = buffers.get(id, width, height) {
        val texture = IntArray(1)
        val framebuffer = IntArray(1)
        try {
            GL.glGenTextures(1, texture, 0)
            check(texture[0] != 0)
            GL.glBindTexture(GL.GL_TEXTURE_2D, texture[0])
            parameters(GL.GL_TEXTURE_2D)
            GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_RGBA, width, height, 0, GL.GL_RGBA, GL.GL_UNSIGNED_BYTE, null)
            GL.glGenFramebuffers(1, framebuffer, 0)
            check(framebuffer[0] != 0)
            GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, framebuffer[0])
            GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_COLOR_ATTACHMENT0, GL.GL_TEXTURE_2D, texture[0], 0)
            check(GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE)
            check(GL.glGetError() == GL.GL_NO_ERROR)
            Target(width, height, texture[0], framebuffer[0])
        } catch (error: Throwable) {
            if (framebuffer[0] != 0) GL.glDeleteFramebuffers(1, framebuffer, 0)
            if (texture[0] != 0) GL.glDeleteTextures(1, texture, 0)
            throw error
        }
    }

    private fun quad(texture: Int, oes: Boolean, flip: Boolean, matrix: FloatArray, width: Int, height: Int,
        left: Float, top: Float, right: Float, bottom: Float,
        u0: Float = 0f, v0: Float = 0f, u1: Float = 1f, v1: Float = 1f, alpha: Float = 1f,
        rotation: Float = 0f, centreX: Float = 0f, centreY: Float = 0f,
        blurX: Float = 0f, blurY: Float = 0f, dim: Float = 0f, tint: Int = 0, tintAlpha: Float = 0f) {
        val points = DirectSceneGeometry.writeVertices(quadPoints, left, top, right, bottom, width, height, rotation, centreX, centreY)
        vertices.clear(); vertices.put(points); vertices.position(0)
        val a = if (flip) 1f - v0 else v0
        val b = if (flip) 1f - v1 else v1
        uv.clear(); uv.put(u0).put(a).put(u1).put(a).put(u0).put(b).put(u1).put(b); uv.position(0)
        val program = if (oes) oesProgram else imageProgram
        GL.glUseProgram(program)
        val handles = checkNotNull(locations[program])
        val position = handles.position
        val coord = handles.coord
        GL.glEnableVertexAttribArray(position); GL.glEnableVertexAttribArray(coord)
        GL.glVertexAttribPointer(position, 2, GL.GL_FLOAT, false, 0, vertices)
        GL.glVertexAttribPointer(coord, 2, GL.GL_FLOAT, false, 0, uv)
        GL.glUniformMatrix4fv(handles.transform, 1, false, matrix, 0)
        GL.glUniform1f(handles.opacity, alpha.coerceIn(0f, 1f))
        GL.glUniform2f(handles.step, blurX, blurY)
        // Only the screen (OES) draw is sharpened: overlays, imported media,
        // blurred backgrounds and transitions stay byte-identical. Blurred
        // screen draws skip crispness so the blur radius is never sharpened.
        if (oes) {
            val crisp = if (blurX == 0f && blurY == 0f) PixelClarity.UNSHARP_STRENGTH else 0f
            // The OES shader samples in producer-texture UV. A portrait scene
            // drawing a landscape capture covers only part of that UV range, so
            // scale the output-pixel radius by the real UV span on each axis.
            // The quad spans (right - left) output pixels across (u1 - u0)
            // producer-texture UV; the 1.5 px kernel must be expressed in the
            // same UV space as `uv`, including flip and crop.
            val drawnWidth = (right - left).coerceAtLeast(1f)
            val drawnHeight = (bottom - top).coerceAtLeast(1f)
            val uvWidth = kotlin.math.abs(u1 - u0)
            val uvHeight = kotlin.math.abs(b - a)
            GL.glUniform2f(handles.texel,
                PixelClarity.texelStep(drawnWidth, uvWidth),
                PixelClarity.texelStep(drawnHeight, uvHeight))
            GL.glUniform1f(handles.clarity, crisp)
        }
        GL.glUniform1f(handles.dim, dim)
        GL.glUniform4f(handles.wash,
            (tint ushr 16 and 255) / 255f, (tint ushr 8 and 255) / 255f, (tint and 255) / 255f, tintAlpha)
        GL.glActiveTexture(GL.GL_TEXTURE0)
        GL.glBindTexture(if (oes) GLES11Ext.GL_TEXTURE_EXTERNAL_OES else GL.GL_TEXTURE_2D, texture)
        GL.glUniform1i(handles.source, 0)
        GL.glDrawArrays(GL.GL_TRIANGLE_STRIP, 0, 4)
        GL.glDisableVertexAttribArray(position); GL.glDisableVertexAttribArray(coord)
    }

    private fun program(oes: Boolean): Int {
        fun shader(type: Int, source: String): Int {
            val shader = GL.glCreateShader(type)
            GL.glShaderSource(shader, source); GL.glCompileShader(shader)
            val ok = IntArray(1); GL.glGetShaderiv(shader, GL.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { GL.glGetShaderInfoLog(shader) }
            return shader
        }
        val vertex = shader(GL.GL_VERTEX_SHADER, """
            attribute vec2 position; attribute vec2 coord; uniform mat4 transform; varying vec2 uv;
            void main() { gl_Position=vec4(position,0.0,1.0); uv=(transform*vec4(coord,0.0,1.0)).xy; }
        """.trimIndent())
        val header = if (oes) "#extension GL_OES_EGL_image_external : require\n" else ""
        val sampler = if (oes) "samplerExternalOES" else "sampler2D"
        val clarityUniforms = if (oes) "uniform vec2 texel; uniform float clarity;" else ""
        val clarityPass = if (oes) """
                if (clarity > 0.0) {
                    vec3 lumaW = vec3(0.2126, 0.7152, 0.0722);
                    float l0 = dot(c.rgb, lumaW);
                    float l1 = dot(texture2D(source, uv + vec2(texel.x, 0.0)).rgb, lumaW);
                    float l2 = dot(texture2D(source, uv - vec2(texel.x, 0.0)).rgb, lumaW);
                    float l3 = dot(texture2D(source, uv + vec2(0.0, texel.y)).rgb, lumaW);
                    float l4 = dot(texture2D(source, uv - vec2(0.0, texel.y)).rgb, lumaW);
                    float raw = (l0 - (l1 + l2 + l3 + l4) * 0.25) * clarity;
                    float delta = raw / (1.0 + abs(raw) / 0.06);
                    c.rgb = clamp(c.rgb + delta, 0.0, 1.0);
                }
        """.trimIndent() else ""
        val fragment = shader(GL.GL_FRAGMENT_SHADER, header + """
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            uniform $sampler source; uniform float opacity; uniform vec2 stepUV;
            uniform float dimming; uniform vec4 wash; $clarityUniforms varying vec2 uv;
            void main() {
                vec4 c=texture2D(source,uv);
                if (stepUV.x != 0.0 || stepUV.y != 0.0) {
                c*=0.227027;
                c+=(texture2D(source,uv+stepUV*1.0)+texture2D(source,uv-stepUV*1.0))*0.1945946;
                c+=(texture2D(source,uv+stepUV*2.0)+texture2D(source,uv-stepUV*2.0))*0.1216216;
                c+=(texture2D(source,uv+stepUV*3.0)+texture2D(source,uv-stepUV*3.0))*0.054054;
                c+=(texture2D(source,uv+stepUV*4.0)+texture2D(source,uv-stepUV*4.0))*0.016216;
                }
                $clarityPass
                c.rgb=c.rgb*(1.0-dimming); c.rgb=mix(c.rgb,wash.rgb*c.a,wash.a);
                gl_FragColor=c*opacity;
            }
        """.trimIndent())
        val program = GL.glCreateProgram()
        GL.glAttachShader(program, vertex); GL.glAttachShader(program, fragment); GL.glLinkProgram(program)
        GL.glDeleteShader(vertex); GL.glDeleteShader(fragment)
        val ok = IntArray(1); GL.glGetProgramiv(program, GL.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { GL.glGetProgramInfoLog(program) }
        locations[program] = Locations(program)
        return program
    }
    private fun parameters(type: Int) {
        GL.glTexParameteri(type, GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR)
        GL.glTexParameteri(type, GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
        GL.glTexParameteri(type, GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
        GL.glTexParameteri(type, GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
    }
    private fun bind(framebuffer: Int, width: Int, height: Int) {
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, framebuffer)
        GL.glViewport(0, 0, width, height)
        GL.glDisable(GL.GL_SCISSOR_TEST)
    }
    private fun clear(color: Int) {
        val a = (color ushr 24 and 255) / 255f
        GL.glClearColor((color ushr 16 and 255) / 255f * a, (color ushr 8 and 255) / 255f * a,
            (color and 255) / 255f * a, a)
        GL.glClear(GL.GL_COLOR_BUFFER_BIT)
    }
    private fun deleteTexture(texture: Int) { GL.glDeleteTextures(1, intArrayOf(texture), 0) }
    private fun dispose(target: Target) {
        GL.glDeleteFramebuffers(1, intArrayOf(target.framebuffer), 0); deleteTexture(target.texture)
    }
    fun releaseOutput(id: String) {
        synchronized(lastActualGeometry) { lastActualGeometry.remove(id) }
        usedByOutput.remove(id)
        strategies.remove(id)
        transitioning.remove(id)
        plans.keys.filter { it == id || it.startsWith("$id:") }.forEach { plans.remove(it) }
        retained.clear()
        buffers.releaseOutput(id)
        backgrounds.keys.filter { it == id || it.startsWith("$id:") }.forEach { key ->
            backgrounds.remove(key)?.bitmap?.let { bitmap ->
                images.remove(bitmap)?.let { deleteTexture(it.name) }; bitmap.recycle()
            }
        }
        usedByOutput.values.forEach { retained.addAll(it) }
        val iterator = images.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key !in retained) { deleteTexture(entry.value.name); iterator.remove() }
        }
    }
    fun release() {
        plans.clear(); strategies.clear(); transitioning.clear()
        buffers.clear(); usedByOutput.clear(); retained.clear()
        images.values.forEach { deleteTexture(it.name) }; images.clear()
        backgrounds.values.forEach { it.bitmap.recycle() }; backgrounds.clear(); used.clear()
        if (oesProgram != 0) GL.glDeleteProgram(oesProgram)
        if (imageProgram != 0) GL.glDeleteProgram(imageProgram)
        oesProgram = 0; imageProgram = 0; locations.clear()
    }
}

/** Pure UV-step for the 9-tap separable background blur (4 taps per side).
 * Radius is defined in output pixels from the frame's short edge, so pass 1
 * uses the width of the stretched cover quad and pass 2 uses the FBO height. */
internal object DirectSceneBlur {
    const val TAPS_PER_SIDE = 4f
    fun radiusPixels(radiusFraction: Float, width: Int, height: Int): Float =
        radiusFraction * minOf(width, height).toFloat()
    fun stepUv(radiusPx: Float, sampledSpanPx: Float): Float =
        if (sampledSpanPx <= 0f) 0f else radiusPx / sampledSpanPx / TAPS_PER_SIDE
}
