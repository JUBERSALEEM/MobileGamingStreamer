package com.jubersaleem.mobilegamingstreamer.direct

/**
 * P0 GO-LIVE startup phase policy (pure): maps ACTIVITY-side flow
 * events to the user-visible Direct phase + detail, so a failed GO
 * LIVE can never decay into a misleading IDLE.
 *
 * Why this exists: before the RTMP service starts, ONLY the activity
 * knows the startup stage (preparing → auth → provisioning → capture
 * consent → handoff). The old code wrote failures into the transient
 * status string alone — the Direct phase badge stayed IDLE, a denied
 * microphone permission hung the flow forever, and process recreation
 * wiped the evidence. This policy makes the activity-side transitions
 * explicit and unit-testable:
 *
 * ```
 * IDLE/FAILED/COMPLETED --ProvisionStart--> PROVISIONING
 * PROVISIONING --AuthWait--> PROVISIONING (detail: sign-in)
 * PROVISIONING --ProvisionOk--> PROVISIONING (detail: awaiting consent)
 * PROVISIONING --AuthTerminal|ProvisionFailed|ConsentDenied|
 *               MicDenied|RoutingRefused--> FAILED (reason kept)
 * PROVISIONING --StartDispatched--> STARTING (service owns from here)
 * any --StoppedBeforeStart--> COMPLETED
 * FAILED --ProvisionStart--> PROVISIONING (deterministic retry)
 * ```
 *
 * Once STARTING is emitted the SERVICE owns the phase (its broadcasts
 * carry EXTRA_STATUS_DIRECT_PHASE); late activity-side events are
 * ignored so a stale callback can never rewrite a live startup.
 *
 * Pure Kotlin, no Android dependencies.
 */
object GoLivePhasePolicy {

    /** Phases re-exported for callers (same strings the service uses). */
    val PHASE_IDLE = DirectLifecycle.DirectPhase.IDLE
    val PHASE_PROVISIONING = DirectLifecycle.DirectPhase.PROVISIONING
    val PHASE_STARTING = DirectLifecycle.DirectPhase.STARTING
    val PHASE_FAILED = DirectLifecycle.DirectPhase.FAILED
    val PHASE_COMPLETED = DirectLifecycle.DirectPhase.COMPLETED

    /** Where a failure happened (diagnostics; never key material). */
    object Stage {
        const val AUTH = "AUTH"
        const val DIRECT_PROVISIONING = "DIRECT_PROVISIONING"
        const val CONSENT = "CONSENT"
        const val MIC_PERMISSION = "MIC_PERMISSION"
        const val OUTPUT_ROUTING = "OUTPUT_ROUTING"
        const val START_DISPATCH = "START_DISPATCH"
    }

    sealed interface Event {
        /** GO LIVE tapped with a YouTube leg (from IDLE/FAILED/COMPLETED). */
        data object ProvisionStart : Event

        /** The sign-in UI opened; the one-shot resume owns the outcome. */
        data object AuthWait : Event

        /** Auth cannot proceed (budget spent / link setup failed / open failed). */
        data class AuthTerminal(val message: String) : Event

        /** Provisioning answered with a failure (Google quota, local
         *  guardrail, network, auth — the message already classifies). */
        data class ProvisionFailed(val message: String) : Event

        /** Bound broadcast + stream; capture consent is next. */
        data object ProvisionOk : Event

        /** startForegroundService(ACTION_START) was actually called. */
        data object StartDispatched : Event

        /** The system capture picker was dismissed without consent. */
        data object ConsentDenied : Event

        /** Microphone permission denied (GO LIVE cannot continue). */
        data object MicDenied : Event

        /** The output plan refused this combination (per-destination). */
        data class RoutingRefused(val message: String) : Event

        /** The user STOPPED while the startup flow was still pre-service. */
        data object StoppedBeforeStart : Event

        /** startForegroundService itself threw — the service never started. */
        data class ServiceStartFailed(val message: String) : Event

        /** Back to IDLE (fresh session bookkeeping). */
        data object Reset : Event
    }

