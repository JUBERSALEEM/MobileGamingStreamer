package com.arcstream.studio.engine

import java.util.UUID

/** Bounded, credential-free reliability event trail and immutable diagnostics shared with the UI/service. */
enum class ReliabilityEventType {
    SESSION_CREATED,
    DESTINATION_SELECTED,
    ENDPOINT_VALIDATED,
    DNS_STARTED,
    DNS_RESOLVED,
    SOCKET_CREATED,
    TCP_CONNECT_STARTED,
    TCP_CONNECTED,
    TLS_HANDSHAKE_STARTED,
    RTMP_HANDSHAKE_STARTED,
    RTMP_HANDSHAKE_COMPLETED,
    RTMP_CONNECT_NEGOTIATION,
    RTMP_COMMAND_SENT,
    RTMP_RESPONSE_RECEIVED,
    RTMP_SERVER_REJECTED,
    STREAM_CREATED,
    PUBLISH_COMMAND_SUBMITTED,
    PUBLISH_ACCEPTED,
    SERVICE_STARTED,
    PIPELINE_INITIALIZED,
    /** RTMP NetConnection.Connect.Success was matched to its transaction. This is not publish acceptance. */
    RTMP_CONNECTED,
    ENCODER_STARTED,
    FIRST_RENDERED_FRAME,
    FIRST_VIDEO_ENCODED,
    FIRST_VIDEO_SOCKET_WRITE,
    FIRST_AUDIO_SOCKET_WRITE,
    /** Legacy labels retained for reading older reports; new code emits the explicit socket-write names above. */
    FIRST_VIDEO_PUBLISHED,
    FIRST_AUDIO_PUBLISHED,
    FIRST_MEDIA_DELIVERED,
    ACTIVITY_ATTACHED,
    ACTIVITY_DETACHED,
    FOREGROUND_NOTIFICATION_ACTIVE,
    SCREEN_LOCKED,
    SCREEN_UNLOCKED,
    PIPELINE_CONTINUED_BACKGROUND,
    PIPELINE_INTERRUPTED,
    RECOVERY_ATTEMPTED,
    RECOVERY_SUCCEEDED,
    RECOVERY_FAILED,
    OUTPUT_SESSION_CREATED,
    OUTPUT_SESSION_FAILED,
    OUTPUT_SESSION_STOPPED,
    COLLECTIONS_LOADED,
    CONNECTION_CLOSED,
    PEER_EOF,
    TERMINAL_FAILURE,
    AUDIO_FAILURE,
    NETWORK_FAILURE,
    PIPELINE_FAILURE,
    RECONNECT_STARTED,
    RECONNECT_SUCCEEDED,
    RECONNECT_FAILED,
    PROJECTION_REVOKED,
    PIPELINE_STOPPED,
    RESOURCES_RELEASED,
    SERVICE_DESTROYED
}

enum class RtmpConnectionPhase {
    IDLE,
    VALIDATING,
    RESOLVING_DNS,
    DNS_RESOLVED,
    SOCKET_CREATING,
    TCP_CONNECTING,
    TCP_CONNECTED,
    TLS_HANDSHAKING,
    RTMP_HANDSHAKING,
    RTMP_HANDSHAKE_COMPLETE,
    RTMP_NEGOTIATING,
    RTMP_CONNECT_SENT,
    RTMP_CONNECT_ACCEPTED,
    STREAM_CREATING,
    STREAM_CREATED,
    PUBLISH_NEGOTIATING,
    PUBLISH_SUBMITTED,
    PUBLISH_ACCEPTED,
    PUBLISHING,
    FAILED,
    CLOSING,
    CLOSED
}

data class ReliabilityEvent(
    val sessionId: String,
    val sequence: Long,
    /** Monotonic milliseconds, not wall time; suitable for durations and event ordering. */
    val elapsedRealtimeMs: Long,
    val type: ReliabilityEventType,
    val detail: String = ""
)

/** Session totals are immutable offsets added to each replacement pipeline's local counters. */
data class BroadcastCounterTotals(
    val videoFrames: Long = 0L,
    val audioFrames: Long = 0L,
    val mediaBytes: Long = 0L,
    val transportBytes: Long = 0L,
    val droppedFrames: Long = 0L
) {
    operator fun plus(other: BroadcastCounterTotals) = BroadcastCounterTotals(
        videoFrames = videoFrames + other.videoFrames,
        audioFrames = audioFrames + other.audioFrames,
        mediaBytes = mediaBytes + other.mediaBytes,
        transportBytes = transportBytes + other.transportBytes,
        droppedFrames = droppedFrames + other.droppedFrames
    )
}

data class BroadcastDiagnosticSnapshot(
    val sessionId: String = "",
    val connectionPhase: String = "idle",
    val endpointDescription: String = "",
    val serviceState: String = "idle",
    val pipelineState: String = "stopped",
    val rtmpState: String = "disconnected",
    val encoderState: String = "stopped",
    val audioState: String = "not requested",
    val projectionState: String = "unknown",
    val targetFps: Int = 0,
    val actualFps: Double = -1.0,
    val bitrateKbps: Double = -1.0,
    val videoFrames: Long = 0L,
    val audioFrames: Long = 0L,
    val bytesSent: Long = 0L,
    val transportBytesSent: Long = 0L,
    val droppedFrames: Long = 0L,
    val reconnectCount: Int = 0,
    val lastError: String = "",
    val resourcesReleased: Boolean = true,
    val sampledAtMillis: Long = 0L
)

