package com.jubersaleem.mobilegamingstreamer.capture

/**
 * M6 streaming telemetry snapshot (pure).
 *
 * One honest picture of pipeline health for the status UI, assembled
 * by the service from [StreamHealthMonitor] and published over the
 * existing status broadcast + prefs. Every field is measured:
 *
 * - [droppedVideo]/[droppedAudio] are the library's per-connection
 *   queue-full sender drops, accumulated reset-aware across
 *   reconnects by the monitor. They mean backpressure between the
 *   encoder and the socket (usually the network), NOT encoder
 *   losses — the encoder exposes no drop counter, so none is shown.
 * - [encoderOk]/[senderOk]/[networkOk] are the monitor's independent
 *   progress flags (encoder fps callbacks / frames dequeued / bytes
 *   accepted by the socket).
 * - [surfaceHint] recommends a manual Reconnect capture when the
 *   encoder went quiet mid-session (see [SurfaceRecoveryPolicy]).
 *
 * Pure Kotlin with no Android dependencies.
 */
data class StreamTelemetry(
    val health: StreamHealth = StreamHealth.UNKNOWN,
    val encoderOk: Boolean = false,
    val senderOk: Boolean = false,
    val networkOk: Boolean = false,
    val droppedVideo: Long = 0L,
    val droppedAudio: Long = 0L,
    val surfaceHint: Boolean = false
) {
    fun healthLabel(): String {
        return when (health) {
            StreamHealth.HEALTHY -> "Healthy"
            StreamHealth.DEGRADED -> "Degraded"
            StreamHealth.STALLED -> "Stalled"
            StreamHealth.RECOVERING -> "Recovering"
            StreamHealth.UNKNOWN -> "Unknown"
        }
    }

    /** True when the session shows backpressure worth telling the user. */
    fun hasPressure(): Boolean {
        return health == StreamHealth.DEGRADED ||
            health == StreamHealth.STALLED ||
            droppedVideo > 0L ||
            droppedAudio > 0L
    }

    /**
     * Status-UI lines. Drops are labeled as sender (network)
     * backpressure — never as encoder losses.
     */
    fun summaryLines(): List<String> {
        return listOf(
            "Encoder: " + if (encoderOk) "producing frames" else "quiet",
            "Sender: " + if (senderOk) "moving frames" else "quiet",
            "Network: " + if (networkOk) "accepting data" else "no confirmed flow",
            "Sender drops (network backpressure): ${droppedVideo}V / ${droppedAudio}A"
        )
    }

    companion object {
        val IDLE = StreamTelemetry()
    }
}
