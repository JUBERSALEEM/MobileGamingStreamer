package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Capture-session phase, owned by the broadcast service and decided by
 * [CaptureSessionPolicy]. This is the video-capture half of the P0-C
 * state split: the RTMP broadcast half stays on the existing
 * [StreamPhase] (IDLE/STARTING≈CONNECTING/LIVE/RECONNECTING/STOPPING/
 * STOPPED, with FAILED expressed as a terminal message plus the stop
 * transition — no second broadcast model). Capture may die and recover
 * while the broadcast phase never leaves LIVE.
 *
 * There is deliberately no PERMISSION_REVOKED state: Android reports no
 * reason code on `MediaProjection.Callback.onStop()`, so a revoked
 * permission, a closed single-app task, and "Stop sharing" in system UI
 * are indistinguishable and share the interruption path honestly.
 * REQUESTING_PERMISSION is activity-local (the consent activity is
 * showing); the service only ever publishes the other five.
 *
 * Pure Kotlin with no Android dependencies.
 */
enum class CapturePhase {
    NOT_STARTED,
    REQUESTING_PERMISSION,
    ACTIVE,
    TEMPORARILY_UNAVAILABLE,
    REAUTHORIZATION_REQUIRED,
    RECOVERING
}

/**
 * Capture-session snapshot.
 *
 * [phase] tracks the capture producer lifecycle; [captureGeneration] advances on
 * initial start and each fresh-consent reauthorization; [awaitingDownstreamProof]
 * remains true after producer resumption until every non-terminal active
 * destination has verified current-generation capture-to-codec-to-socket video
 * and post-binding audio delivery ([verifiedDestinations]).
 */
data class CaptureSessionState(
    val phase: CapturePhase = CapturePhase.NOT_STARTED,
    val captureGeneration: Long = 0L,
    val awaitingDownstreamProof: Boolean = false,
    val verifiedDestinations: Set<String> = emptySet()
) {
    val isDownstreamRecoveryVerified: Boolean
        get() = phase == CapturePhase.ACTIVE && !awaitingDownstreamProof
}

/**
 * Pure capture-lifecycle decisions for BGMI close/reopen continuity.
 *
 * Every transition is total and defensive: a transition requested from
 * an illegal source phase returns the input unchanged, so a stray or
 * duplicate event (double consent result, late timeout, stop racing an
 * attach) can never corrupt the phase. The service executes the
 * returned snapshot's meaning with its Android resources; the policy
 * never touches them.
 *
 * Pure Kotlin with no Android dependencies; covered by JVM unit tests.
 */
object CaptureSessionPolicy {
    /**
     * Bound for the RECOVERING window: a successful source swap that
     * yields no post-attach frame signal within this long falls back
     * to REAUTHORIZATION_REQUIRED. The broadcast is never stopped by
     * this bound — only the capture phase retreats.
     */
    const val REAUTH_TIMEOUT_MS = 25_000L

    /** Published when a live session's projection ends. RTMP untouched. */
    const val CAPTURE_INTERRUPTED_MESSAGE =
        "Screen capture ended. Reconnect screen capture to resume video; check destination status for the broadcast."

    /** Published while a fresh consent result is being attached. */
    const val CAPTURE_RECOVERING_MESSAGE =
        "Capture reconnecting • Waiting for video frames"

    /**
     * Honest, user-facing explanation for the live HUD when Android ends a
     * screen-capture session. `MediaProjection.Callback.onStop()` carries NO
     * reason code: revocation, "Stop sharing" in the system banner, another
     * capture app, or a locked/closed game are indistinguishable here. Never
     * assert one of those as the proven cause, and never claim a temperature
     * or thermal cause from this callback.
     */
    fun captureInterruptionExplanation(phase: CapturePhase, source: String? = null): String = when (phase) {
        CapturePhase.RECOVERING ->
            "Capture reconnecting • Waiting for a fresh producer frame. RTMP and audio are retained."
        CapturePhase.REAUTHORIZATION_REQUIRED ->
            "Screen-capture permission was not granted. Video cannot resume until you reconnect capture. " +
                "RTMP and audio are retained."
        else -> buildString {
            append("Android ended screen sharing. The OS supplies no reason code, so the exact cause cannot be confirmed here. ")
            append("Common causes: Stop in Android's sharing banner, another app taking screen capture, or a locked/closed screen. ")
            append("Video is paused; RTMP connections, encoders and audio are retained. ")
            val safe = source?.take(48)?.filter { it.isLetterOrDigit() || it in "_-.:" }
            if (!safe.isNullOrBlank()) append("Diagnostic source: $safe.")
        }
    }

    /** Published when the user denies/cancels reauthorization. */
    const val CAPTURE_REAUTH_DENIED_MESSAGE =
        "Screen-capture permission was not granted. " +
            "Video cannot resume until you reconnect capture. Check destination status or stop the broadcast."

    /** Published when an attach attempt throws or the reauth bound fires. */
    const val CAPTURE_REAUTH_FAILED_MESSAGE =
        "Capture reconnect failed. Try reconnecting again, or stop the broadcast."

    /**
     * True while video is credibly flowing: the only phase in which the
     * 20 s bitrate-stall rule may stop the session. Every other phase
     * exempts the stall stop (silence is expected while capture is
     * down, exactly like the RECONNECTING exemption).
     */
    fun isVideoFlowing(phase: CapturePhase): Boolean = phase == CapturePhase.ACTIVE

