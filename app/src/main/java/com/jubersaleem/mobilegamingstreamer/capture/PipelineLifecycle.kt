package com.jubersaleem.mobilegamingstreamer.capture

/**
 * The lifecycle of ONE independent output pipeline.
 *
 * Two pipelines fail, stop and reconnect **independently**. That property is
 * modelled here as an explicit state machine, in pure Kotlin, so the rule
 * "one destination failing must not stop the other" is a testable fact.
 *
 * States and the legal transitions:
 *
 * ```
 * IDLE ──start──► STARTING ──transport ok──► CONNECTED ──media sent──► LIVE ──stop──► STOPPED
 *                    │                          ▲    │                   │
 *                    │                          │    └─transport lost──┐ │
 *                    │                          │                      ▼ ▼
 *                    │        RECONNECTING ◄────┴────── (recoverable) ─ LIVE / CONNECTED
 *                    │             │    │
 *                    │             │    └─ attempt fails, budget left: stays RECONNECTING
 *                    │             └─ attempt connects ─► CONNECTED
 *                    └────────fail (startup, permanent, budget spent)─► FAILED
 * ```
 *
 * `LIVE` requires evidence that media actually left the device. An RTMP
 * connection alone is only `CONNECTED`.
 *
 * `RECONNECTING` is a recovery episode for one output. It is NOT LIVE and NOT
 * terminal: the session keeps running and the output retries within a bounded
 * budget (see [OutputReconnectPolicy]). A FAILED output is terminal for the
 * session; the engine never moves it back to STARTING.
 *
 * `STOPPED` and `FAILED` are terminal for that pipeline but never for the
 * session: the other pipeline is untouched by either.
 *
 * Deliberately NOT modelled here: threads, sockets, codecs, timers, transport
 * generations. Those belong to the Android layer, which must obey this contract.
 */
enum class PipelineState {
    /** Not yet commanded to start. */
    IDLE,
    /** Encoder and/or transport coming up. Not yet connected. */
    STARTING,
    /** Transport accepted the publish. No media has been sent yet. */
    CONNECTED,
    /** Media has been sent over this pipeline's transport. */
    LIVE,
    /**
     * A transport was lost recoverably after this output had been live. The
     * encoder keeps running and the output is retrying. Not LIVE.
     */
    RECONNECTING,
    /** Failed on its own, for good. The session and the sibling are unaffected. */
    FAILED,
    /** Deliberately stopped by the user or by session teardown. */
    STOPPED;

    /** Work is in progress, or the output is on the air. The session continues. */
    val isActive: Boolean
        get() = this == STARTING || this == CONNECTED || this == LIVE || this == RECONNECTING

    /** A transport is currently up (connected, with or without media yet). */
    val isTransportUp: Boolean get() = this == CONNECTED || this == LIVE

    val isTerminal: Boolean get() = this == FAILED || this == STOPPED
}

/** Why a pipeline left LIVE/STARTING. Carried for honest reporting. */
enum class FailureReason {
    /** The device refused to open a second encoder, or none supports the size. */
    ENCODER_UNAVAILABLE,
    /** The RTMP endpoint dropped or refused the connection. Recoverable. */
    TRANSPORT_FAILED,
    /** DNS lookup failed before a transport could be opened; bounded retry may help. */
    DNS_LOOKUP_FAILED,
    /** The endpoint did not respond before a transport deadline. */
    TRANSPORT_TIMEOUT,
    /** TLS negotiation failed without a certificate-identity validation failure. */
    TLS_NEGOTIATION_FAILED,
    /** TLS chain or peer-name validation failed; never retry the rejected identity. */
    TLS_VALIDATION_FAILED,
    /** A reconnect was refused because it would downgrade a secure session. */
    TLS_DOWNGRADE_BLOCKED,
    /** The RTMP endpoint failed strict parsing before any protocol bytes were sent. */
    INVALID_ENDPOINT,
    /** The server explicitly rejected a command or permanent publish status. */
    SERVER_REJECTED,
    /** The endpoint refused the stream key. Permanent: retrying cannot help. */
    AUTH_REFUSED,
    /** The capture source went away (projection revoked). */
    CAPTURE_LOST,
    /** A valid setup never delivered its first readable capture frame. */
    CAPTURE_NO_FRAMES,
    /** Capture worked, then resizing required a fresh buffer that never arrived. */
    CAPTURE_RESIZE_NO_FRAMES,
    /** A notified capture buffer could not be latched on the EGL owner. */
    CAPTURE_READ_FAILED,
    /** A programming error or an unexpected runtime exception. */
    INTERNAL;

