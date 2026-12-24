package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.encoder.video.VideoCodecLineageObserver
import com.pedro.library.view.GlFrameLineageObserver
import com.pedro.rtmp.rtmp.DeliveryStats

/**
 * End-to-end bounded, generation-fenced frame lineage across the shared RootEncoder graph:
 *
 * MediaProjection/VirtualDisplay OES consumer -> [com.jubersaleem.mobilegamingstreamer.scene.ReferenceSceneSource]
 * (`scenePtsNs`) -> [com.pedro.library.view.GlStreamInterface] (`sourcePtsNs` -> rewritten `glPtsNs`) ->
 * [com.pedro.encoder.video.VideoEncoder] (`rawInputPtsUs` -> rebased `rebasedOutputPtsUs`) ->
 * per-destination [com.pedro.rtmp.rtmp.RtmpSender] / [DeliveryStats] socket write (`codecPtsUs`).
 *
 * Every stage boundary is correlated by the exact timestamp crossing that boundary and fenced by
 * its active owner generation (`captureGeneration`, `glGeneration`, `surfaceGeneration`,
 * `encoderGeneration`, and per-destination `senderGeneration`). Timestamp collisions, regressions,
 * reordering, muted frames, unoffered canvas clears, or buffer-mode wall-clock synthesis are
 * rejected as ambiguous/unlinked rather than guessed. Local socket correlation never proves
 * remote receiver decoding or display.
 */
