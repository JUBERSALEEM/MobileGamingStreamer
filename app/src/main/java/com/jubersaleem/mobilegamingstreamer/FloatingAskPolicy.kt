package com.jubersaleem.mobilegamingstreamer

/**
 * Floating-overlay ask policy for GO LIVE (urgent YouTube regression fix).
 *
 * THE BUG THIS KILLS: `prepareFloatingForGoLive()` used to (a) overwrite
 * the primary YouTube startup status when the overlay permission was
 * missing and (b) launch the system overlay-settings screen IN THE MIDDLE
 * of GO LIVE — burying the sign-in / consent UI; on return, `onResume`
 * wrote its own status over whatever the provisioning stage had said.
 * The user lost the real streaming state and error.
 *
 * New contract (pure, tested):
 *  - Overlay permission GRANTED at GO LIVE: pre-arm the service (auto
 *    show on first confirmed delivery). No status write — the primary
 *    stage owns the status line.
 *  - Missing while the startup flow is PENDING (provisioning, sign-in,
 *    projection consent, starting): DEFER — no settings launch, no
 *    status write, one breadcrumb. Streaming is never redirected for an
 *    optional overlay.
 *  - Missing while IDLE: ASK — launch the settings screen once per GO
 *    LIVE attempt and only then may a status line be written.
 *  - Returning from settings: a GRANT arms the service; a status write
 *    happens ONLY when the primary flow is not pending (idle), so the
 *    streaming stage's message always wins.
 *
 * Pure Kotlin with no Android dependencies; covered by JVM unit tests.
 */
object FloatingAskPolicy {

    enum class Action { ARM, DEFER, ASK }

    data class Decision(
        val action: Action,
        /** true when the caller may write a status line (idle only). */
        val mayWriteStatus: Boolean,
        val crumb: String?
    )

    /**
     * Decision at GO LIVE.
     *
     * @param overlayGranted SYSTEM_ALERT_WINDOW already granted.
     * @param startupPending true while the GO LIVE flow is mid-flight
     *        (provisioning / sign-in / projection consent / starting).
     */
    fun decideAtGoLive(overlayGranted: Boolean, startupPending: Boolean): Decision = when {
        overlayGranted -> Decision(
            Action.ARM, false,
            "floating: armed at GO LIVE"
        )
        startupPending -> Decision(
            Action.DEFER, false,
            "floating: ask deferred — streaming startup owns the UI"
        )
        else -> Decision(
            Action.ASK, true,
            "floating: asking for overlay permission (idle)"
        )
    }

    /**
     * Decision when the activity resumes after visiting the overlay
     * settings screen.
     *
     * @param overlayGranted the grant state NOW.
     * @param startupPending true while the GO LIVE flow is mid-flight —
     *        the primary stage's status must never be overwritten here.
     */
    fun decideOnResume(overlayGranted: Boolean, startupPending: Boolean): Decision = when {
        startupPending -> Decision(
            Action.ARM.takeIf { overlayGranted } ?: Action.DEFER,
            false,
            null
        )
        overlayGranted -> Decision(Action.ARM, true, null)
        else -> Decision(Action.DEFER, true, null)
    }
}