/** Pure event journal. Fixed capacity prevents a long stream from growing memory with its log history. */
class ReliabilityEventJournal(
    private val capacity: Int = 128,
    private val nowMillis: () -> Long,
    private val newSessionId: () -> String = { UUID.randomUUID().toString() }
) {
    init { require(capacity > 0) }

    private val events = ArrayDeque<ReliabilityEvent>(capacity)
    private var sessionId = ""
    private var nextSequence = 0L

    @Synchronized
    fun beginSession(): String {
        sessionId = newSessionId()
        nextSequence = 0L
        events.clear()
        return sessionId
    }

    @Synchronized
    fun record(type: ReliabilityEventType, detail: String = ""): ReliabilityEvent {
        if (sessionId.isBlank()) sessionId = newSessionId()
        // Call sites pass only fixed event descriptions and sanitized failure summaries. Keep the journal's
        // contract explicit by rejecting endpoint/key-shaped details rather than persisting accidental secrets.
        val safeDetail = sanitize(detail)
        val event = ReliabilityEvent(sessionId, nextSequence++, nowMillis(), type, safeDetail)
        if (events.size == capacity) events.removeFirst()
        events.addLast(event)
        return event
    }

    @Synchronized
    fun snapshot(): List<ReliabilityEvent> = events.toList()

    @Synchronized
    fun currentSessionId(): String = sessionId

    private fun sanitize(input: String): String {
        if (input.isBlank()) return ""
        return input
            .replace(Regex("(?i)(rtmps?://)[^\\s]+"), "${'$'}1[endpoint]")
            .replace(Regex("(?i)(stream.?key|password|token)\\s*[:=]\\s*[^\\s,;]+"), "${'$'}1=[redacted]")
            .take(240)
    }
}

/** Used by the RTMP reader to distinguish peer EOF from our intentional close. */
internal fun shouldReportRtmpPeerClose(locallyClosed: Boolean): Boolean = !locallyClosed

/** Thread-safe one-shot gate shared by RTMP EOF, read exceptions and concurrent write failures. */
internal class OneShotGate {
    private val claimed = java.util.concurrent.atomic.AtomicBoolean(false)
    fun claim(): Boolean = claimed.compareAndSet(false, true)
    fun reset() = claimed.set(false)
}

/** Audio capture/codec loss should disable only the optional track, not restart a healthy video publisher. */
internal fun shouldContinueVideoAfterAudioFailure(pipelineRunning: Boolean): Boolean = pipelineRunning

internal fun isAudioReadTerminal(readResult: Int): Boolean = readResult < 0

internal fun isBroadcastActuallyLive(pipelineRunning: Boolean, rtmpPublishing: Boolean): Boolean =
    pipelineRunning && rtmpPublishing

/** Startup remains PREPARING until several complete encoded video messages have been accepted by socket writes. */
internal fun hasStartupMediaEvidence(transmittedVideoFrames: Long): Boolean = transmittedVideoFrames >= 3L

internal fun startAlreadyAdmitted(pipelinePresent: Boolean, sessionPresent: Boolean, starting: Boolean): Boolean =
    pipelinePresent || sessionPresent || starting

object BroadcastRetryPolicy {
    const val MAX_ATTEMPTS = 3
    private val delaysMs = longArrayOf(2_000L, 5_000L, 10_000L)
    init { check(delaysMs.size == MAX_ATTEMPTS) }
    fun delayForAttempt(attempt: Int): Long? = delaysMs.getOrNull(attempt - 1)
}

/** Process-local live diagnostics. Event retention is bounded; snapshots never contain RTMP URLs or keys. */
object BroadcastReliabilityTelemetry {
    private fun monotonicMillis(): Long = System.nanoTime() / 1_000_000L
    private val journal = ReliabilityEventJournal(128, nowMillis = ::monotonicMillis)
    @Volatile private var latest = BroadcastDiagnosticSnapshot()

    fun snapshot(): BroadcastDiagnosticSnapshot = latest
    fun events(): List<ReliabilityEvent> = journal.snapshot()

    @Synchronized
    fun beginSession(nowMillis: Long = monotonicMillis()): String {
        val id = journal.beginSession()
        latest = BroadcastDiagnosticSnapshot(sessionId = id, serviceState = "starting", pipelineState = "starting",
            sampledAtMillis = nowMillis, resourcesReleased = false)
        journal.record(ReliabilityEventType.SESSION_CREATED)
        return id
    }

    @Synchronized
    fun record(type: ReliabilityEventType, detail: String = "") {
        journal.record(type, detail)
    }

    @Synchronized
    fun update(snapshot: BroadcastDiagnosticSnapshot) {
        latest = snapshot.copy(sessionId = snapshot.sessionId.ifBlank { journal.currentSessionId() })
    }
}
