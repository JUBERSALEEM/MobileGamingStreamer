package com.jubersaleem.mobilegamingstreamer.capture

/** Structured startup checkpoints; no key, endpoint or consent token is retained here. */
object StartupPipeline {
    const val CANCELLED = "startup_cancelled_attempt_v1"
    const val ATTEMPT = "startup_attempt_v1"
    /** Attempt identity with confirmed LIVE or PARTIAL output; never an endpoint. */
    const val REACHED_LIVE_ATTEMPT = "startup_reached_live_attempt_v1"
    const val STAGE = "startup_checkpoint_v1"
    const val DETAIL = "startup_checkpoint_detail_v1"
    const val UPDATED = "startup_checkpoint_elapsed_v1"
    const val EXTRA_ATTEMPT = "startup_attempt_v1"
    const val EXTRA_STAGE = "startup_checkpoint_v1"
    const val ENCODER_REPORT = "startup_prepared_profiles_v1"

    val stages = listOf("DESTINATIONS", "METADATA", "ORIENTATION", "SCENES", "RESOLUTION", "FRAMERATE", "BITRATE", "PICTURE", "OUTPUT", "REVIEW", "PREPARING", "AUDIO_PERMISSION",
        "CAPTURE_PERMISSION", "DISPATCHED", "SERVICE_RECEIVED", "VALIDATING", "CAPTURE", "ENCODER", "CONNECTING", "LIVE")

    fun timeoutMessage(stage: String, elapsedMs: Long, reachedLive: Boolean = false): String? = when {
        // Startup UI must not cancel a session that subsequently reconnects.
        // The service's session/transport policies still supervise that session.
        reachedLive || elapsedMs < 0 -> null
        stage == "PREPARING" && elapsedMs >= 120_000L ->
            "YouTube preparation did not finish within 120 seconds. Cancel and retry; check your connection and account."
        stage == "DISPATCHED" && elapsedMs >= 20_000L ->
            "Android did not acknowledge the stream-service start within 20 seconds after screen sharing. Startup has been cancelled."
        stage in listOf("SERVICE_RECEIVED", "VALIDATING", "CAPTURE", "ENCODER", "CONNECTING") && elapsedMs >= 45_000L ->
            "Startup stopped progressing at $stage for 45 seconds. Startup has been cancelled. Check the displayed stage before retrying."
        else -> null // Never time out a user reading an Android permission dialog.
    }

    fun acceptsAttempt(expected: String, received: String?): Boolean =
        expected.isNotBlank() && expected == received

    fun terminalStage(active: Boolean, message: String, starting: Boolean): String = when {
        active -> "LIVE"
        message.startsWith("Partly live") -> "PARTIAL"
        starting -> "CONNECTING"
        message == "Broadcast stopped" || message == "Broadcast service stopped" -> "STOPPED"
        else -> "ERROR"
    }
}
