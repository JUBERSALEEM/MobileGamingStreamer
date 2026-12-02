package com.arcstream.studio.engine

import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** A destination-specific encoder/publisher request. Credentials are supplied by the caller and never retained here. */
data class OutputRequest(
    val outputId: String,
    val destinationId: String,
    val configId: String,
    val collectionId: String?,
    val broadcastSessionId: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrateKbps: Int
) {
    init {
        require(outputId.isNotBlank() && destinationId.isNotBlank() && configId.isNotBlank())
        require(broadcastSessionId.isNotBlank())
        require(width > 0 && height > 0 && fps > 0 && bitrateKbps > 0)
    }
}

enum class OutputPhase {
    STOPPED, PREPARING, CONNECTING, HANDSHAKING, PUBLISHING, LIVE, DEGRADED, RECONNECTING, STOPPING, FAILED
}

/**
 * What one output measured, scoped to its **current** RTMP connection.
 *
 * Every value is a count of something that actually happened in the media engine: frames composed into an encoder
 * surface, access units the codec produced, complete media messages a socket accepted. A reconnect starts these at
 * zero again on purpose — LIVE evidence must come from the connection that is being called live, not from a
 * previous one that died.
 */
data class OutputCounters(
    val sourceFrames: Long = 0L,
    val encodedFrames: Long = 0L,
    val writtenVideoFrames: Long = 0L,
    val audioFrames: Long = 0L,
    val mediaBytes: Long = 0L,
    val transportBytes: Long = 0L,
    val droppedFrames: Long = 0L,
    /** Measured composed-frame rate over the engine's own sampling window; -1 when it has not measured one. */
    val renderedFps: Double = -1.0,
    /** Milliseconds since this connection carried a picture; -1 when unknown. */
    val silenceMs: Long = -1L,
    /** Monotonic time of the last completed video media write; -1 when this connection never carried one. */
    val lastMediaWriteElapsedMillis: Long = -1L,
    val audioState: String = "not requested",
    val audioError: String? = null
) {
    operator fun plus(other: OutputCounters) = OutputCounters(
        sourceFrames = sourceFrames + other.sourceFrames,
        encodedFrames = encodedFrames + other.encodedFrames,
        writtenVideoFrames = writtenVideoFrames + other.writtenVideoFrames,
        audioFrames = audioFrames + other.audioFrames,
        mediaBytes = mediaBytes + other.mediaBytes,
        transportBytes = transportBytes + other.transportBytes,
        droppedFrames = droppedFrames + other.droppedFrames,
        renderedFps = other.renderedFps,
        silenceMs = other.silenceMs,
        lastMediaWriteElapsedMillis = maxOf(lastMediaWriteElapsedMillis, other.lastMediaWriteElapsedMillis),
        audioState = other.audioState,
        audioError = other.audioError ?: audioError
    )

    companion object {
        val ZERO = OutputCounters()
    }
}

data class OutputSessionSnapshot(
    val outputId: String,
    val destinationId: String,
    val configId: String,
    val broadcastSessionId: String,
    val connectionId: String?,
    val encoderId: String?,
    val generation: Long,
    val phase: OutputPhase,
    val reconnectAttempts: Int = 0,
    val lastError: String? = null,
    /** Cumulative for this output session, across every reconnect of this generation. */
    val sourceFrames: Long = 0,
    val encodedFrames: Long = 0,
    val writtenVideoFrames: Long = 0,
    val audioFrames: Long = 0,
    val mediaBytes: Long = 0,
    val transportBytes: Long = 0,
    val droppedFrames: Long = 0,
    /** Evidence from the connection that is currently up; reset by every reconnect. */
    val connectionEncodedFrames: Long = 0,
    val connectionWrittenVideoFrames: Long = 0,
    val renderedFps: Double = -1.0,
    val silenceMs: Long = -1L,
    val lastMediaWriteElapsedMillis: Long = -1L,
    val audioState: String = "not requested",
    val audioError: String? = null,
    val resourcesReleased: Boolean = true,
    val serverPublishAccepted: Boolean = false
)

