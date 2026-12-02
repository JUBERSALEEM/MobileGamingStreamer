package com.jubersaleem.mobilegamingstreamer

/**
 * Single source of truth for broadcast-status interpretation.
 *
 * The activity, the floating overlay and the Studio page previously matched
 * overlapping keyword lists. Unifying them here keeps every surface truthful
 * and consistent, and keeps the behaviour covered by JVM unit tests.
 *
 * Pure Kotlin with no Android dependencies.
 */
enum class BroadcastStatusKind {
    STANDBY,
    STARTING,
    /** At least one output is retrying its transport. Nothing is confirmed LIVE by this. */
    RECONNECTING,
    /** Some outputs live, some not. The session runs. It is never LIVE and never CONNECTING. */
    PARTIAL,
    DEGRADED,
    LIVE,
    ERROR
}

// "reconnect" covers the socket-recovery lines ("Reconnecting…",
// "Reconnected …"). Deliberately NOT "retry": the terminal failure line ends
// with "…and retry." and must keep classifying as ERROR, not STARTING.
private val STARTING_KEYWORDS = listOf(
    "preparing",
    "encoder ready",
    "connecting",
    "rtmp connected",
    "waiting for",
    "stream key accepted",
    "reconnect",
    "60 fps unavailable",
    // A dual session with some outputs still connecting or dropped. It is
    // running but never LIVE, so every "running" check must include it.
    BroadcastStatusMessages.PARTLY_LIVE_PREFIX
)

private val ERROR_KEYWORDS = listOf(
    "failed",
    "error",
    "invalid",
    "authentication",
    "unable to",
    "stall"
)

/**
 * P0 GO-LIVE: the user-visible Direct-phase line (Studio GO LIVE card).
 * Null when nothing is worth showing (IDLE with no detail). The phase
 * string is one of [com.jubersaleem.mobilegamingstreamer.direct.DirectLifecycle.DirectPhase];
 * the detail is the preserved failure reason or the in-flight stage —
 * never key material. Pure; unit-tested.
 */
fun directPhaseLine(phase: String, detail: String): String? {
    val trimmed = detail.trim()
    return when {
        phase == "FAILED" ->
            "YouTube Direct: FAILED — " + (if (trimmed.isBlank()) "startup stopped" else trimmed)
        phase == "IDLE" && trimmed.isBlank() -> null
        trimmed.isBlank() -> "YouTube Direct: $phase"
        else -> "YouTube Direct: $phase — $trimmed"
    }
}

/** True while the service reports a transitional pre-live phase. */
fun isStartingBroadcastMessage(message: String): Boolean =
    STARTING_KEYWORDS.any { message.contains(it, ignoreCase = true) }

/**
 * Authoritative service status lines (Phase G1). The broadcast service
 * publishes exactly these strings — never a copied literal — so the
 * classifier above and its tests always judge the real user-facing wording.
 * Dynamic per-tick lines (LIVE bitrate/fps, target bitrate) are not part of
 * this contract: they classify through the live flag, not their text. The
 * capture-interruption lines stay owned by
 * [com.jubersaleem.mobilegamingstreamer.capture.CaptureSessionPolicy],
 * which the service references directly instead of duplicating.
 *
 * Pure Kotlin with no Android dependencies.
 */
object BroadcastStatusMessages {
    const val DEGRADED_PREFIX = "DEGRADED — "
    const val STARTUP_TIMEOUT_STOP =
        "No outgoing video bitrate after 25 seconds. Encoder or RTMP startup failed."
    const val STALL_STOP =
        "Stream output stalled for 20 seconds. Check your network, then tap GO LIVE and approve a fresh screen-capture session."
    const val NO_ACTIVE_STREAM = "No active stream to adjust"
    const val INVALID_SETUP = "Invalid stream setup"
    const val PREPARING_ENCODER = "Preparing video encoder…"
    const val CONNECTING = "Connecting to streaming server…"
    const val RECONNECTED_WAITING = "Reconnected • Waiting for video frames"
    const val RTMP_CONNECTED_WAITING = "RTMP connected • Waiting for video frames"
    const val DISCONNECTED = "Broadcast disconnected. Tap GO LIVE to start a fresh capture session."
    const val AUTH_FAILED = "Stream authentication failed. Check the stream key."
    const val KEY_ACCEPTED = "Stream key accepted"
    const val CONNECTED_WAITING = "Connected • Waiting for outgoing video"
    const val STOPPED = "Broadcast stopped"
    const val SERVICE_STOPPED = "Broadcast service stopped"
    const val SCENE_SWITCHED = "Scene switched"
    const val SCENE_SWITCH_FAILED = "Scene switch failed • Keeping current video"
    const val UNABLE_TO_START_PREFIX = "Unable to start: "

    /**
     * A dual session where at least one output is delivering and at least one
     * is not. It is never reported as LIVE. The prefix lets the overlay show a
     * PARTIAL state with a working stop control.
     */
    const val PARTLY_LIVE_PREFIX = "Partly live"

    /**
     * Dual-session aggregate line while at least one output is retrying on its
     * own. Only this prefix maps to RECONNECTING: a single-output retry keeps its
     * existing wording and label, so Custom RTMP and YouTube Direct are unchanged.
     */
    const val DUAL_RECONNECTING_PREFIX = "Reconnecting · "

