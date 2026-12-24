package com.jubersaleem.mobilegamingstreamer.sceneengine

/** Opt-in, in-process probe. Fixed stage names/lanes and bounded samples; never records
 * scene names, endpoints, keys, account data or pixels. No frame-loop logging or IO.
 * Durations are wall time (including blocking), not CPU time. Capture age and PTS
 * deltas must be supplied explicitly from compatible clocks by each caller.
 */
object VideoPipelineProbe {
    enum class Stage {
        PROJECTION_ACTIVE, PROJECTION_STOPPED, VIRTUAL_DISPLAY_ATTACHED, VIRTUAL_DISPLAY_RELEASED,
        CAPTURE_SURFACE_REPLACED, CAPTURE_WAIT, SHARED_SOURCE_TICK, AUDIO_PCM_OUTPUT, AUDIO_ENCODED, CAPTURE_ARRIVAL, SCENE_SOURCE, CAPTURE_ACQUIRE, CAPTURE_COPY, CAPTURE_PUBLISH, CAPTURE_THROTTLED,
        SCENE_PREPARE, SCENE_DRAW, SURFACE_ACQUIRE, SURFACE_RECORD, SURFACE_POST, SCENE_BUFFER_READY, TEXTURE_UPLOAD, SCENE_LATCH,
        SCENE_SAMPLE, SCENE_SAMPLE_FRESH, SCENE_SAMPLE_REPEAT, EGL_BIND, EGL_TIMESTAMP,
        RENDER_WAIT, GPU_PRODUCER_WAIT, GPU_COMPLETION_WAIT, GPU_FINISH_FALLBACK, EGL_PRESENT, ENCODER_BACKPRESSURED, ENCODER_STALE, ENCODER_INPUT, ENCODER_DRAIN_WAIT, ENCODED_VIDEO,
        TRANSPORT_ENQUEUE, TRANSPORT_WITHHELD, TRANSPORT_DROP, STAGE_ERROR
    }
    enum class Resource { IMAGE_READER, VIRTUAL_DISPLAY, CAPTURE_PRODUCER, SHARED_RENDER_WORKER, DUAL_RENDER_WORKER, ENCODER_PRESENT_WORKER }
    private const val CAPACITY = 4096
    private const val WINDOW_NS = 5_000_000_000L
    private class Samples(val epoch: Long) {
        val time = LongArray(CAPACITY)
        val duration = LongArray(CAPACITY)
        val age = LongArray(CAPACITY) { -1 }
        val delta = LongArray(CAPACITY) { -1 }
        val queue = IntArray(CAPACITY) { -1 }
        val bytes = LongArray(CAPACITY)
        var head = 0
        var size = 0
        var lastPts = -1L
        var backwards = 0L
        var total = 0L
        fun frozen(): Samples = Samples(epoch).also { copy ->
            time.copyInto(copy.time); duration.copyInto(copy.duration)
            age.copyInto(copy.age); delta.copyInto(copy.delta)
            queue.copyInto(copy.queue); bytes.copyInto(copy.bytes)
            copy.head = head; copy.size = size; copy.lastPts = lastPts; copy.backwards = backwards; copy.total = total
        }
    }
    data class Summary(
        val stage: Stage, val lane: Int, val events: Int, val fps: Double,
        val avgMs: Double?, val p95Ms: Double?, val maxMs: Double?,
        val ageP95Ms: Double?, val ptsDeltaP95Ms: Double?,
        val p50Ms: Double?, val p99Ms: Double?,
        val queueMax: Int?, val allocationBytes: Long, val nonIncreasingPtsTotal: Long,
        val lastPtsNs: Long?, val truncated: Boolean,
        val lastEventNs: Long, val silentMs: Long, val totalEvents: Long,
        val windowSeconds: Int, val intervalMeanMs: Double?, val intervalJitterMs: Double?
    )
    @Volatile var enabled: Boolean = false
        private set
    private val lock = Any()
    private var epoch = 0L
    @Volatile var captureGeneration: Long = 0L
        private set
    /**
     * Session/encoder-generation-bound codec identity evidence from real codec
     * callbacks. A generation change or [configure] clears it so a new session
     * never inherits a previous session's MIME, codec name or parameter-set type.
     * Diagnostics-only, never used to render, encode or configure transport.
     */
    data class CodecIdentityEvidence(
        val generation: Long,
        val formatMime: String? = null,
        val formatWidth: Int = -1,
        val formatHeight: Int = -1,
        val formatCodecName: String? = null,
        val parameterSetCodec: String? = null
    ) {
        fun forGeneration(expected: Long): CodecIdentityEvidence? =
            takeIf { generation == expected && expected > 0L }
        val verifiedCodec: String? get() = when (formatMime?.lowercase()) {
            "video/avc" -> "avc"
            "video/hevc" -> "hevc"
            else -> parameterSetCodec
        }
    }