/** Implemented by the media engine; each created runner must own its own codec and RTMP connection. */
interface OutputRunner {
    /**
     * Runs this output until it is stopped or its bounded recovery is exhausted.
     *
     * Called on the manager's executor and expected to block: the caller owns one thread per output, which is what
     * keeps a destination's reconnect backoff from delaying another destination's frames.
     */
    fun start(request: OutputRequest, identity: OutputSessionSnapshot, observer: Observer)
    fun stop()

    interface Observer {
        fun onPhase(generation: Long, phase: OutputPhase)
        fun onPublishAccepted(generation: Long)
        fun onCounters(generation: Long, counters: OutputCounters)
        /** The runner gave up on a connection and is establishing a new one; per-connection evidence resets. */
        fun onReconnectStarted(generation: Long, attempt: Int)
        fun onFailure(generation: Long, message: String)
        fun onResourcesReleased(generation: Long)
    }
}

fun interface OutputRunnerFactory {
    fun create(outputId: String): OutputRunner
}

/**
 * Concurrency-safe manager for independent output lifetimes. Failures and stale callbacks are scoped to an output
 * generation. It deliberately does not manufacture LIVE: an OutputRunner may report LIVE only after its own
 * publish-acceptance and transmitted-media checks have passed.
 *
 * This is the Option C control plane. Concrete runners own a per-output pipeline, so one destination's socket,
 * encoder and reconnect loop are never shared with another's.
 */