    data class Outcome(
        val phase: String,
        val detail: String,
        /** Failure stage for the persisted record (null = not a failure). */
        val failureStage: String? = null
    )

    /**
     * Decide the next (phase, detail) for one flow event. Unknown or
     * stale transitions return the CURRENT phase unchanged — a late
     * callback from an abandoned attempt can never rewrite the state
     * of the live attempt, and STARTING is service-owned.
     */
    fun decide(current: String, event: Event): Outcome = when (event) {
        is Event.ProvisionStart -> when (current) {
            PHASE_IDLE, PHASE_FAILED, PHASE_COMPLETED -> Outcome(
                PHASE_PROVISIONING, "Preparing your YouTube broadcast…"
            )
            // Duplicate GO LIVE while a startup is already preparing:
            // rejected — the current attempt owns the phase.
            else -> Outcome(current, "")
        }
        is Event.AuthWait -> if (current == PHASE_PROVISIONING) {
            Outcome(PHASE_PROVISIONING, "Waiting for YouTube sign-in…")
        } else {
            Outcome(current, "")
        }
        is Event.AuthTerminal -> if (current == PHASE_PROVISIONING) {
            Outcome(PHASE_FAILED, event.message, Stage.AUTH)
        } else {
            Outcome(current, "")
        }
        is Event.ProvisionFailed -> if (current == PHASE_PROVISIONING) {
            Outcome(PHASE_FAILED, event.message, Stage.DIRECT_PROVISIONING)
        } else {
            Outcome(current, "")
        }
        is Event.ProvisionOk -> if (current == PHASE_PROVISIONING) {
            Outcome(
                PHASE_PROVISIONING,
                "YouTube broadcast ready — waiting for screen capture consent…"
            )
        } else {
            Outcome(current, "")
        }
        is Event.StartDispatched -> if (current == PHASE_PROVISIONING) {
            // The service confirms its own STARTING/LIVE/FAILED from
            // here; the activity stops writing phases.
            Outcome(PHASE_STARTING, "Starting encoder and RTMP connection…")
        } else {
            Outcome(current, "")
        }
        is Event.ConsentDenied -> if (current == PHASE_PROVISIONING) {
            Outcome(
                PHASE_FAILED,
                "Screen sharing permission was not granted",
                Stage.CONSENT
            )
        } else {
            Outcome(current, "")
        }
        is Event.MicDenied -> if (current == PHASE_PROVISIONING) {
            // Only the YouTube leg tracks the Direct phase; a manual
            // RTMP leg stays IDLE (YouTube is NOT_REQUIRED there).
            Outcome(
                PHASE_FAILED,
                "Microphone permission is required to go live",
                Stage.MIC_PERMISSION
            )
        } else {
            Outcome(current, "")
        }
        is Event.RoutingRefused -> if (current == PHASE_PROVISIONING) {
            Outcome(PHASE_FAILED, event.message, Stage.OUTPUT_ROUTING)
        } else {
            Outcome(current, "")
        }
        is Event.StoppedBeforeStart -> when (current) {
            PHASE_PROVISIONING, PHASE_STARTING -> Outcome(
                PHASE_COMPLETED, "Stopped before the stream started"
            )
            else -> Outcome(current, "")
        }
        is Event.ServiceStartFailed -> if (current == PHASE_STARTING) {
            // The dispatch threw: the service never started, so the
            // activity reclaims ownership and records the failure.
            Outcome(PHASE_FAILED, event.message, Stage.START_DISPATCH)
        } else {
            Outcome(current, "")
        }
        is Event.Reset -> Outcome(PHASE_IDLE, "")
    }

    /**
     * The persisted failure-record line (diagnostics): the exact stage,
     * the preserved reason, and whether the RTMP start action was ever
     * dispatched — so "RTMP failed" is never claimed when the app
     * failed BEFORE dispatching its start action.
     */
    data class FailureRecord(
        val stage: String,
        val reason: String,
        val startDispatched: Boolean
    )

    fun failureLine(record: FailureRecord): String =
        "Stage: " + record.stage +
            " • RTMP start dispatched: " + (if (record.startDispatched) "yes" else "no") +
            " • " + record.reason
}
