package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Part E output slot #3+: one independent RTMP destination on the
 * shared encoder, with its own connection, retry budget, recovery
 * driver, health monitor, and confirmation flag.
 *
 * The primary and secondary outputs keep their historical service
 * implementation byte-for-byte; this slot generalizes the SECONDARY
 * semantics (same router/driver/health/backstop rules, same
 * never-stops-the-session isolation) to every further selected
 * destination. A slot failure is loud (listener [Listener.onFailed])
 * and output-scoped: the session ends only when the service finds no
 * live-capable output left anywhere.
 *
 * All calls are main-thread confined (like the service paths that
 * drive them). Library access hides behind [ExtraOutputSocket] /
 * [ExtraOutputTelemetry] seams and the clock behind [clockMs], so JVM
 * tests drive the real state machine with deterministic fakes. The
 * service owns the thin `ConnectChecker` adapter that forwards
 * library callbacks into the `onXxx` methods below — this file
 * imports no library types, keeping the slot (and its tests) pure.
 *
 * Pure Kotlin with no Android dependencies.
 */
class ExtraOutputSlot(
    /** Dashboard label (the destination display name). */
    val label: String,
    /** Engine index from `MultiRtmpStream.addExtraOutput`. */
    val index: Int,
    private val socket: ExtraOutputSocket,
    private val timer: RecoveryTimer,
    private val clockMs: () -> Long,
    private val stopping: () -> Boolean,
    private val listener: Listener
) {
    /** Service callbacks (all fire on the driving thread). */
    interface Listener {
        /** Republish the aggregate (confirmation/detail changed). */
        fun onStatusChanged(slot: ExtraOutputSlot)

        /** Terminal output failure (service checks global exhaustion). */
        fun onFailed(slot: ExtraOutputSlot, message: String)

        /** Observational diagnostic (already safe to record). */
        fun onDiagnostic(slot: ExtraOutputSlot, id: String, detail: String)

        /** Shared-encoder keyframe (late attach, same as secondary). */
        fun onRequestKeyframe()
    }

    private val driver = StreamRecoveryDriver(
        timer,
        SocketRetrier { reason ->
            try {
                socket.reTry(reason)
            } catch (_: Exception) {
                false
            }
        }
    )
    private val router = StreamCallbackRouter(driver)
    private val health = StreamHealthMonitor()
    private val videoStall = VideoStallDetector()
    private var token: Long = -1L

    var url: String = ""
        private set
    var confirmed: Boolean = false
        private set
    var bitrateBps: Long = 0L
        private set
    var failed: Boolean = false
        private set
    var failureDetail: String = ""
        private set
    var detail: String = ""
        private set
    private var startupDeadlineMs: Long = 0L
    private var recoveredAwaitingVideo = false
    private var lastPositiveBitrateMs: Long = 0L

    /** Freshness-aware socket evidence for the shared-encoder recovery gate. */
    internal fun sharedNetworkEvidence(slot: Int, generation: Long? = null, requireGeneration: Boolean = false): SharedNetworkHealth.Destination =
        SharedNetworkHealth.Destination(slot, confirmed && !failed &&
            driver.state.phase != StreamPhase.RECONNECTING &&
            (!requireGeneration || generation != null && generation == health.sampledTransportGeneration),
            health.state, health.lastSampleAtMs, health.queuePressure, health.socketWriteBps,
            health.sampledTransportGeneration, generation)

    /** Retry attempts consumed (dashboard truth). */
    fun reconnects(): Int = driver.state.attemptsUsed

    /** Current output status for the aggregate. */
    fun status(): OutputAggregate.OutputStatus {
        val state = when {
            failed -> OutputAggregate.OutputState.FAILED
            stopping() -> OutputAggregate.OutputState.STOPPED
            driver.state.phase == StreamPhase.RECONNECTING ->
                OutputAggregate.OutputState.RECONNECTING
            confirmed -> OutputAggregate.OutputState.LIVE
            else -> OutputAggregate.OutputState.CONNECTING
        }
        return OutputAggregate.OutputStatus(
            label = label,
            state = state,
            bitrateBps = if (confirmed) bitrateBps else 0L,
            health = health.state,
            reconnects = driver.state.attemptsUsed,
            detail = if (failed) failureDetail else detail
        )
    }

    /** Short status tail for aggregate lines ("Kick live 4200 kbps"). */
    fun compact(): String {
        val current = status()
        val tail = when (current.state) {
            OutputAggregate.OutputState.LIVE ->
                if (current.bitrateBps > 0L) "live ${current.bitrateBps / 1000} kbps" else "live"
            OutputAggregate.OutputState.DEGRADED -> "degraded"
            OutputAggregate.OutputState.CONNECTING -> "connecting…"
            OutputAggregate.OutputState.RECONNECTING ->
                if (current.detail.isNotBlank()) "retrying (${current.detail})" else "retrying…"
            OutputAggregate.OutputState.FAILED ->
                if (current.detail.isNotBlank()) "failed (${current.detail})" else "failed"
            OutputAggregate.OutputState.STOPPED -> "stopped"
            OutputAggregate.OutputState.IDLE -> "idle"
        }
        return "$label $tail"
    }

    /**
     * Attach to the running encoder. Non-RTMP endpoints fail loudly
     * on this output only (same contract as the primary/secondary).
     * The failure is direct — no session exists yet to route through.
     */
    fun start(endPoint: String) {
        if (!endPoint.startsWith("rtmp", ignoreCase = true)) {
            failOutput("Unsupported protocol. Only RTMP endpoints are supported.")
            return
        }
        url = endPoint
        token = router.beginSession()
        driver.startSession()
        confirmed = false
        failed = false
        failureDetail = ""
        bitrateBps = 0L
        lastPositiveBitrateMs = 0L
        detail = "connecting…"
        recoveredAwaitingVideo = false
        startupDeadlineMs = clockMs() + STARTUP_TIMEOUT_MS
        try {
            socket.setReTries(StreamConnectionPolicy.MAX_ATTEMPTS)
        } catch (_: Exception) {
        }
        listener.onDiagnostic(this, DiagnosticEventId.SECONDARY_OUTPUT, "$label attaching to live encoder")
        try {
            socket.connect(endPoint)
        } catch (_: Exception) {
            failOutput("start failed")
        }
        listener.onStatusChanged(this)
    }

    /** Detach: budget cancelled, socket closed, never throws. */
    fun stop() {
        driver.onStop()
        timer.cancel()
        router.invalidate()
        token = -1L
        try {
            socket.disconnect()
        } catch (_: Exception) {
        }
    }

    /** Retry-timer fire entry (the service posts this per slot). */
    fun onRetryTimerFired(hasStream: Boolean) {
        val attemptsBefore = driver.state.attemptsUsed
        when (val effect = driver.onRetryTimerFired(stopping(), hasStream, clockMs())) {
            is RecoveryEffect.Stop -> failOutput(effect.message)
            else -> {
                if (driver.state.attemptsUsed > attemptsBefore) {
                    listener.onDiagnostic(
                        this, DiagnosticEventId.RETRY_FIRED,
                        "$label attempt ${driver.state.attemptsUsed} " +
                            "of ${StreamConnectionPolicy.MAX_ATTEMPTS}"
                    )
                }
                listener.onStatusChanged(this)
            }
        }
    }

    /**
     * Startup bound: a handshake with neither callback nor bytes
     * inside the window routes through the bounded retry budget.
     */
    fun checkStartupBound() {
        if (confirmed || failed) return
        val deadline = startupDeadlineMs
        if (deadline <= 0L || clockMs() < deadline) return
        if (driver.state.phase == StreamPhase.RECONNECTING) return
        startupDeadlineMs = 0L
        if (recoveredAwaitingVideo) {
            failOutput("reconnected socket did not send video within the startup window")
            try { socket.disconnect() } catch (_: Exception) { }
            return
        }
        listener.onDiagnostic(this, DiagnosticEventId.SECONDARY_OUTPUT, "$label startup timeout; driving retry")
        handleRecoveryEffect(
            driver.onConnectionFailed("extra startup timeout", stopping(), true, clockMs())
        )
    }

    /**
     * Observational sampling (same tick, same monitor math as the
     * primary/secondary). Byte progress is telemetry, not video readiness;
     * the service supplies current-generation AVC write evidence separately.
     */
    fun sample(telemetry: ExtraOutputTelemetry, lastEncoderFpsMs: Long) {
        if (failed) return
        val now = clockMs()
        val sample = try {
            val generation = telemetry.transportGeneration()
            val deliveryGen = telemetry.deliveryGeneration()
            val videoVerdict = if (deliveryGen != null) videoStall.observe(
                deliveryGen, telemetry.lastVideoMs(), telemetry.lastAudioMs(),
                android.os.SystemClock.elapsedRealtime()) else null
            val observed = StreamHealthSample(
                nowMs = now,
                bitrateBps = bitrateBps,
                bytesSendTotal = telemetry.bytesSend(),
                sentVideoTotal = telemetry.sentVideo(),
                sentAudioTotal = telemetry.sentAudio(),
                droppedVideoTotal = telemetry.droppedVideo(),
                droppedAudioTotal = telemetry.droppedAudio(),
                queueItems = telemetry.queueItems(),
                queueBytesOut = telemetry.queueBytesOut(),
                congested = try {
                    telemetry.congested()
                } catch (_: Exception) {
                    false
                },
                lastPositiveBitrateMs = lastPositiveBitrateMs,
                lastEncoderFpsMs = lastEncoderFpsMs,
                recovering = driver.state.phase == StreamPhase.RECONNECTING,
                transportGeneration = generation,
                videoStallVerdict = videoVerdict
            )
            if (telemetry.transportGeneration() != generation) return
            observed
        } catch (_: Exception) {
            return
        }
        val previous = health.state
        val next = health.onSample(sample)
        if (next != previous) {
            listener.onDiagnostic(
                this, DiagnosticEventId.HEALTH_TRANSITION, "$label: $previous -> $next"
            )
        }
    }

    fun onConnectionStarted() {
        if (!router.onConnectionStarted(token, stopping())) return
        detail = "connecting…"
        listener.onDiagnostic(this, DiagnosticEventId.SECONDARY_OUTPUT, "$label connecting")
        listener.onStatusChanged(this)
    }

    fun onConnectionSuccess() {
        val outcome = router.onConnectionSuccess(token, stopping(), clockMs()) ?: return
        when (outcome) {
            SuccessOutcome.RECOVERED -> {
                try {
                    socket.setReTries(StreamConnectionPolicy.MAX_ATTEMPTS)
                } catch (_: Exception) {
                }
                recoveredAwaitingVideo = true
                startupDeadlineMs = clockMs() + STARTUP_TIMEOUT_MS
                detail = "reconnected • waiting for frames"
                listener.onDiagnostic(this, DiagnosticEventId.SECONDARY_OUTPUT, "$label reconnected")
                listener.onStatusChanged(this)
            }
            SuccessOutcome.CONNECTED -> {
                detail = "connected • waiting for frames"
                listener.onDiagnostic(this, DiagnosticEventId.SECONDARY_OUTPUT, "$label connected")
                listener.onStatusChanged(this)
            }
            SuccessOutcome.EXPIRED -> {
                listener.onDiagnostic(
                    this, DiagnosticEventId.SECONDARY_OUTPUT,
                    "$label success arrived after the deadline"
                )
                try {
                    socket.disconnect()
                } catch (_: Exception) {
                }
                failOutput("reconnect deadline passed")
            }
            SuccessOutcome.IGNORED -> { }
        }
        if (outcome == SuccessOutcome.CONNECTED || outcome == SuccessOutcome.RECOVERED) {
            try {
                listener.onRequestKeyframe()
            } catch (_: Exception) {
            }
        }
    }

    fun onConnectionFailed(reason: String, hasStream: Boolean) {
        val effect = router.onConnectionFailed(token, reason, stopping(), hasStream, clockMs())
            ?: return
        confirmed = false
        bitrateBps = 0L
        listener.onDiagnostic(this, DiagnosticEventId.SECONDARY_OUTPUT, "$label failed: $reason")
        handleRecoveryEffect(effect)
    }

    fun onDisconnect() {
        if (!router.onDisconnect(token, stopping())) return
        if (failed || stopping()) return
        failOutput("disconnected")
    }

    fun onAuthError() {
        if (!router.onAuthError(token)) return
        listener.onDiagnostic(this, DiagnosticEventId.SECONDARY_FAILED, "$label key refused")
        failOutput("stream key refused")
    }

    fun onAuthSuccess() {
        if (!router.onAuthSuccess(token, stopping())) return
        detail = "key accepted"
        listener.onDiagnostic(this, DiagnosticEventId.SECONDARY_OUTPUT, "$label key accepted")
        listener.onStatusChanged(this)
    }

    fun onNewBitrate(bitrate: Long) {
        when (val routing = router.onNewBitrate(token, bitrate, stopping(), confirmed)) {
            BitrateRouting.None -> { }
            BitrateRouting.Zero -> {
                bitrateBps = 0L
                lastPositiveBitrateMs = 0L
                if (!confirmed) {
                    detail = "connected • waiting for frames"
                    listener.onStatusChanged(this)
                }
            }
            is BitrateRouting.Positive -> {
                bitrateBps = routing.bitrate
                lastPositiveBitrateMs = clockMs()
                // A positive audio-inclusive bitrate is not video confirmation.
            }
        }
    }

    /** Called on the service heartbeat with current-generation local video evidence. */
    fun onVideoEvidence(ready: Boolean) {
        if (!ready || confirmed || failed || stopping()) return
        if (!router.onVideoConfirmed(token, stopping())) return
        confirmOutput("local AVC configuration and keyframe written; receiver unverified")
    }

    private fun handleRecoveryEffect(effect: RecoveryEffect) {
        when (effect) {
            is RecoveryEffect.Publish -> {
                bitrateBps = 0L
                lastPositiveBitrateMs = 0L
                val attempt = driver.state.attemptsUsed + 1
                detail = "retry $attempt of ${StreamConnectionPolicy.MAX_ATTEMPTS}"
                listener.onDiagnostic(
                    this, DiagnosticEventId.RETRY_SCHEDULED,
                    "$label attempt $attempt of ${StreamConnectionPolicy.MAX_ATTEMPTS} " +
                        "in ${StreamConnectionPolicy.retryDelayMs(attempt)}ms"
                )
                listener.onStatusChanged(this)
            }
            is RecoveryEffect.Stop -> failOutput(effect.message)
            RecoveryEffect.None -> { }
        }
    }

    private fun confirmOutput(how: String) {
        if (confirmed || failed) return
        confirmed = true
        recoveredAwaitingVideo = false
        detail = ""
        startupDeadlineMs = 0L
        listener.onDiagnostic(
            this, DiagnosticEventId.SECONDARY_CONFIRMED, "$label first frames ($how)"
        )
        listener.onStatusChanged(this)
    }

    private fun failOutput(message: String) {
        if (failed) return
        failed = true
        failureDetail = shortReason(message)
        confirmed = false
        bitrateBps = 0L
        lastPositiveBitrateMs = 0L
        detail = ""
        startupDeadlineMs = 0L
        driver.onStop()
        timer.cancel()
        listener.onDiagnostic(this, DiagnosticEventId.SECONDARY_FAILED, "$label: $message")
        listener.onFailed(this, message)
    }

    private fun shortReason(message: String): String {
        val flat = message.replace('\n', ' ').trim()
        if (flat.isEmpty()) return "connection failed"
        val first = flat.split(". ").firstOrNull()?.trim().orEmpty()
        val picked = if (first.isEmpty()) flat else first
        return if (picked.length <= 90) picked else picked.take(90) + "…"
    }

    companion object {
        /** Startup bitrate bound per extra output (same as primary/secondary). */
        const val STARTUP_TIMEOUT_MS = 25_000L
    }
}

/** Socket seam behind one extra engine output (library lives here in prod). */
interface ExtraOutputSocket {
    fun connect(url: String)
    fun disconnect()
    fun setReTries(count: Int)

    /** Returns the library retry acceptance (false = budget consumed). */
    fun reTry(reason: String): Boolean
}

/** Counter seam behind one extra engine output (prod wraps the stream client). */
interface ExtraOutputTelemetry {
    /** Stable client generation; the production adapter supplies this around sampling. */
    fun transportGeneration(): Long? = null
    fun bytesSend(): Long
    fun sentVideo(): Long
    fun sentAudio(): Long
    fun droppedVideo(): Long
    fun droppedAudio(): Long
    fun queueItems(): Int
    fun queueBytesOut(): Long
    fun congested(): Boolean
    /** DeliveryStats generation and per-media socket-write stamps for video-specific stall detection. */
    fun deliveryGeneration(): Long? = null
    fun lastVideoMs(): Long? = null
    fun lastAudioMs(): Long? = null
}
