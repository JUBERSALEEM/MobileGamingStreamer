package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import com.jubersaleem.mobilegamingstreamer.chat.YouTubeChatApi
import org.junit.Test

/**
 * Urgent YouTube regression: "GO LIVE attempts connecting, but nothing
 * happens." Root cause: the silent-auth NeedsInteraction branch opened the
 * auth activity unconditionally; the activity finishes instantly when the
 * account is already linked, the resume handler restarted the flow, and a
 * "needs interaction" mint looped forever with no error.
 *
 * TEST TYPE: UNIT — the decision policies are pure Kotlin (no Android
 * dependencies), so the loop killer and every user-facing outcome are
 * verified by real execution, not source strings.
 */
class GoLiveAuthContinuationTest {

    // ---- The loop killer ----

    @Test
    fun anAlreadyAuthorizedAccountNeverReopensTheSignIn() {
        val decision = GoLiveAuthContinuation.decide(
            alreadyAuthorized = true, interactiveRoundsUsed = 0
        )
        assertEquals(GoLiveAuthContinuation.Action.ALREADY_AUTHORIZED_STOP, decision.action)
        // The remedy is honest and actionable: retry once, then re-link.
        assertTrue(decision.message.contains("GO LIVE"))
        assertTrue(decision.message.contains("re-link"))
        assertFalse(decision.message.isBlank())
    }

    @Test
    fun theInteractiveSignInIsBoundedToOneRoundPerGeneration() {
        val first = GoLiveAuthContinuation.decide(false, 0)
        assertEquals(GoLiveAuthContinuation.Action.OPEN_SIGN_IN, first.action)
        // A second needs-interaction within the SAME generation stops —
        // this is the bound that makes the loop impossible.
        val second = GoLiveAuthContinuation.decide(false, 1)
        assertEquals(GoLiveAuthContinuation.Action.INTERACTIVE_BUDGET_SPENT, second.action)
        assertTrue(second.message.contains("didn't complete"))
    }

    @Test
    fun everyOutcomeCarriesABreadcrumbAndANonBlankMessage() {
        for (params in listOf(
            listOf(true, 0), listOf(true, 1), listOf(false, 0), listOf(false, 1)
        )) {
            val decision = GoLiveAuthContinuation.decide(params[0] as Boolean, params[1] as Int)
            assertTrue("crumb for $params", decision.crumb.startsWith("go-live auth:"))
            assertNotEquals("message for $params", "", decision.message)
        }
    }

    // ---- Explicit failure messages ----

    @Test
    fun openFailureAndLinkSetupFailureHaveTheirOwnMessages() {
        val open = GoLiveAuthContinuation.openFailedMessage()
        assertTrue(open.contains("Couldn't open"))
        assertTrue(open.contains("GO LIVE"))
        val link = GoLiveAuthContinuation.linkSetupFailedMessage()
        assertTrue(link.contains("could not start"))
        assertFalse(link.contains("token"))
    }

    // ---- Scope verification (master prompt item 4) ----

    @Test
    fun theGrantedScopesCoverEveryDirectProvisioningOperation() {
        // Both the silent supplier and the interactive activity request
        // youtube.readonly + the FULL youtube scope. `youtube` covers
        // liveBroadcasts/liveStreams list+insert, bind, transition and
        // videos.update; thumbnails.set also accepts it. A future split
        // of these constants must fail THIS test, not a user's GO LIVE.
        assertEquals(
            "https://www.googleapis.com/auth/youtube",
            YouTubeChatApi.SCOPE_SEND
        )
        assertEquals(
            "https://www.googleapis.com/auth/youtube.readonly",
            YouTubeChatApi.SCOPE_READ
        )
    }
}