    /**
     * True while the UI must show the interruption banner with the
     * explicit Reconnect action: the broadcast is alive but video is
     * down or not yet confirmed back.
     */
    fun isInterrupted(phase: CapturePhase): Boolean = when (phase) {
        CapturePhase.TEMPORARILY_UNAVAILABLE,
        CapturePhase.REAUTHORIZATION_REQUIRED,
        CapturePhase.RECOVERING -> true
        CapturePhase.NOT_STARTED,
        CapturePhase.REQUESTING_PERMISSION,
        CapturePhase.ACTIVE -> false
    }

    /** Initial projection obtained: capture producer is live; downstream proof is pending. */
    fun onCaptureStarted(state: CaptureSessionState): CaptureSessionState =
        if (state.phase == CapturePhase.NOT_STARTED) state.copy(
            phase = CapturePhase.ACTIVE,
            captureGeneration = state.captureGeneration + 1L,
            awaitingDownstreamProof = true,
            verifiedDestinations = emptySet()
        )
        else state

    /**
     * Current-session projection `onStop()`: the session is terminal
     * (never reused), the broadcast survives. Legal from ACTIVE and
     * from RECOVERING (a fresh projection may die before its first
     * frame signal — the phase retreats instead of sticking).
     */
    fun onProjectionStopped(state: CaptureSessionState): CaptureSessionState =
        if (state.phase == CapturePhase.ACTIVE || state.phase == CapturePhase.RECOVERING) {
            state.copy(
                phase = CapturePhase.TEMPORARILY_UNAVAILABLE,
                awaitingDownstreamProof = false,
                verifiedDestinations = emptySet()
            )
        } else {
            state
        }

    /**
     * Activity-side: the user tapped Reconnect and the consent activity
     * is showing. The service never sets this (it cannot observe the
     * consent activity); it only receives the granted/denied outcome.
     */
    fun onReauthRequested(state: CaptureSessionState): CaptureSessionState =
        if (state.phase == CapturePhase.TEMPORARILY_UNAVAILABLE ||
            state.phase == CapturePhase.REAUTHORIZATION_REQUIRED
        ) {
            state.copy(phase = CapturePhase.REQUESTING_PERMISSION)
        } else {
            state
        }

    /**
     * A fresh consent result arrived and the attach attempt begins.
     * Legal from either interrupted phase and from REQUESTING (the
     * activity-local request state the grant resolves).
     */
    fun onReauthStarted(state: CaptureSessionState): CaptureSessionState =
        if (state.phase == CapturePhase.TEMPORARILY_UNAVAILABLE ||
            state.phase == CapturePhase.REAUTHORIZATION_REQUIRED ||
            state.phase == CapturePhase.REQUESTING_PERMISSION
        ) {
            state.copy(
                phase = CapturePhase.RECOVERING,
                captureGeneration = state.captureGeneration + 1L,
                awaitingDownstreamProof = true,
                verifiedDestinations = emptySet()
            )
        } else {
            state
        }

    /**
     * A real producer frame from the currently attached projection was
     * acquired: capture producer is restored. Downstream codec/socket proof
     * remains pending in [CaptureSessionState.awaitingDownstreamProof] until
     * [onDownstreamMediaVerified] confirms every active destination.
     */
    fun onFramesResumed(state: CaptureSessionState): CaptureSessionState =
        if (state.phase == CapturePhase.RECOVERING) state.copy(
            phase = CapturePhase.ACTIVE,
            awaitingDownstreamProof = true,
            verifiedDestinations = emptySet()
        )
        else state

    /**
     * Record per-destination post-recovery media lineage proof (current-generation
     * capture-to-codec-to-socket video and post-binding AAC socket write).
     * Clears [CaptureSessionState.awaitingDownstreamProof] only when all
     * non-terminal [requiredDestinations] are verified in the active generation.
     */
    fun onDownstreamMediaVerified(
        state: CaptureSessionState,
        verifiedDestinations: Set<String>,
        requiredDestinations: Set<String>
    ): CaptureSessionState {
        if (state.phase != CapturePhase.ACTIVE || !state.awaitingDownstreamProof) return state
        if (requiredDestinations.isEmpty() || requiredDestinations.any { it.isBlank() }) return state
        val validVerified = (state.verifiedDestinations + verifiedDestinations).intersect(requiredDestinations)
        val allVerified = requiredDestinations.all { it in validVerified }
        return state.copy(
            awaitingDownstreamProof = !allVerified,
            verifiedDestinations = validVerified
        )
    }

    /** Reauthorization denied/cancelled: the need for action sticks. */
    fun onConsentDenied(state: CaptureSessionState): CaptureSessionState =
        if (state.phase == CapturePhase.TEMPORARILY_UNAVAILABLE ||
            state.phase == CapturePhase.REQUESTING_PERMISSION ||
            state.phase == CapturePhase.RECOVERING
        ) {
            state.copy(
                phase = CapturePhase.REAUTHORIZATION_REQUIRED,
                awaitingDownstreamProof = false,
                verifiedDestinations = emptySet()
            )
        } else {
            state
        }

    /**
     * Attach attempt threw, or the reauth bound fired with no frame
     * signal: back to needing action, broadcast still alive. Never a
     * stop — only explicit Stop or RTMP policy may end the broadcast.
     */
    fun onReauthFailed(state: CaptureSessionState): CaptureSessionState =
        if (state.phase == CapturePhase.RECOVERING) {
            state.copy(
                phase = CapturePhase.REAUTHORIZATION_REQUIRED,
                awaitingDownstreamProof = false,
                verifiedDestinations = emptySet()
            )
        } else {
            state
        }

    /** Terminal reset for explicit stop, disconnect teardown, destroy. */
    fun onStopped(state: CaptureSessionState): CaptureSessionState =
        state.copy(
            phase = CapturePhase.NOT_STARTED,
            awaitingDownstreamProof = false,
            verifiedDestinations = emptySet()
        )
}