class OutputSessionManager(
    private val maxConcurrentOutputs: Int,
    private val runnerFactory: OutputRunnerFactory,
    private val executor: Executor = Executors.newCachedThreadPool { task ->
        Thread(task, "arcstream-output").apply { isDaemon = true }
    },
    private val newId: () -> String = { UUID.randomUUID().toString() },
    /** Invoked outside the manager lock after every state change, so a UI board can republish. */
    private val onChanged: () -> Unit = {}
) {
    private data class Entry(
        val request: OutputRequest,
        var snapshot: OutputSessionSnapshot,
        var runner: OutputRunner,
        var stopRequested: Boolean = false,
        /** Counters already banked from connections that ended within this output session. */
        var counterBase: OutputCounters = OutputCounters.ZERO,
        /** The current connection's last reported counters, so a reconnect can bank them exactly once. */
        var lastConnection: OutputCounters = OutputCounters.ZERO
    )

    private val entries = linkedMapOf<String, Entry>()

    @Synchronized
    fun snapshots(): List<OutputSessionSnapshot> = entries.values.map { it.snapshot }

    @Synchronized
    fun snapshot(outputId: String): OutputSessionSnapshot? = entries[outputId]?.snapshot

    @Synchronized
    fun activeDestinations(): Set<String> =
        entries.values.filter { !it.snapshot.resourcesReleased }.map { it.snapshot.destinationId }.toSet()

    /** Outputs whose resources are still held — the number that counts against a device capacity budget. */
    @Synchronized
    fun activeCount(): Int = entries.values.count { !it.snapshot.resourcesReleased }

    fun start(request: OutputRequest): OutputSessionSnapshot {
        val (snapshot, runner) = synchronized(this) {
            require(maxConcurrentOutputs > 0) { "device output capacity must be positive" }
            val current = entries[request.outputId]
            require(current == null || (current.snapshot.phase in setOf(OutputPhase.STOPPED, OutputPhase.FAILED) && current.snapshot.resourcesReleased)) {
                "output ${request.outputId} already has an active session or resources are still releasing"
            }
            val active = entries.values.count { !it.snapshot.resourcesReleased }
            require(active < maxConcurrentOutputs) { "device output capacity exceeded ($maxConcurrentOutputs)" }
            val generation = (current?.snapshot?.generation ?: 0L) + 1L
            val created = OutputSessionSnapshot(
                outputId = request.outputId,
                destinationId = request.destinationId,
                configId = request.configId,
                broadcastSessionId = request.broadcastSessionId,
                connectionId = newId(),
                encoderId = newId(),
                generation = generation,
                phase = OutputPhase.PREPARING,
                resourcesReleased = false
            )
            val createdRunner = runnerFactory.create(request.outputId)
            entries[request.outputId] = Entry(request, created, createdRunner)
            created to createdRunner
        }
        onChanged()
        executor.execute {
            try {
                runner.start(request, snapshot, observerFor(request.outputId))
            } catch (error: Throwable) {
                fail(request.outputId, snapshot.generation, error.message ?: error.javaClass.simpleName)
                onChanged()
                terminateRunner(request.outputId, snapshot.generation)
            }
        }
        return snapshot
    }

    fun stop(outputId: String): Boolean {
        val generation = synchronized(this) {
            val entry = entries[outputId] ?: return@synchronized null
            if (entry.snapshot.phase in setOf(OutputPhase.STOPPED, OutputPhase.FAILED, OutputPhase.STOPPING)) {
                return@synchronized null
            }
            entry.stopRequested = true
            entry.snapshot = entry.snapshot.copy(phase = OutputPhase.STOPPING)
            entry.snapshot.generation
        } ?: return false
        onChanged()
        terminateRunner(outputId, generation)
        return true
    }

    fun retry(request: OutputRequest): OutputSessionSnapshot {
        synchronized(this) {
            val existing = entries[request.outputId]
            require(existing == null || existing.snapshot.phase in setOf(OutputPhase.FAILED, OutputPhase.STOPPED)) {
                "stop the current output session before retrying"
            }
        }
        return start(request)
    }

    fun stopAll(): Int {
        val ids = synchronized(this) {
            entries.values.filter { it.snapshot.phase !in setOf(OutputPhase.STOPPED, OutputPhase.FAILED) }
                .map { it.snapshot.outputId }
        }
        return ids.count(::stop)
    }

    /** Releases every runner and forgets every session. Used when the service itself is ending. */
    fun shutdown(): Int {
        val stopped = stopAll()
        synchronized(this) { entries.clear() }
        onChanged()
        return stopped
    }

    private fun observerFor(outputId: String) = object : OutputRunner.Observer {
        override fun onPhase(generation: Long, phase: OutputPhase) {
            val rejection = synchronized(this@OutputSessionManager) {
                val entry = current(outputId, generation) ?: return
                if (entry.stopRequested || entry.snapshot.phase in setOf(OutputPhase.FAILED, OutputPhase.STOPPED) ||
                    phase in setOf(OutputPhase.STOPPING, OutputPhase.STOPPED)) return
                // LIVE is not a phase a runner may assert; it is earned from evidence this manager has itself
                // recorded for the connection that is currently up. Counters from a connection that already died
                // were banked and cleared by [onReconnectStarted], so they cannot promote a new one.
                val liveEvidenceValid = phase != OutputPhase.LIVE ||
                    (entry.snapshot.serverPublishAccepted &&
                        hasStartupMediaEvidence(entry.snapshot.connectionEncodedFrames) &&
                        hasStartupMediaEvidence(entry.snapshot.connectionWrittenVideoFrames))
                if (!liveEvidenceValid) {
                    entry.snapshot = entry.snapshot.copy(
                        phase = OutputPhase.FAILED,
                        lastError = "LIVE rejected: server publish acceptance and three encoded video socket writes on the current connection are required"
                    )
                    "LIVE rejected: server publish acceptance and three encoded video socket writes on the current connection are required"
                } else if (!canTransition(entry.snapshot.phase, phase)) {
                    val message = "illegal output transition ${entry.snapshot.phase} → $phase"
                    entry.snapshot = entry.snapshot.copy(phase = OutputPhase.FAILED, lastError = message)
                    message
                } else {
                    entry.snapshot = entry.snapshot.copy(phase = phase)
                    null
                }
            }
            onChanged()
            if (rejection != null) terminateRunner(outputId, generation)
        }

        override fun onPublishAccepted(generation: Long) {
            val changed = synchronized(this@OutputSessionManager) {
                val entry = current(outputId, generation) ?: return
                if (entry.stopRequested || entry.snapshot.phase != OutputPhase.PUBLISHING) return
                entry.snapshot = entry.snapshot.copy(serverPublishAccepted = true)
                true
            }
            if (changed) onChanged()
        }

        override fun onCounters(generation: Long, counters: OutputCounters) {
            val changed = synchronized(this@OutputSessionManager) {
                val entry = current(outputId, generation) ?: return
                if (entry.stopRequested || entry.snapshot.phase in setOf(OutputPhase.FAILED, OutputPhase.STOPPED)) return
                entry.lastConnection = counters
                val totals = entry.counterBase + counters
                entry.snapshot = entry.snapshot.copy(
                    sourceFrames = totals.sourceFrames,
                    encodedFrames = totals.encodedFrames,
                    writtenVideoFrames = totals.writtenVideoFrames,
                    audioFrames = totals.audioFrames,
                    mediaBytes = totals.mediaBytes,
                    transportBytes = totals.transportBytes,
                    droppedFrames = totals.droppedFrames,
                    connectionEncodedFrames = counters.encodedFrames,
                    connectionWrittenVideoFrames = counters.writtenVideoFrames,
                    renderedFps = counters.renderedFps,
                    silenceMs = counters.silenceMs,
                    lastMediaWriteElapsedMillis = counters.lastMediaWriteElapsedMillis,
                    audioState = counters.audioState,
                    audioError = counters.audioError
                )
                true
            }
            if (changed) onChanged()
        }

        override fun onReconnectStarted(generation: Long, attempt: Int) {
            val changed = synchronized(this@OutputSessionManager) {
                val entry = current(outputId, generation) ?: return
                if (entry.stopRequested ||
                    entry.snapshot.phase in setOf(OutputPhase.FAILED, OutputPhase.STOPPED, OutputPhase.STOPPING)) return
                // Bank the dead connection's totals, then clear the evidence the LIVE gate reads. Without this a
                // reconnect could be promoted to LIVE on frames the previous socket wrote.
                entry.counterBase = entry.counterBase + entry.lastConnection
                entry.lastConnection = OutputCounters.ZERO
                entry.snapshot = entry.snapshot.copy(
                    phase = OutputPhase.RECONNECTING,
                    reconnectAttempts = maxOf(entry.snapshot.reconnectAttempts, attempt),
                    serverPublishAccepted = false,
                    connectionEncodedFrames = 0L,
                    connectionWrittenVideoFrames = 0L,
                    silenceMs = -1L,
                    renderedFps = -1.0
                )
                true
            }
            if (changed) onChanged()
        }

        override fun onFailure(generation: Long, message: String) {
            val entry = synchronized(this@OutputSessionManager) {
                current(outputId, generation)?.also { fail(outputId, generation, message) }
            } ?: return
            onChanged()
            // Failure is output-local, but its runner still owns resources. Tear down just this output and do not
            // admit a replacement until release has completed.
            terminateRunner(outputId, generation, entry)
        }

        override fun onResourcesReleased(generation: Long) {
            val changed = release(outputId, generation)
            if (changed) onChanged()
        }
    }

    private fun terminateRunner(outputId: String, generation: Long, selected: Entry? = null) {
        val entry = selected ?: synchronized(this) { current(outputId, generation) } ?: return
        executor.execute {
            val stopped = runCatching { entry.runner.stop() }
            if (stopped.isSuccess) {
                if (release(outputId, generation)) onChanged()
            } else {
                synchronized(this) {
                    val current = current(outputId, generation) ?: return@synchronized
                    current.snapshot = current.snapshot.copy(
                        phase = OutputPhase.FAILED,
                        lastError = "resource cleanup failed: ${stopped.exceptionOrNull()?.message ?: "unknown error"}".take(500),
                        resourcesReleased = false
                    )
                }
                onChanged()
            }
        }
    }

    private fun fail(outputId: String, generation: Long, message: String) {
        synchronized(this) {
            val entry = current(outputId, generation) ?: return
            if (entry.stopRequested) return
            entry.snapshot = entry.snapshot.copy(phase = OutputPhase.FAILED, lastError = message.take(500))
        }
    }

    private fun release(outputId: String, generation: Long): Boolean = synchronized(this) {
        val entry = current(outputId, generation) ?: return false
        entry.snapshot = entry.snapshot.copy(
            phase = if (entry.stopRequested) OutputPhase.STOPPED else entry.snapshot.phase,
            resourcesReleased = true
        )
        true
    }

    private fun canTransition(from: OutputPhase, to: OutputPhase): Boolean {
        if (from == to) return true
        return when (from) {
            OutputPhase.PREPARING -> to in setOf(OutputPhase.CONNECTING, OutputPhase.HANDSHAKING, OutputPhase.PUBLISHING, OutputPhase.DEGRADED, OutputPhase.FAILED, OutputPhase.STOPPING)
            OutputPhase.CONNECTING -> to in setOf(OutputPhase.HANDSHAKING, OutputPhase.RECONNECTING, OutputPhase.FAILED, OutputPhase.STOPPING)
            OutputPhase.HANDSHAKING -> to in setOf(OutputPhase.PUBLISHING, OutputPhase.RECONNECTING, OutputPhase.FAILED, OutputPhase.STOPPING)
            OutputPhase.PUBLISHING -> to in setOf(OutputPhase.LIVE, OutputPhase.DEGRADED, OutputPhase.RECONNECTING, OutputPhase.FAILED, OutputPhase.STOPPING)
            OutputPhase.LIVE -> to in setOf(OutputPhase.DEGRADED, OutputPhase.RECONNECTING, OutputPhase.FAILED, OutputPhase.STOPPING)
            OutputPhase.DEGRADED -> to in setOf(OutputPhase.LIVE, OutputPhase.RECONNECTING, OutputPhase.FAILED, OutputPhase.STOPPING)
            OutputPhase.RECONNECTING -> to in setOf(OutputPhase.CONNECTING, OutputPhase.HANDSHAKING, OutputPhase.PUBLISHING, OutputPhase.FAILED, OutputPhase.STOPPING)
            OutputPhase.STOPPING -> to == OutputPhase.STOPPED
            OutputPhase.STOPPED, OutputPhase.FAILED -> false
        }
    }

    private fun current(outputId: String, generation: Long): Entry? =
        entries[outputId]?.takeIf { it.snapshot.generation == generation }
}

