package com.jubersaleem.mobilegamingstreamer

/**
 * GO LIVE silent-auth continuation policy (urgent YouTube regression fix).
 *
 * THE BUG THIS KILLS: a silent token mint that answers "needs interaction"
 * opened [YouTubeAuthActivity] unconditionally — but that activity
 * finishes instantly when the provider is ALREADY authorized, the resume
 * handler then saw Authorized and restarted the whole flow, the next mint
 * answered "needs interaction" again… an unbounded loop where GO LIVE
 * "attempts connecting" forever with no error.
 *
 * The decision is now a pure function with a HARD BOUND: one interactive
 * sign-in round per GO LIVE startup generation, ever. Every outcome has
 * an explicit, honest message; nothing loops, nothing swallows.
 *
 * Pure Kotlin with no Android dependencies; covered by JVM unit tests.
 */
object GoLiveAuthContinuation {

    /** Maximum interactive sign-in rounds per GO LIVE generation. */
    const val MAX_INTERACTIVE_ROUNDS = 1

    enum class Action {
        /** Open the interactive sign-in (round 1, provider link armed). */
        OPEN_SIGN_IN,
        /** Do NOT open anything: the account is already authorized, so
         * opening would bounce instantly and loop. Terminate this round
         * with the honest remedy instead. */
        ALREADY_AUTHORIZED_STOP,
        /** The interactive budget for this generation is spent. Stop. */
        INTERACTIVE_BUDGET_SPENT,
        /** The auth activity could not be opened. Stop with an explicit message. */
        OPEN_FAILED,
        /** Enabling the provider / arming the link threw. Stop with an explicit message. */
        LINK_SETUP_FAILED
    }

    data class Decision(val action: Action, val message: String, val crumb: String)

    /**
     * Decide what the NeedsInteraction branch must do.
     *
     * @param alreadyAuthorized true when the chat manager already records
     *        the YouTube account as Authorized — opening the auth activity
     *        would finish instantly and (via the resume handler) restart
     *        the flow: the exact silent loop.
     * @param interactiveRoundsUsed how many sign-in activities this startup
     *        generation already opened (0 on a fresh GO LIVE).
     */
    fun decide(alreadyAuthorized: Boolean, interactiveRoundsUsed: Int): Decision {
        // The loop killer comes FIRST: an authorized account + a
        // "needs interaction" mint means Play services is re-prompting
        // for an account it already serves. Re-opening the activity can
        // never fix that; the honest remedy is a re-link or a retry.
        if (alreadyAuthorized) {
            return Decision(
                Action.ALREADY_AUTHORIZED_STOP,
                "YouTube is linked, but Google keeps asking to sign in again. " +
                    "Tap GO LIVE to retry once; if it repeats, disconnect and " +
                    "re-link YouTube in Accounts.",
                "go-live auth: needs-interaction while already authorized (no activity)"
            )
        }
        if (interactiveRoundsUsed >= MAX_INTERACTIVE_ROUNDS) {
            return Decision(
                Action.INTERACTIVE_BUDGET_SPENT,
                "Google sign-in didn't complete. Check your Google account " +
                    "in the app's Accounts page, then tap GO LIVE again.",
                "go-live auth: interactive budget spent"
            )
        }
        return Decision(
            Action.OPEN_SIGN_IN,
            "Complete Google sign-in to connect YouTube — GO LIVE resumes automatically.",
            "go-live auth: opening interactive sign-in"
        )
    }

    /** Message when [YouTubeAuthActivity.open] returned false. */
    fun openFailedMessage(): String =
        "Couldn't open the Google sign-in screen. Free up memory or restart the app, then tap GO LIVE again."

    /** Message when enabling the provider or arming the link threw. */
    fun linkSetupFailedMessage(): String =
        "YouTube sign-in could not start (account service error). Try again; " +
            "if it repeats, reconnect the account in Accounts."
}