    fun partlyLive(live: Int, total: Int): String = "$PARTLY_LIVE_PREFIX ($live of $total)"

    /** Transitional encoder-ready line with the active profile label. */
    fun encoderReadyMessage(profileLabel: String): String =
        "Encoder ready • $profileLabel • Connecting…"

    /**
     * M4/M7 variant when the prepare-and-fallback ladder stepped down
     * from the requested profile. Keeps the "encoder ready" and
     * "connecting" keywords so STARTING classification is unchanged.
     */
    fun encoderFallbackMessage(actualLabel: String, requestedLabel: String): String =
        "Encoder ready • $actualLabel (fell back from $requestedLabel) • Connecting…"

    /** Loud single-shot notice when the scene path fails over to the default source. */
    fun sceneFallbackMessage(reason: String): String =
        "Scene source failed ($reason). Using ScreenSource fallback."
}

/**
 * Displayed product version. This must match `versionName` in
 * `app/build.gradle.kts`; `scripts/verify_release_readiness.py` enforces it
 * so the in-app build badge and legal pages can never drift from the release.
 */
const val MgsVersionName = "0.5.73"

/**
 * One concise TalkBack announcement per broadcast-state transition. The
 * activity calls this only when [classifyBroadcastStatus] changes, so the
 * two-second bitrate ticks never spam the accessibility stream.
 */
fun broadcastAnnouncement(kind: BroadcastStatusKind, message: String): String =
    when (kind) {
        BroadcastStatusKind.DEGRADED -> "Video delivery degraded. $message"
        BroadcastStatusKind.LIVE -> "You are live"
        BroadcastStatusKind.PARTIAL -> "Partly live. Some destinations are not connected"
        BroadcastStatusKind.RECONNECTING -> "Reconnecting to stream"
        BroadcastStatusKind.STARTING -> "Connecting to stream"
        BroadcastStatusKind.ERROR -> "Broadcast error. $message"
        BroadcastStatusKind.STANDBY -> "Broadcast stopped"
    }

/**
 * Classifies a status line. A confirmed live session always wins; a starting
 * phase wins over stale text; otherwise error keywords surface failures
 * instead of leaving the UI on a misleading standby label.
 */
fun classifyBroadcastStatus(message: String, active: Boolean, starting: Boolean): BroadcastStatusKind =
    when {
        message.startsWith(BroadcastStatusMessages.DEGRADED_PREFIX) -> BroadcastStatusKind.DEGRADED
        active -> BroadcastStatusKind.LIVE
        // Matched by prefix BEFORE the keyword lists: the partial line also contains
        // per-output wording (e.g. "failed", "connecting") that must not decide it.
        message.startsWith(BroadcastStatusMessages.PARTLY_LIVE_PREFIX) -> BroadcastStatusKind.PARTIAL
        // Only the dual aggregate's own retry line is RECONNECTING. The single-output
        // retry line ("Reconnecting to streaming server…") keeps its existing STARTING kind.
        starting && message.startsWith(BroadcastStatusMessages.DUAL_RECONNECTING_PREFIX) ->
            BroadcastStatusKind.RECONNECTING
        starting -> BroadcastStatusKind.STARTING
        ERROR_KEYWORDS.any { message.contains(it, ignoreCase = true) } -> BroadcastStatusKind.ERROR
        else -> BroadcastStatusKind.STANDBY
    }

/**
 * Session elapsed label from the service-published wall start
 * (mm:ss under an hour, h:mm:ss past it; "—" when the session
 * never started). Pure — the dashboards tick `nowMs` themselves.
 */
fun formatSessionElapsed(wallStartMs: Long, nowMs: Long): String {
    if (wallStartMs <= 0L) return "—"
    val secs = ((nowMs - wallStartMs) / 1000L).coerceAtLeast(0L)
    val hours = secs / 3600L
    val mins = (secs % 3600L) / 60L
    val rest = secs % 60L
    fun two(value: Long) = value.toString().padStart(2, '0')
    return if (hours > 0L) "$hours:${two(mins)}:${two(rest)}" else "${two(mins)}:${two(rest)}"
}

/**
 * Chat-this-session dashboard line from the exact per-provider
 * session counters (independent of the bounded bus ring, the
 * viewer stats, and the clock). Negative inputs coerce to zero.
 */
fun sessionChatLine(yt: Long, tw: Long): String {
    val youTube = yt.coerceAtLeast(0L)
    val twitch = tw.coerceAtLeast(0L)
    val total = youTube + twitch
    if (total <= 0L) return "Chat this session: 0"
    return "Chat this session: $total (YT $youTube • TW $twitch)"
}

/**
 * Microphone-source labels for the Audio diagnostics card.
 *
 * Values mirror android.media.MediaRecorder.AudioSource and are verified
 * against the framework constants by unit tests, so this file stays free of
 * Android imports and safe to exercise on the JVM.
 */
object AudioRouteLabels {
    const val SOURCE_DEFAULT = 0
    const val SOURCE_MIC = 1
    const val SOURCE_VOICE_RECOGNITION = 6
    const val SOURCE_NONE = -1

    fun micSourceLabel(source: Int): String = when (source) {
        SOURCE_DEFAULT -> "DEFAULT"
        SOURCE_MIC -> "MIC"
        SOURCE_VOICE_RECOGNITION -> "VOICE_RECOGNITION"
        else -> "—"
    }
}