    /**
     * True when retrying the same transport can plausibly succeed. Only a
     * transport drop qualifies. Authentication, encoder, capture and internal
     * faults are not retried: repeating them would only repeat the fault.
     */
    val isRecoverable: Boolean
        get() = this == TRANSPORT_FAILED || this == DNS_LOOKUP_FAILED ||
            this == TRANSPORT_TIMEOUT || this == TLS_NEGOTIATION_FAILED

    /** One short user-facing line. Never contains URLs or keys. */
    fun describe(): String = when (this) {
        ENCODER_UNAVAILABLE -> "the device could not start this encoder"
        TRANSPORT_FAILED -> "the stream connection dropped"
        DNS_LOOKUP_FAILED -> "the destination host could not be resolved"
        TRANSPORT_TIMEOUT -> "the stream connection timed out"
        TLS_NEGOTIATION_FAILED -> "the secure connection could not be negotiated"
        TLS_VALIDATION_FAILED -> "the secure server identity could not be verified"
        TLS_DOWNGRADE_BLOCKED -> "a reconnect was blocked to prevent an insecure downgrade"
        INVALID_ENDPOINT -> "the destination address was invalid"
        SERVER_REJECTED -> "the RTMP server rejected the publish request"
        AUTH_REFUSED -> "the destination refused the stream key"
        CAPTURE_LOST -> "screen capture ended"
        CAPTURE_NO_FRAMES -> "screen capture produced no first frame"
        CAPTURE_RESIZE_NO_FRAMES -> "screen capture delivered no fresh frame after resize"
        CAPTURE_READ_FAILED -> "screen capture frame could not be read"
        INTERNAL -> "an internal error occurred"
    }

    /**
     * What the user can do next. Never contains URLs, keys or tokens: it
     * names the setting to check, not the value.
     */
    fun recovery(): String = when (this) {
        ENCODER_UNAVAILABLE ->
            "Choose a lower resolution or frame rate for this output, then start again."
        TRANSPORT_FAILED ->
            "Check the stream URL and stream key for this destination and that the " +
                "network is connected, then start again."
        DNS_LOOKUP_FAILED ->
            "Check the destination hostname and your network connection, then start again."
        TRANSPORT_TIMEOUT ->
            "Check your network connection and the destination server, then start again."
        TLS_NEGOTIATION_FAILED ->
            "Check the destination's secure connection settings and your network, then start again."
        TLS_VALIDATION_FAILED ->
            "Check the endpoint and its certificate; the app will not retry a failed identity check."
        TLS_DOWNGRADE_BLOCKED ->
            "Keep this destination on RTMPS; the app will not reconnect over plaintext RTMP."
        INVALID_ENDPOINT ->
            "Review the RTMP server URL and application path, then start again."
        SERVER_REJECTED ->
            "Check the RTMP application path, publish name, and destination permissions, then start again."
        AUTH_REFUSED ->
            "Check the stream key for this destination in its settings, then start again."
        CAPTURE_LOST ->
            "Screen sharing ended. Start again and approve screen capture when asked."
        CAPTURE_NO_FRAMES ->
            "Screen capture did not deliver a first frame. Save a pipeline recording of startup."
        CAPTURE_RESIZE_NO_FRAMES ->
            "Capture stopped delivering after a size change. Save the stream report; check whether Android ended or hid the selected app capture."
        CAPTURE_READ_FAILED ->
            "The capture texture could not be read. Save a pipeline recording of startup."
        INTERNAL ->
            "Start again. If it keeps happening, restart the app and send the diagnostic log."
    }

