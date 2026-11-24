package com.jubersaleem.mobilegamingstreamer.direct

/**
 * N3 YouTube Direct session lifecycle (pure).
 *
 * The control-plane state of ONE "stream to YouTube with the linked
 * account" session: provision (reuse-or-create broadcast + stream +
 * bind) → hand the RTMP address + key to the broadcast service →
 * confirm live on first frames → complete on stop. The RTMP key
 * itself NEVER enters this state — it travels memory-only from the
 * provisioning result into the service intent.
 *
 * ```
 * IDLE → PROVISIONING → READY → GOING_LIVE → LIVE → COMPLETING → IDLE
 *              ↓                                              (ack always
 *            FAILED ──(retry/reselect)──→ PROVISIONING         lands home)
 * ```
 *
 * Transition calls are best-effort hardening (YouTube auto-starts a
 * bound broadcast when ingest arrives, and auto-completes when it
 * ends): a failed transition is recorded as [DirectSession.warning]
 * and NEVER fails a live session. Only provisioning failures reach
 * [DirectSession.failure], and only from PROVISIONING.
 *
 * Pure Kotlin with no Android dependencies.
 */
object DirectLifecycle {
    /** User-facing Direct broadcast phase (authoritative for UI/diagnostics). */
    object DirectPhase {
        const val IDLE = "IDLE"
        const val PROVISIONING = "PROVISIONING"
        const val STARTING = "STARTING"
        const val LIVE = "LIVE"
        const val RECONNECTING = "RECONNECTING"
        const val STOPPING = "STOPPING"
        const val FAILED = "FAILED"
        const val COMPLETED = "COMPLETED"
    }

    enum class Phase {
        /** Nothing provisioned; the only state GO LIVE may start from. */
        IDLE,
        /** API calls in flight (reuse-or-create + bind). */
        PROVISIONING,
        /** Bound broadcast + stream; RTMP handoff armed. */
        READY,
        /** Service started with the provisioned URL; frames not yet seen. */
        GOING_LIVE,
        /** First frames confirmed on the provisioned output. */
        LIVE,
        /** Stop requested; complete-transition in flight. */
        COMPLETING,
        /** Provisioning failed; holds the honest reason. */
        FAILED
    }

    data class Session(
        val phase: Phase = Phase.IDLE,
        /** Data API broadcast id (safe to log: not key material). */
        val broadcastId: String? = null,
        /** Watch-page video id once known (null until YouTube assigns one). */
        val videoId: String? = null,
        val title: String = "",
        /** Fatal provisioning failure (FAILED only). */
        val failure: DirectErrors.Failure? = null,
        /** Non-fatal control-plane warning (a failed transition on a live session). */
        val warning: String? = null,
        /** Quota units spent by this session's control plane. */
        val quotaSpent: Int = 0
    )

    sealed interface Event {
        /** GO LIVE with a YouTube destination (from IDLE or FAILED). */
        data object StartProvision : Event

        /** Provisioning answered with a bound broadcast (no key material). */
        data class Provisioned(
            val broadcastId: String,
            val videoId: String?,
            val title: String,
            val quotaSpent: Int
        ) : Event

        /** Provisioning failed (fatal only while PROVISIONING). */
        data class Fail(val failure: DirectErrors.Failure) : Event

        /** Service started with the provisioned URL. */
        data object Handoff : Event

        /** First frames confirmed on the provisioned output. */
        data object ConfirmLive : Event

        /** Live→complete transition answered (success OR best-effort done). */
        data object CompleteAck : Event

        /** The live session needs its video id filled in late. */
        data class VideoId(val videoId: String) : Event

        /** User stopped / session torn down. */
        data object Stop : Event

        /** Back to IDLE (fresh GO LIVE, or after FAILED/COMPLETING). */
        data object Reset : Event
    }

    /** Pure reducer. Unknown transitions return the session unchanged. */
    fun reduce(session: Session, event: Event): Session {
        return when (event) {
            is Event.StartProvision -> when (session.phase) {
                Phase.IDLE, Phase.FAILED -> Session(
                    phase = Phase.PROVISIONING,
                    quotaSpent = session.quotaSpent
                )
                else -> session
            }
            is Event.Provisioned -> if (session.phase == Phase.PROVISIONING) {
                Session(
                    phase = Phase.READY,
                    broadcastId = event.broadcastId,
                    videoId = event.videoId,
                    title = event.title,
                    quotaSpent = session.quotaSpent + event.quotaSpent
                )
            } else {
                session
            }
            is Event.Fail -> when (session.phase) {
                // Fatal: nothing was provisioned, GO LIVE cannot proceed.
                Phase.PROVISIONING -> session.copy(
                    phase = Phase.FAILED,
                    failure = event.failure,
                    warning = null
                )
                // Non-fatal anywhere else (a transition stumbled on a
                // session that is already working): recorded, never fatal.
                Phase.READY, Phase.GOING_LIVE, Phase.LIVE, Phase.COMPLETING ->
                    session.copy(warning = event.failure.message)
                Phase.IDLE, Phase.FAILED -> session
            }
            is Event.Handoff -> if (session.phase == Phase.READY) {
                session.copy(phase = Phase.GOING_LIVE)
            } else {
                session
            }
            is Event.ConfirmLive -> when (session.phase) {
                Phase.GOING_LIVE, Phase.READY -> session.copy(phase = Phase.LIVE)
                else -> session
            }
            is Event.VideoId -> if (session.phase == Phase.GOING_LIVE ||
                session.phase == Phase.LIVE
            ) {
                session.copy(videoId = event.videoId.ifBlank { session.videoId })
            } else {
                session
            }
            is Event.CompleteAck -> if (session.phase == Phase.COMPLETING) {
                Session(quotaSpent = session.quotaSpent)
            } else {
                session
            }
            is Event.Stop -> when (session.phase) {
                // Stop from a live/arming session opens the completing
                // window; from anywhere else it just clears home.
                Phase.GOING_LIVE, Phase.LIVE ->
                    session.copy(phase = Phase.COMPLETING, warning = null)
                else -> Session(quotaSpent = session.quotaSpent)
            }
            is Event.Reset -> Session(quotaSpent = session.quotaSpent)
        }
    }

    /** True once a bound broadcast exists and frames may flow. */
    fun isOnAir(session: Session): Boolean =
        session.phase == Phase.GOING_LIVE || session.phase == Phase.LIVE

    /** Broadcast id to transition, or null outside the live window. */
    fun liveBroadcastId(session: Session): String? =
        if (session.phase == Phase.GOING_LIVE || session.phase == Phase.LIVE ||
            session.phase == Phase.COMPLETING
        ) {
            session.broadcastId
        } else {
            null
        }
}
