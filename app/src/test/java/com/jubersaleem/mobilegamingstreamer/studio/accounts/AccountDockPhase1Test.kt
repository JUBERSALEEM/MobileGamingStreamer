package com.jubersaleem.mobilegamingstreamer.studio.accounts

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Redesign phase 1 contract (`docs/UI_REDESIGN_PLAN.md`): ACCOUNT is a dock
 * destination that owns every sign-in task, and no other page asks for a
 * login — it deep-links to the ACCOUNT page instead.
 */
class AccountDockPhase1Test {

    private fun src(path: String): String {
        val candidates = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$path"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/$path")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("missing source: $path")
        return file.readText()
    }

    @Test
    fun theLivePageNeverAsksForALogin() {
        // The Stream control centre must contain no sign-in UI of its own:
        // no link flow, no OAuth entry point, no unlink. Any account need
        // is met on the ACCOUNT dock page.
        val centre = src("StreamControlCentre.kt")
        for (banned in listOf("beginLink", "YouTubeAuthActivity", "unlink(", "interactiveGrant")) {
            assertFalse("the Live page must not contain $banned", centre.contains(banned))
        }
    }

    @Test
    fun everySignInTaskLivesOnTheAccountPage() {
        val page = src("studio/accounts/AccountsPage.kt")
        // YouTube grant (existing flow), provider disconnect, and the
        // Custom RTMP vault management all mount on the page.
        assertTrue(page.contains("YouTubeAuthActivity.open("))
        assertTrue(page.contains("manager.unlink("))
        assertTrue(page.contains("onAddCustomDestination"))
        assertTrue(page.contains("onDeleteCustomDestination"))
    }

    @Test
    fun deepLinksStillLandOnAccounts() {
        // Settings' streaming-setup slot and the shell keep their
        // deep-link callbacks onto the ACCOUNTS page token.
        val shell = src("AppShell.kt")
        assertTrue(
            "streaming-setup connect must deep-link the ACCOUNT page",
            shell.contains("onYouTubeConnect = { actions.onPageChange(AccountsHub.ROUTE) }")
        )
        val main = src("MainActivity.kt")
        assertTrue(
            "ACCOUNTS must be a known studio page (deep links + process death)",
            main.contains("\"PRIVACY\", \"ACCOUNTS\"")
        )
    }

    @Test
    fun systemBackFromAccountsGoesLiveNotSettings() {
        val main = src("MainActivity.kt")
        assertFalse(
            "ACCOUNTS must no longer bounce back to SETTINGS",
            main.contains("\"ABOUT\", \"TERMS\", \"PRIVACY\", \"ACCOUNTS\" -> \"SETTINGS\"")
        )
        val shell = src("AppShell.kt")
        val backBlock = shell.substring(
            shell.indexOf("AccountsHub.ROUTE -> AccountsPage("),
            shell.indexOf("customDestinations = state.customDestinations")
        )
        assertTrue(
            "the page header's back opens the Live page",
            backBlock.contains("onPageChange(\"STREAM\")")
        )
    }
}