    /**
     * Single owner-scoped codec evidence registry shared by classic StreamBase,
     * DisplayBase and every dual-output encoder owner. One monotonic generation
     * allocator; never a second global mutable "current codec" record.
     */
    private const val CLASSIC_OWNER = "classic"
    private const val MAX_OWNERS = 24
    private val ownerIdentities = LinkedHashMap<String, CodecIdentityEvidence>()
    /** Monotonic source of unique, positive codec-identity generations; never reused. */
    private var nextCodecGeneration = 0L

    /** All owner registry + allocator mutations share the single `lock` monitor. */
    fun newCodecGeneration(): Long = synchronized(lock) {
        nextCodecGeneration += 1L
        nextCodecGeneration
    }

    /** Begin a fresh generation for one owner, clearing ONLY that owner's evidence. */
    @JvmStatic
    fun beginOwnerCodecGeneration(ownerId: String): Long = synchronized(lock) {
        require(ownerId.isNotBlank())
        nextCodecGeneration += 1L
        val gen = nextCodecGeneration
        ownerIdentities[ownerId] = CodecIdentityEvidence(generation = gen)
        pruneOwnersLocked(ownerId)
        gen
    }

    fun ownerCodecGeneration(ownerId: String): Long = synchronized(lock) {
        ownerIdentities[ownerId]?.generation ?: 0L
    }

    @JvmStatic
    fun ownerCodecEvidence(ownerId: String, generation: Long): CodecIdentityEvidence? = synchronized(lock) {
        ownerIdentities[ownerId]?.takeIf { generation > 0L && it.generation == generation }
    }

    @JvmStatic
    fun clearOwnerCodecEvidence(ownerId: String) = synchronized(lock) {
        ownerIdentities.remove(ownerId)
    }

    @JvmStatic
    fun recordOwnerVideoFormat(ownerId: String, generation: Long, mime: String?,
                               width: Int = -1, height: Int = -1,
                               codecName: String? = null) = synchronized(lock) {
        if (generation <= 0L) return@synchronized
        val current = ownerIdentities[ownerId] ?: return@synchronized
        if (current.generation != generation) return@synchronized // retired encoder generation
        ownerIdentities[ownerId] = current.copy(
            formatMime = mime?.takeIf { it.equals("video/avc", true) || it.equals("video/hevc", true) },
            formatWidth = width, formatHeight = height, formatCodecName = codecName
        )
    }

    @JvmStatic
    fun recordOwnerParameterSetCodec(ownerId: String, generation: Long, codec: String) = synchronized(lock) {
        if (generation <= 0L) return@synchronized
        val normalized = codec.lowercase().takeIf { it == "avc" || it == "hevc" } ?: return@synchronized
        val current = ownerIdentities[ownerId] ?: return@synchronized
        if (current.generation != generation) return@synchronized // retired encoder generation
        ownerIdentities[ownerId] = current.copy(parameterSetCodec = normalized)
    }

    private fun pruneOwnersLocked(keep: String) {
        while (ownerIdentities.size > MAX_OWNERS) {
            val oldest = ownerIdentities.keys.firstOrNull { it != keep } ?: return
            ownerIdentities.remove(oldest)
        }
    }

    /** Classic single-owner compatibility accessors over the same registry. */
    fun codecIdentityFor(generation: Long): CodecIdentityEvidence? =
        ownerCodecEvidence(CLASSIC_OWNER, generation)
    fun currentCodecGeneration(): Long = ownerCodecGeneration(CLASSIC_OWNER)

    fun captureStarted(generation: Long) {
        require(generation > 0L)
        synchronized(lock) {
            nextCodecGeneration = maxOf(nextCodecGeneration, generation)
            ownerIdentities[CLASSIC_OWNER] = CodecIdentityEvidence(generation = generation)
            pruneOwnersLocked(CLASSIC_OWNER)
        }
    }

    /** Begin a fresh classic generation, clearing only classic evidence. */
    fun beginCodecGeneration(generation: Long) {
        require(generation > 0L)
        synchronized(lock) {
            nextCodecGeneration = maxOf(nextCodecGeneration, generation)
            ownerIdentities[CLASSIC_OWNER] = CodecIdentityEvidence(generation = generation)
            pruneOwnersLocked(CLASSIC_OWNER)
        }
    }

    /** Clear one owner's evidence, or the classic owner when no owner is given. */
    @JvmOverloads fun clearCodecIdentity(ownerId: String = CLASSIC_OWNER) = synchronized(lock) {
        ownerIdentities.remove(ownerId)
    }

    fun recordVideoFormat(generation: Long, mime: String?, width: Int = -1, height: Int = -1,
                          codecName: String? = null) =
        recordOwnerVideoFormat(CLASSIC_OWNER, generation, mime, width, height, codecName)

    fun recordObservedParameterSetCodec(generation: Long, codec: String) =
        recordOwnerParameterSetCodec(CLASSIC_OWNER, generation, codec)
    private val samples = arrayOfNulls<Samples>(Stage.entries.size * 4)
    private val resources = IntArray(Resource.entries.size)

    /** ADB dump / report sampling toggle. Never touches live codec evidence. */
    fun configure(enable: Boolean) = synchronized(lock) {
        enabled = false
        samples.fill(null)
        epoch = System.nanoTime()
        enabled = enable
    }
    fun start(): Long = if (enabled) System.nanoTime() else 0L