/** Reusable collection metadata contains destination IDs only; never stream keys or endpoint credentials. */
data class BroadcastCollection(
    val id: String,
    val name: String,
    val destinationIds: List<String>
) {
    init {
        require(id.isNotBlank())
        require(name.isNotBlank())
        require(destinationIds.none(String::isBlank))
        require(destinationIds.distinct().size == destinationIds.size) { "a collection cannot contain duplicate destinations" }
    }
}

/** In-memory collection operations are deterministic and safe to persist as IDs/names only. */
class BroadcastCollectionCatalog(private val newId: () -> String = { UUID.randomUUID().toString() }) {
    private val collections = linkedMapOf<String, BroadcastCollection>()

    @Synchronized fun all(): List<BroadcastCollection> = collections.values.toList()
    @Synchronized fun find(id: String): BroadcastCollection? = collections[id]

    @Synchronized fun create(name: String, destinationIds: List<String> = emptyList()): BroadcastCollection {
        val normalized = name.trim()
        require(normalized.isNotEmpty()) { "collection name cannot be empty" }
        val item = BroadcastCollection(newId(), normalized, destinationIds)
        collections[item.id] = item
        return item
    }

    @Synchronized fun rename(id: String, name: String): BroadcastCollection? {
        val old = collections[id] ?: return null
        val normalized = name.trim()
        require(normalized.isNotEmpty()) { "collection name cannot be empty" }
        return old.copy(name = normalized).also { collections[id] = it }
    }

    @Synchronized fun duplicate(id: String, name: String? = null): BroadcastCollection? {
        val original = collections[id] ?: return null
        return create(name?.trim()?.takeIf(String::isNotEmpty) ?: "${original.name} copy", original.destinationIds)
    }

    @Synchronized fun setDestinations(id: String, destinationIds: List<String>): BroadcastCollection? {
        val old = collections[id] ?: return null
        require(destinationIds.distinct().size == destinationIds.size) { "a collection cannot contain duplicate destinations" }
        return old.copy(destinationIds = destinationIds).also { collections[id] = it }
    }

    @Synchronized fun delete(id: String): Boolean = collections.remove(id) != null

    @Synchronized fun restore(items: List<BroadcastCollection>) {
        require(items.map { it.id }.distinct().size == items.size) { "collection IDs must be unique" }
        collections.clear()
        items.forEach { collections[it.id] = it }
    }
}
