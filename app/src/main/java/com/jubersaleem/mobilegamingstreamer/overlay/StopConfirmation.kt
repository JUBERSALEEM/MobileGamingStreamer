package com.jubersaleem.mobilegamingstreamer.overlay

/**
 * Two-tap confirmation for stopping a live broadcast from the floating card.
 *
 * The first tap arms the stop for [windowMs]. A second tap inside that window
 * confirms it. A tap after the window re-arms rather than stopping. Pure state,
 * so the rules are unit-testable.
 */
class StopConfirmation(private val windowMs: Long = WINDOW_MS) {

    private var armedAtMs: Long? = null
    private var armedSession: String? = null

    /** A tap at [nowMs]. Returns true only when the stop is confirmed. */
    fun onTap(nowMs: Long, session: String? = LEGACY_SESSION): Boolean {
        if (session.isNullOrBlank()) { reset(); return false }
        if (isArmed(nowMs, session)) {
            reset()
            return true
        }
        armedSession = session
        armedAtMs = nowMs
        return false
    }

    fun isArmed(nowMs: Long, session: String? = LEGACY_SESSION): Boolean {
        val at = armedAtMs ?: return false
        return !session.isNullOrBlank() && session == armedSession && nowMs - at in 0..windowMs
    }

    fun reset() {
        armedAtMs = null
        armedSession = null
    }

    companion object {
        const val WINDOW_MS = 3_000L
        private const val LEGACY_SESSION = "legacy-confirmation"
    }
}