    /** Resource counts remain live even when sample collection is off. */
    fun resource(resource: Resource, change: Int) = synchronized(lock) {
        resources[resource.ordinal] += change
    }
    fun resourceCounts(): Map<Resource, Int> = synchronized(lock) {
        Resource.entries.associateWith { resources[it.ordinal] }
    }

    fun record(stage: Stage, startedNs: Long = 0L, lane: Int = 0,
        ageNs: Long = -1L, ptsNs: Long = -1L, queue: Int = -1, allocationBytes: Long = 0L, atNs: Long = -1L) {
        if (!enabled) return
        require(lane in 0..3)
        val now = if (atNs >= 0L) atNs else System.nanoTime()
        synchronized(lock) {
            if (!enabled) return
            val slot = stage.ordinal * 4 + lane
            val s = samples[slot] ?: Samples(epoch).also { samples[slot] = it }
            val i = s.head
            s.time[i] = now
            s.total++
            s.duration[i] = if (startedNs > 0) (now - startedNs).coerceAtLeast(0) else -1L
            s.age[i] = ageNs
            s.queue[i] = queue
            s.bytes[i] = allocationBytes
            s.delta[i] = if (ptsNs >= 0 && s.lastPts >= 0) ptsNs - s.lastPts else -1L
            if (ptsNs >= 0) {
                if (s.lastPts >= 0 && ptsNs <= s.lastPts) s.backwards++
                s.lastPts = ptsNs
            }
            s.head = (i + 1) % CAPACITY
            s.size = minOf(s.size + 1, CAPACITY)
        }
    }

    fun snapshot(nowNs: Long = System.nanoTime(), windowSeconds: Int = 5): List<Summary> {
        // Copy bounded rings under the lock; sorting/report formatting must not
        // hold the capture/render workers behind a diagnostic percentile pass.
        val frozen = synchronized(lock) { samples.map { it?.frozen() } }
        require(windowSeconds == 5 || windowSeconds == 30)
        val windowNs = windowSeconds * 1_000_000_000L
        val now = nowNs
        return frozen.mapIndexedNotNull { slot, s ->
            if (s == null) return@mapIndexedNotNull null
            val indices = (0 until s.size).filter { now - s.time[it] in 0 until windowNs }
            fun values(array: LongArray) = indices.map { array[it] }.filter { it >= 0 }.sorted()
            fun percentile(values: List<Long>, percent: Int = 95): Double? = if (values.isEmpty()) null
                else values[((values.size * percent + 99) / 100 - 1).coerceIn(0, values.lastIndex)] / 1e6
            val durations = values(s.duration)
            val queues = indices.map { s.queue[it] }.filter { it >= 0 }
            val truncated = s.size == CAPACITY && now - s.time[s.head] < windowNs
            val from = if (truncated) s.time[s.head] else maxOf(s.epoch, now - windowNs)
            val span = (now - from).coerceAtLeast(1) / 1e9
            val times = indices.map { s.time[it] }.sorted()
            val intervals = times.zipWithNext { a, b -> (b - a) / 1e6 }
            val mean = intervals.takeIf { it.isNotEmpty() }?.average()
            val jitter = mean?.let { m -> kotlin.math.sqrt(intervals.map { (it - m) * (it - m) }.average()) }
            Summary(Stage.entries[slot / 4], slot % 4, indices.size, indices.size / span,
                durations.takeIf { it.isNotEmpty() }?.average()?.div(1e6), percentile(durations),
                durations.lastOrNull()?.div(1e6), percentile(values(s.age)), percentile(values(s.delta)),
                percentile(durations, 50), percentile(durations, 99),
                queues.maxOrNull(), indices.sumOf { s.bytes[it] }, s.backwards, s.lastPts.takeIf { it >= 0 }, truncated,
                s.time[(s.head + CAPACITY - 1) % CAPACITY],
                ((now - s.time[(s.head + CAPACITY - 1) % CAPACITY]).coerceAtLeast(0) / 1_000_000), s.total, windowSeconds, mean, jitter)
        }
    }

    /** Called only on explicit diagnostic request, never from capture/render workers. */
    fun report(): String = buildString {
        appendLine("video-pipeline-probe enabled=$enabled windowSeconds=5 capacityPerStageLane=$CAPACITY")
        appendLine("lanes: 0=shared/capture, 1=first independent output, 2=second independent output")
        appendLine("eventRate is NOT interchangeable across stages; unavailable metrics are null")
        appendLine("resources=${resourceCounts()}")
        snapshot().forEach { appendLine(it) }
        appendLine("allocationBytes counts explicit sampled bitmap allocations only; not total heap/GC")
        appendLine("capture throttles exclude ImageReader's unobservable acquireLatestImage replacement count")
        appendLine("encoderInput=successful independent EGL swap; shared library encoder-input FPS/drain wait unavailable here")
        appendLine("surfacePost=source post, NOT shared encoder-input proof; enqueue!=socket delivery")
        appendLine("drainWait includes expected dequeue idle timeout, not codec processing latency")
    }
}