    companion object {
        private val permanentServerStatuses = setOf(
            "RTMP server rejected (NetConnection.Connect.Rejected)",
            "RTMP server rejected (NetStream.Publish.BadName)",
            "RTMP server rejected (NetStream.Publish.Denied)",
            "RTMP server rejected (NetStream.Publish.Rejected)"
        )

        /**
         * Preserve the local RTMP client’s fixed error classifications through
         * the app-owned reconnect layer. Unknown failures remain transport
         * failures; only exact, non-secret markers and known permanent statuses
         * are treated as terminal.
         */
        internal fun fromRtmpConnectionFailure(message: String): FailureReason = when {
            message.startsWith("TLS_CERTIFICATE_HOSTNAME_VALIDATION_FAILED at ") ||
                message.startsWith("TLS_VALIDATION_FAILED at ") -> TLS_VALIDATION_FAILED
            message.startsWith("TLS_NEGOTIATION_FAILED at ") -> TLS_NEGOTIATION_FAILED
            message.startsWith("DNS_LOOKUP_FAILED at ") -> DNS_LOOKUP_FAILED
            message.startsWith("TRANSPORT_TIMEOUT at ") -> TRANSPORT_TIMEOUT
            message == "RTMP reconnect rejected (TLS_DOWNGRADE_BLOCKED)" -> TLS_DOWNGRADE_BLOCKED
            message == "RTMP endpoint rejected (ENDPOINT_INVALID)" -> INVALID_ENDPOINT
            message == "RTMP server rejected a command" || message in permanentServerStatuses -> SERVER_REJECTED
            else -> TRANSPORT_FAILED
        }
    }
}

/**
 * One pipeline's state, plus the facts needed to report it honestly.
 *
 * Immutable: every command returns a NEW [PipelineLifecycle].
 */
data class PipelineLifecycle(
    val id: String,
    val state: PipelineState = PipelineState.IDLE,
    val failure: FailureReason? = null,
    /** How many times this pipeline has been (re)started. Telemetry only. */
    val startAttempts: Int = 0,
    /**
     * Reconnect attempts begun in the current outage. Reset when the output
     * next reaches LIVE, so each outage gets its own bounded budget.
     */
    val reconnectAttempts: Int = 0
) {
    /** Command: begin (or retry) this pipeline. Idempotent while active. */
    fun start(): PipelineLifecycle = when (state) {
        PipelineState.IDLE, PipelineState.FAILED, PipelineState.STOPPED ->
            copy(state = PipelineState.STARTING, failure = null, startAttempts = startAttempts + 1, reconnectAttempts = 0)
        PipelineState.STARTING, PipelineState.CONNECTED, PipelineState.LIVE, PipelineState.RECONNECTING -> this
    }

    /**
     * The transport accepted the publish. Not LIVE yet: that needs media.
     * Valid from STARTING (first connect) and RECONNECTING (a recovery attempt
     * succeeded). A late connect after a stop or failure is ignored.
     */
    fun onConnected(): PipelineLifecycle = when (state) {
        PipelineState.STARTING, PipelineState.RECONNECTING -> copy(state = PipelineState.CONNECTED)
        else -> this
    }

    /**
     * Media has been sent over the transport. The only route to LIVE.
     * Requires CONNECTED, so media can never promote an output that never
     * connected, and a late send after a stop is ignored.
     */
    fun onMediaSent(): PipelineLifecycle =
        if (state == PipelineState.CONNECTED) {
            copy(state = PipelineState.LIVE, failure = null, reconnectAttempts = 0)
        } else {
            this
        }

    /**
     * A live (or connected) transport was lost and the output will recover.
     * Only a transport that was up can enter recovery; a STARTING output is
     * not recoverable here and is failed instead. From RECONNECTING, this
     * records the latest failure and keeps the recovery episode open.
     */
    fun beginReconnect(reason: FailureReason): PipelineLifecycle = when (state) {
        PipelineState.STARTING, PipelineState.LIVE, PipelineState.CONNECTED, PipelineState.RECONNECTING ->
            copy(state = PipelineState.RECONNECTING, failure = reason)
        else -> this
    }

    /** A recovery attempt has begun. Counts it against the outage's budget. */
    fun reconnectAttemptStarted(): PipelineLifecycle =
        if (state == PipelineState.RECONNECTING) copy(reconnectAttempts = reconnectAttempts + 1) else this

    /** Undo a locally deferred attempt which never opened a transport. */
    fun reconnectAttemptDeferred(): PipelineLifecycle =
        if (state == PipelineState.RECONNECTING && reconnectAttempts > 0)
            copy(reconnectAttempts = reconnectAttempts - 1) else this

    /**
     * The pipeline failed for good. Valid from any active state, including
     * RECONNECTING when the budget is spent or the failure is permanent.
     *
     * A failure while already STOPPED or FAILED is ignored: a late socket
     * callback from a pipeline the user already stopped must not resurrect it
     * as FAILED, which would misreport a deliberate stop as a fault.
     */
    fun fail(reason: FailureReason): PipelineLifecycle = when (state) {
        PipelineState.STARTING, PipelineState.CONNECTED, PipelineState.LIVE, PipelineState.RECONNECTING ->
            copy(state = PipelineState.FAILED, failure = reason)
        PipelineState.IDLE, PipelineState.FAILED, PipelineState.STOPPED -> this
    }

    /**
     * Command: stop this pipeline. Safe from any state. A deliberate stop is not a
     * fault, so any earlier failure reason from a previous outage is cleared.
     */
    fun stop(): PipelineLifecycle = copy(state = PipelineState.STOPPED, failure = null)
}