internal class SharedVideoFrameLineage(
    private val sessionId: Long,
    capacity: Int = 4096,
    private val socketClockMs: () -> Long = { android.os.SystemClock.elapsedRealtime() }
) : GlFrameLineageObserver, VideoCodecLineageObserver {
    init {
        require(sessionId > 0L && capacity in 16..8192)
    }

    private val size = capacity

    // Stage 1: Scene render -> library SurfaceTexture (keyed by scenePtsUs = scenePtsNs / 1_000)
    private val sceneKeys = LongArray(size) { -1L }
    private val sceneCaptureGen = LongArray(size)
    private val sceneCaptureSeq = LongArray(size)
    private val sceneProducerPtsNs = LongArray(size) { -1L }
    private val sceneCaptureAcquiredAtMs = LongArray(size) { -1L }
    private val sceneStage = IntArray(size)
    private val sceneLinkedGlPtsUs = LongArray(size) { -1L }

    // Stage 2: RootEncoder GlStreamInterface -> VideoEncoder inputSurface (keyed by glPtsUs = glPtsNs / 1_000)
    private val glKeys = LongArray(size) { -1L }
    private val glGen = LongArray(size)
    private val glSurfGen = LongArray(size)
    private val glCaptureGen = LongArray(size)
    private val glOriginScenePtsUs = LongArray(size) { -1L }
    private val glCaptureSeq = LongArray(size)
    private val glProducerPtsNs = LongArray(size) { -1L }
    private val glCaptureAcquiredAtMs = LongArray(size) { -1L }
    private val glStage = IntArray(size)
    private val glLinkedCodecPtsUs = LongArray(size) { -1L }

    // Stage 3: VideoEncoder MediaCodec output after rebase (keyed by codecPtsUs = rebasedOutputPtsUs)
    private val codecKeys = LongArray(size) { -1L }
    private val codecEncoderGen = LongArray(size)
    private val codecGlGen = LongArray(size)
    private val codecSurfGen = LongArray(size)
    private val codecCaptureGen = LongArray(size)
    private val codecOriginScenePtsUs = LongArray(size) { -1L }
    private val codecOriginGlPtsUs = LongArray(size) { -1L }
    private val codecCaptureSeq = LongArray(size)
    private val codecProducerPtsNs = LongArray(size) { -1L }
    private val codecCaptureAcquiredAtMs = LongArray(size) { -1L }
    private val codecEncodedAtMs = LongArray(size) { -1L }
    private val codecStage = IntArray(size)

    private var captureGenerationCounter = 0L
    private var activeCaptureOwner: Any? = null
    private var activeCaptureGeneration = 0L
    private var activeGlGeneration = 0L
    private var activeSurfaceGeneration = 0L
    private var activeEncoderGeneration = 0L
    private var encoderSurfaceMode = false

    private var lastOfferedScenePtsUs = -1L
    private var lastLatchedSourcePtsUs = -1L
    private var lastOfferedGlPtsUs = -1L
    private var lastEncodedRawPtsUs = -1L
    private var lastEncodedCodecPtsUs = -1L
    private var lastEncodedAtMs = -1L

    private var captureAmbiguous = false
    private var glAmbiguous = false
    private var codecAmbiguous = false
    private var retired = false

    private fun slot(ptsUs: Long): Int {
        var x = ptsUs xor (ptsUs ushr 33)
        x *= -49064778989728563L
        x = x xor (x ushr 33)
        return ((x and Long.MAX_VALUE) % size).toInt()
    }

    @Synchronized
    fun beginCaptureGeneration(owner: Any): Long {
        if (retired) return 0L
        val gen = ++captureGenerationCounter
        activeCaptureOwner = owner
        activeCaptureGeneration = gen
        lastOfferedScenePtsUs = -1L
        lastLatchedSourcePtsUs = -1L
        captureAmbiguous = false
        return gen
    }

    @Synchronized
    fun invalidateCaptureOwner(owner: Any) {
        if (activeCaptureOwner === owner) {
            invalidateCaptureGeneration()
        }
    }

    @Synchronized
    fun invalidateCaptureGeneration() {
        activeCaptureOwner = null
        activeCaptureGeneration = 0L
        lastOfferedScenePtsUs = -1L
        lastLatchedSourcePtsUs = -1L
        captureAmbiguous = false
    }

    @Synchronized
    fun currentCaptureGeneration(): Long = if (retired) 0L else activeCaptureGeneration

    /**
     * Called by the scene render owner before `eglSwapBuffers` onto the library `SurfaceTexture`.
     */
    @Synchronized
    fun offerSceneFrame(
        captureGeneration: Long,
        scenePtsNs: Long,
        sampledScreen: Boolean,
        captureSequence: Long,
        producerTimestampNs: Long,
        captureAcquiredAtMs: Long
    ): Boolean {
        if (retired || captureAmbiguous || captureGeneration <= 0L ||
            captureGeneration != activeCaptureGeneration || scenePtsNs <= 0L ||
            captureSequence < 0L) return false
        val scenePtsUs = scenePtsNs / 1_000L
        if (scenePtsUs <= 0L) return false
        val s = slot(scenePtsUs)
        if (lastOfferedScenePtsUs >= 0L && scenePtsUs <= lastOfferedScenePtsUs) {
            captureAmbiguous = true
            if (sceneKeys[s] == scenePtsUs) {
                poisonSceneSlot(s)
            }
            return false
        }
        lastOfferedScenePtsUs = scenePtsUs
        if (sampledScreen && (captureSequence <= 0L || producerTimestampNs < 0L || captureAcquiredAtMs < 0L)) {
            sceneKeys[s] = scenePtsUs
            sceneCaptureGen[s] = captureGeneration
            sceneLinkedGlPtsUs[s] = -1L
            sceneStage[s] = STAGE_AMBIGUOUS
            return false
        }
        sceneKeys[s] = scenePtsUs
        sceneCaptureGen[s] = captureGeneration
        sceneCaptureSeq[s] = if (sampledScreen) captureSequence else 0L
        sceneProducerPtsNs[s] = if (sampledScreen) producerTimestampNs else -1L
        sceneCaptureAcquiredAtMs[s] = if (sampledScreen) captureAcquiredAtMs else -1L
        sceneLinkedGlPtsUs[s] = -1L
        sceneStage[s] = SCENE_OFFERED or SCENE_RENDERED
        return true
    }

    @Synchronized
    fun onScenePresented(captureGeneration: Long, scenePtsNs: Long) {
        if (retired || captureGeneration <= 0L || captureGeneration != activeCaptureGeneration || scenePtsNs <= 0L) return
        val scenePtsUs = scenePtsNs / 1_000L
        if (scenePtsUs <= 0L) return
        val s = slot(scenePtsUs)
        if (sceneKeys[s] != scenePtsUs || sceneCaptureGen[s] != captureGeneration ||
            (sceneStage[s] and STAGE_AMBIGUOUS) != 0) return
        sceneStage[s] = sceneStage[s] or SCENE_PRESENTED
        val linkedGl = sceneLinkedGlPtsUs[s]
        if (linkedGl >= 0L) {
            val g = slot(linkedGl)
            if (glKeys[g] == linkedGl && glOriginScenePtsUs[g] == scenePtsUs &&
                glCaptureGen[g] == captureGeneration &&
                (glStage[g] and (STAGE_AMBIGUOUS or STAGE_MUTED)) == 0) {
                glStage[g] = glStage[g] or SCENE_PRESENTED
                val linkedCodec = glLinkedCodecPtsUs[g]
                if (linkedCodec >= 0L) {
                    val c = slot(linkedCodec)
                    if (codecKeys[c] == linkedCodec && codecOriginGlPtsUs[c] == linkedGl &&
                        codecCaptureGen[c] == captureGeneration &&
                        (codecStage[c] and (STAGE_AMBIGUOUS or STAGE_MUTED)) == 0) {
                        codecStage[c] = codecStage[c] or SCENE_PRESENTED
                    }
                }
            }
        }
    }

    @Synchronized
    fun cancelSceneFrame(captureGeneration: Long, scenePtsNs: Long) {
        if (scenePtsNs <= 0L) return
        val scenePtsUs = scenePtsNs / 1_000L
        if (scenePtsUs <= 0L) return
        val s = slot(scenePtsUs)
        if (sceneKeys[s] == scenePtsUs && sceneCaptureGen[s] == captureGeneration) {
            poisonSceneSlot(s)
        }
    }

    private fun poisonSceneSlot(s: Int) {
        val scenePtsUs = sceneKeys[s]
        val linkedGl = sceneLinkedGlPtsUs[s]
        sceneStage[s] = STAGE_AMBIGUOUS
        sceneLinkedGlPtsUs[s] = -1L
        if (linkedGl >= 0L) {
            val g = slot(linkedGl)
            if (glKeys[g] == linkedGl && glOriginScenePtsUs[g] == scenePtsUs) {
                poisonGlSlot(g)
            }
        }
    }

    private fun poisonGlSlot(g: Int) {
        val glPtsUs = glKeys[g]
        val linkedCodec = glLinkedCodecPtsUs[g]
        glStage[g] = STAGE_AMBIGUOUS
        glLinkedCodecPtsUs[g] = -1L
        if (linkedCodec >= 0L) {
            val c = slot(linkedCodec)
            if (codecKeys[c] == linkedCodec && codecOriginGlPtsUs[c] == glPtsUs) {
                codecStage[c] = STAGE_AMBIGUOUS
            }
        }
    }

    @Synchronized
    override fun onGlStarted(glGeneration: Long) {
        if (retired || glGeneration <= 0L) return
        activeGlGeneration = glGeneration
        activeSurfaceGeneration = 0L
        lastLatchedSourcePtsUs = -1L
        lastOfferedGlPtsUs = -1L
        glAmbiguous = false
    }

    @Synchronized
    override fun onGlStopped(glGeneration: Long) {
        if (activeGlGeneration == glGeneration) {
            activeGlGeneration = 0L
            activeSurfaceGeneration = 0L
            lastLatchedSourcePtsUs = -1L
            lastOfferedGlPtsUs = -1L
            glAmbiguous = false
        }
    }

    @Synchronized
    override fun onEncoderSurfaceAttached(glGeneration: Long, surfaceGeneration: Long) {
        if (!retired && glGeneration > 0L && glGeneration == activeGlGeneration && surfaceGeneration > 0L) {
            activeSurfaceGeneration = surfaceGeneration
        }
    }

    @Synchronized
    override fun onEncoderSurfaceDetached(glGeneration: Long, surfaceGeneration: Long) {
        if (activeGlGeneration == glGeneration && activeSurfaceGeneration == surfaceGeneration) {
            activeSurfaceGeneration = 0L
        }
    }

    @Synchronized
    override fun onGlFrameOffered(
        glGeneration: Long,
        surfaceGeneration: Long,
        sourcePtsNs: Long,
        glPtsNs: Long,
        forced: Boolean
    ) {
        if (retired || glAmbiguous || glGeneration <= 0L || glGeneration != activeGlGeneration ||
            surfaceGeneration <= 0L || surfaceGeneration != activeSurfaceGeneration || glPtsNs < 0L) return
        val glPtsUs = glPtsNs / 1_000L
        val g = slot(glPtsUs)
        if (lastOfferedGlPtsUs >= 0L && glPtsUs <= lastOfferedGlPtsUs) {
            glAmbiguous = true
            if (glKeys[g] == glPtsUs) {
                poisonGlSlot(g)
            }
            return
        }
        lastOfferedGlPtsUs = glPtsUs
        if (sourcePtsNs <= 0L || activeCaptureGeneration <= 0L || captureAmbiguous) {
            glKeys[g] = glPtsUs
            glGen[g] = glGeneration
            glSurfGen[g] = surfaceGeneration
            glLinkedCodecPtsUs[g] = -1L
            glStage[g] = STAGE_AMBIGUOUS
            return
        }
        val sourcePtsUs = sourcePtsNs / 1_000L
        if (sourcePtsUs <= 0L) {
            glKeys[g] = glPtsUs
            glGen[g] = glGeneration
            glSurfGen[g] = surfaceGeneration
            glLinkedCodecPtsUs[g] = -1L
            glStage[g] = STAGE_AMBIGUOUS
            return
        }
        val s = slot(sourcePtsUs)
        if (sceneKeys[s] != sourcePtsUs || sceneCaptureGen[s] != activeCaptureGeneration ||
            (sceneStage[s] and (SCENE_OFFERED or SCENE_RENDERED)) != (SCENE_OFFERED or SCENE_RENDERED) ||
            (sceneStage[s] and STAGE_AMBIGUOUS) != 0) {
            glKeys[g] = glPtsUs
            glGen[g] = glGeneration
            glSurfGen[g] = surfaceGeneration
            glLinkedCodecPtsUs[g] = -1L
            glStage[g] = STAGE_AMBIGUOUS
            return
        }
        if (lastLatchedSourcePtsUs >= 0L && sourcePtsUs < lastLatchedSourcePtsUs) {
            glAmbiguous = true
            glKeys[g] = glPtsUs
            glGen[g] = glGeneration
            glSurfGen[g] = surfaceGeneration
            glLinkedCodecPtsUs[g] = -1L
            glStage[g] = STAGE_AMBIGUOUS
            return
        }
        lastLatchedSourcePtsUs = sourcePtsUs
        glKeys[g] = glPtsUs
        glGen[g] = glGeneration
        glSurfGen[g] = surfaceGeneration
        glCaptureGen[g] = activeCaptureGeneration
        glOriginScenePtsUs[g] = sourcePtsUs
        glCaptureSeq[g] = sceneCaptureSeq[s]
        glProducerPtsNs[g] = sceneProducerPtsNs[s]
        glCaptureAcquiredAtMs[g] = sceneCaptureAcquiredAtMs[s]
        glLinkedCodecPtsUs[g] = -1L
        glStage[g] = GL_OFFERED or (sceneStage[s] and SCENE_PRESENTED)
        sceneLinkedGlPtsUs[s] = glPtsUs
    }

    @Synchronized
    override fun onGlFramePresented(glGeneration: Long, surfaceGeneration: Long, glPtsNs: Long) {
        if (retired || glGeneration <= 0L || glGeneration != activeGlGeneration ||
            surfaceGeneration <= 0L || surfaceGeneration != activeSurfaceGeneration || glPtsNs < 0L) return
        val glPtsUs = glPtsNs / 1_000L
        val g = slot(glPtsUs)
        if (glKeys[g] != glPtsUs || glGen[g] != glGeneration || glSurfGen[g] != surfaceGeneration ||
            (glStage[g] and (STAGE_AMBIGUOUS or STAGE_MUTED)) != 0) return
        glStage[g] = glStage[g] or GL_PRESENTED
        val linkedCodec = glLinkedCodecPtsUs[g]
        if (linkedCodec >= 0L) {
            val c = slot(linkedCodec)
            if (codecKeys[c] == linkedCodec && codecOriginGlPtsUs[c] == glPtsUs &&
                codecGlGen[c] == glGeneration && codecSurfGen[c] == surfaceGeneration &&
                (codecStage[c] and (STAGE_AMBIGUOUS or STAGE_MUTED)) == 0) {
                codecStage[c] = codecStage[c] or GL_PRESENTED
            }
        }
    }

    @Synchronized
    override fun onGlFrameCancelled(glGeneration: Long, surfaceGeneration: Long, glPtsNs: Long) {
        if (glPtsNs < 0L) return
        val glPtsUs = glPtsNs / 1_000L
        val g = slot(glPtsUs)
        if (glKeys[g] == glPtsUs && glGen[g] == glGeneration && glSurfGen[g] == surfaceGeneration) {
            poisonGlSlot(g)
        }
    }

    @Synchronized
    override fun onGlFrameDropped(
        glGeneration: Long,
        surfaceGeneration: Long,
        sourcePtsNs: Long,
        glPtsNs: Long
    ) {
        if (retired || glGeneration <= 0L || glGeneration != activeGlGeneration) return
        if (sourcePtsNs > 0L && activeCaptureGeneration > 0L) {
            val sourcePtsUs = sourcePtsNs / 1_000L
            val s = slot(sourcePtsUs)
            if (sceneKeys[s] == sourcePtsUs && sceneCaptureGen[s] == activeCaptureGeneration) {
                if (lastLatchedSourcePtsUs >= 0L && sourcePtsUs < lastLatchedSourcePtsUs) {
                    glAmbiguous = true
                } else {
                    lastLatchedSourcePtsUs = sourcePtsUs
                }
            }
        }
    }

    @Synchronized
    override fun onGlFrameMuted(glGeneration: Long, surfaceGeneration: Long, glPtsNs: Long) {
        if (retired || glGeneration <= 0L || glGeneration != activeGlGeneration ||
            surfaceGeneration <= 0L || surfaceGeneration != activeSurfaceGeneration || glPtsNs < 0L) return
        val glPtsUs = glPtsNs / 1_000L
        val g = slot(glPtsUs)
        if (lastOfferedGlPtsUs >= 0L && glPtsUs <= lastOfferedGlPtsUs) {
            glAmbiguous = true
            if (glKeys[g] == glPtsUs) poisonGlSlot(g)
            return
        }
        lastOfferedGlPtsUs = glPtsUs
        glKeys[g] = glPtsUs
        glGen[g] = glGeneration
        glSurfGen[g] = surfaceGeneration
        glLinkedCodecPtsUs[g] = -1L
        glStage[g] = STAGE_MUTED
    }

    @Synchronized
    override fun onEncoderStarted(encoderGeneration: Long, surfaceMode: Boolean, resetTs: Boolean) {
        if (retired || encoderGeneration <= 0L) return
        activeEncoderGeneration = encoderGeneration
        encoderSurfaceMode = surfaceMode
        lastEncodedRawPtsUs = -1L
        lastEncodedCodecPtsUs = -1L
        lastEncodedAtMs = -1L
        codecAmbiguous = !surfaceMode
    }

    @Synchronized
    override fun onEncoderStopped(encoderGeneration: Long) {
        if (activeEncoderGeneration == encoderGeneration) {
            activeEncoderGeneration = 0L
            encoderSurfaceMode = false
            lastEncodedRawPtsUs = -1L
            lastEncodedCodecPtsUs = -1L
            lastEncodedAtMs = -1L
            codecAmbiguous = false
        }
    }

    @Synchronized
    override fun onEncoderReset(previousGeneration: Long, newGeneration: Long) {
        if (retired) return
        if (newGeneration <= 0L || newGeneration <= previousGeneration) {
            codecAmbiguous = true
        }
    }

    @Synchronized
    override fun onCodecFrameEncoded(
        encoderGeneration: Long,
        rawInputPtsUs: Long,
        rebasedOutputPtsUs: Long,
        flags: Int,
        size: Int
    ) {
        if (retired || codecAmbiguous || !encoderSurfaceMode || encoderGeneration <= 0L ||
            encoderGeneration != activeEncoderGeneration || size <= 0) return
        val nowMs = socketClockMs()
        if (rawInputPtsUs < 0L || rebasedOutputPtsUs < 0L || nowMs < 0L ||
            (lastEncodedRawPtsUs >= 0L && rawInputPtsUs <= lastEncodedRawPtsUs) ||
            (lastEncodedCodecPtsUs >= 0L && rebasedOutputPtsUs <= lastEncodedCodecPtsUs) ||
            (lastEncodedAtMs >= 0L && nowMs < lastEncodedAtMs)) {
            codecAmbiguous = true
            return
        }
        lastEncodedRawPtsUs = rawInputPtsUs
        lastEncodedCodecPtsUs = rebasedOutputPtsUs
        lastEncodedAtMs = nowMs
        val g = slot(rawInputPtsUs)
        val c = slot(rebasedOutputPtsUs)
        if (activeGlGeneration <= 0L || activeSurfaceGeneration <= 0L || activeCaptureGeneration <= 0L ||
            glAmbiguous || captureAmbiguous || glKeys[g] != rawInputPtsUs ||
            glGen[g] != activeGlGeneration || glSurfGen[g] != activeSurfaceGeneration ||
            glCaptureGen[g] != activeCaptureGeneration ||
            (glStage[g] and GL_OFFERED) == 0 ||
            (glStage[g] and (STAGE_AMBIGUOUS or STAGE_MUTED)) != 0) {
            codecKeys[c] = rebasedOutputPtsUs
            codecEncoderGen[c] = encoderGeneration
            codecStage[c] = if (glKeys[g] == rawInputPtsUs && (glStage[g] and STAGE_MUTED) != 0) STAGE_MUTED else STAGE_AMBIGUOUS
            return
        }
        codecKeys[c] = rebasedOutputPtsUs
        codecEncoderGen[c] = encoderGeneration
        codecGlGen[c] = activeGlGeneration
        codecSurfGen[c] = activeSurfaceGeneration
        codecCaptureGen[c] = activeCaptureGeneration
        codecOriginScenePtsUs[c] = glOriginScenePtsUs[g]
        codecOriginGlPtsUs[c] = rawInputPtsUs
        codecCaptureSeq[c] = glCaptureSeq[g]
        codecProducerPtsNs[c] = glProducerPtsNs[g]
        codecCaptureAcquiredAtMs[c] = glCaptureAcquiredAtMs[g]
        codecEncodedAtMs[c] = nowMs
        codecStage[c] = CODEC_ENCODED or (glStage[g] and (SCENE_PRESENTED or GL_PRESENTED))
        glLinkedCodecPtsUs[g] = rebasedOutputPtsUs
    }

    @Synchronized
    override fun onCodecFrameRejected(
        encoderGeneration: Long,
        rawInputPtsUs: Long,
        rebasedOutputPtsUs: Long
    ) {
        if (encoderGeneration == activeEncoderGeneration) {
            codecAmbiguous = true
        }
    }

    @Synchronized
    override fun onCodecFrameUnlinked(encoderGeneration: Long, rebasedOutputPtsUs: Long) {
        if (encoderGeneration == activeEncoderGeneration) {
            codecAmbiguous = true
        }
    }

    @Synchronized
    fun match(
        slot: Int,
        destinationId: String,
        stats: DeliveryStats.Snapshot?,
        nowSocketMs: Long
    ): VideoFrameLineage.Match? {
        if (retired || codecAmbiguous || glAmbiguous || captureAmbiguous || !encoderSurfaceMode ||
            activeCaptureGeneration <= 0L || activeGlGeneration <= 0L ||
            activeSurfaceGeneration <= 0L || activeEncoderGeneration <= 0L ||
            slot < 0 || destinationId.isBlank() || stats == null ||
            stats.generation <= 0L || stats.failure != null ||
            stats.event != DeliveryStats.Event.PUBLISH_ACCEPTED ||
            stats.eventMs < 0L || nowSocketMs < stats.eventMs) return null
        val ptsUs = stats.lastVideoMediaPtsUs ?: return null
        val writeAtMs = stats.lastVideoMediaMs ?: return null
        if (ptsUs < 0L || writeAtMs < 0L || nowSocketMs < writeAtMs || nowSocketMs - writeAtMs >= 10_000L) return null
        val c = slot(ptsUs)
        if (codecKeys[c] != ptsUs ||
            codecEncoderGen[c] != activeEncoderGeneration ||
            codecGlGen[c] != activeGlGeneration ||
            codecSurfGen[c] != activeSurfaceGeneration ||
            codecCaptureGen[c] != activeCaptureGeneration ||
            codecStage[c] != COMPLETE) return null
        val encodedAt = codecEncodedAtMs[c]
        if (encodedAt <= stats.eventMs || encodedAt > writeAtMs || nowSocketMs - encodedAt >= 10_000L) return null
        val seq = codecCaptureSeq[c]
        val captureAt = codecCaptureAcquiredAtMs[c].takeIf { seq > 0L }
        if (captureAt != null && (captureAt < 0L || captureAt > encodedAt || nowSocketMs - captureAt >= 10_000L)) return null
        return VideoFrameLineage.Match(
            sessionId = sessionId,
            encoderGroupId = "shared",
            destinationId = destinationId,
            captureGeneration = activeCaptureGeneration,
            captureSequence = seq.takeIf { it > 0L },
            producerTimestampNs = codecProducerPtsNs[c].takeIf { seq > 0L && it >= 0L },
            codecPtsUs = ptsUs,
            transportGeneration = stats.generation,
            senderGeneration = stats.generation,
            socketWriteAtMs = writeAtMs,
            captureAcquiredAtMs = captureAt,
            encodedAtMs = encodedAt
        )
    }

    @Synchronized
    fun retire() {
        retired = true
        activeCaptureOwner = null
        activeCaptureGeneration = 0L
        activeGlGeneration = 0L
        activeSurfaceGeneration = 0L
        activeEncoderGeneration = 0L
        encoderSurfaceMode = false
    }

    private companion object {
        const val SCENE_OFFERED = 1
        const val SCENE_RENDERED = 2
        const val SCENE_PRESENTED = 4
        const val GL_OFFERED = 8
        const val GL_PRESENTED = 16
        const val CODEC_ENCODED = 32
        const val STAGE_AMBIGUOUS = 64
        const val STAGE_MUTED = 128
        const val COMPLETE = SCENE_PRESENTED or GL_PRESENTED or CODEC_ENCODED
    }
}