/**
 * A pair (or more) of pipelines that must be operated independently.
 *
 * The invariant this type exists to guarantee, and which is tested
 * exhaustively: **a command aimed at one pipeline never changes another.**
 */
data class PipelineSet(
    val pipelines: List<PipelineLifecycle>
) {
    init {
        require(pipelines.map { it.id }.distinct().size == pipelines.size) {
            "pipeline ids must be unique"
        }
    }

    fun byId(id: String): PipelineLifecycle? = pipelines.firstOrNull { it.id == id }

    private fun replace(updated: PipelineLifecycle): PipelineSet =
        PipelineSet(pipelines.map { if (it.id == updated.id) updated else it })

    fun start(id: String): PipelineSet = byId(id)?.let { replace(it.start()) } ?: this
    fun stop(id: String): PipelineSet = byId(id)?.let { replace(it.stop()) } ?: this
    fun onConnected(id: String): PipelineSet = byId(id)?.let { replace(it.onConnected()) } ?: this
    fun onMediaSent(id: String): PipelineSet = byId(id)?.let { replace(it.onMediaSent()) } ?: this
    fun fail(id: String, reason: FailureReason): PipelineSet =
        byId(id)?.let { replace(it.fail(reason)) } ?: this
    fun beginReconnect(id: String, reason: FailureReason): PipelineSet =
        byId(id)?.let { replace(it.beginReconnect(reason)) } ?: this
    fun reconnectAttemptStarted(id: String): PipelineSet =
        byId(id)?.let { replace(it.reconnectAttemptStarted()) } ?: this
    fun reconnectAttemptDeferred(id: String): PipelineSet =
        byId(id)?.let { replace(it.reconnectAttemptDeferred()) } ?: this

    /** Start every pipeline (session GO LIVE). */
    fun startAll(): PipelineSet = PipelineSet(pipelines.map { it.start() })

    /** Stop every pipeline (session teardown). */
    fun stopAll(): PipelineSet = PipelineSet(pipelines.map { it.stop() })

    /** True while at least one pipeline is delivering media. */
    val anyLive: Boolean get() = pipelines.any { it.state == PipelineState.LIVE }

    /** True while at least one pipeline is recovering its transport. */
    val anyReconnecting: Boolean get() = pipelines.any { it.state == PipelineState.RECONNECTING }

    /**
     * Every output is delivering media. False for an empty set, so it never
     * reads as success, and false while any output is only CONNECTED or RECONNECTING.
     */
    val allLive: Boolean get() = pipelines.isNotEmpty() && pipelines.all { it.state == PipelineState.LIVE }

    /** True when every pipeline has ended (failed or stopped). */
    val allEnded: Boolean get() = pipelines.all { it.state.isTerminal }

    /**
     * The session should keep running while ANY pipeline is active. A
     * RECONNECTING output counts as active: it is still trying to deliver.
     */
    val sessionShouldContinue: Boolean get() = pipelines.any { it.state.isActive }

    /** Honest per-output line for the dashboard. */
    fun describe(): String = pipelines.joinToString(" • ") { pipeline ->
        val suffix = when (pipeline.state) {
            PipelineState.IDLE -> "idle"
            PipelineState.STARTING -> "connecting"
            PipelineState.CONNECTED -> "connected, waiting for media"
            PipelineState.LIVE -> "live"
            PipelineState.RECONNECTING ->
                "reconnecting (attempt ${pipeline.reconnectAttempts.coerceAtLeast(1)} of " +
                    "${OutputReconnectPolicy.MAX_ATTEMPTS})"
            PipelineState.STOPPED -> "stopped"
            PipelineState.FAILED -> "failed (" + (pipeline.failure?.describe() ?: "unknown") + ")"
        }
        "${pipeline.id}: $suffix"
    }
}
