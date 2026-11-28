package com.jubersaleem.mobilegamingstreamer.studio.accounts

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Accounts & Integrations hub: source-tree pins for the navigation
 * wiring and the no-duplicate-OAuth / no-secret-leak contracts the
 * Compose page itself cannot assert at runtime.
 */
class AccountsHubStructureTest {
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
    fun settingsRoutesToAccountsHub() {
        val shell = src("AppShell.kt")
        assertTrue("AppShell must render the accounts route", shell.contains("AccountsHub.ROUTE"))
        assertTrue("AppShell must mount AccountsPage", shell.contains("AccountsPage("))
        val settings = src("AetherSettingsPage.kt")
        assertTrue(
            "Settings must offer the real Google sign-in directly",
            settings.contains("onYouTubeSignIn") && settings.contains("Sign In to YouTube")
        )
        assertTrue(
            "Settings must surface the YouTube account state",
            settings.contains("YouTube account") && settings.contains("Not linked — tap to sign in with Google")
        )
        val shellWiring = src("AppShell.kt")
        assertTrue(
            "the settings bridge must launch the real OAuth flow (no intermediate hop)",
            shellWiring.contains("onYouTubeSignIn = { actions.onYouTubeSignIn() }")
        )
        assertTrue(
            "the settings bridge must keep the hub reachable for account management",
            shellWiring.contains("onManageAccounts = { actions.onPageChange(AccountsHub.ROUTE) }")
        )
        val main = src("MainActivity.kt")
        assertTrue(
            "system back from the hub must return to Settings",
            main.contains("\"ABOUT\", \"TERMS\", \"PRIVACY\", \"ACCOUNTS\" -> \"SETTINGS\"")
        )
        assertTrue(
            "hub must survive process-death nav restore",
            main.contains("\"PRIVACY\", \"ACCOUNTS\"")
        )
    }

    @Test
    fun hubReusesSharedManagerAndGrantUi() {
        val page = src("studio/accounts/AccountsPage.kt")
        assertTrue(
            "hub must use the process-wide manager",
            page.contains("ChatManagerHolder.get(")
        )
        assertTrue(
            "YouTube connect must reuse the existing grant UI",
            page.contains("YouTubeAuthActivity.open(")
        )
        assertTrue("connect must arm the shared provider", page.contains("manager.beginLink("))
        assertTrue(
            "disconnect must clear the shared grant",
            page.contains("manager.unlink(")
        )
        // No duplicate OAuth flow, token store, or provider: the
        // page constructs none of these.
        assertFalse(page.contains("AuthorizationRequest"))
        assertFalse(page.contains("YouTubeChatProvider("))
        assertFalse(page.contains("TwitchChatProvider("))
        assertFalse(page.contains("ChatTokenStore"))
    }

    @Test
    fun noSecondAuthActivity() {
        val roots = listOf(
            File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat"),
            File("src/main/java/com/jubersaleem/mobilegamingstreamer/chat")
        )
        val dir = roots.firstOrNull { it.isDirectory }
            ?: throw AssertionError("chat source dir not found")
        val authScreens = dir.listFiles { file -> file.name.endsWith("AuthActivity.kt") }
            .orEmpty().map { it.name }
        assertEquals(
            "exactly one OAuth activity may exist",
            listOf("YouTubeAuthActivity.kt"),
            authScreens
        )
    }

    @Test
    fun hubNeverRendersSecrets() {
        val page = src("studio/accounts/AccountsPage.kt")
        for (banned in listOf("accessToken", "refreshToken", "client_secret", "Log.d", "Log.i", "println(")) {
            assertFalse("hub must never render or log $banned", page.contains(banned))
        }
    }

    @Test
    fun comingSoonCardsCannotStartOAuth() {
        val model = src("studio/accounts/AccountLinkState.kt")
        assertTrue(
            "catalog must pin OAuth off",
            model.contains("CAN_START_OAUTH = false")
        )
        val page = src("studio/accounts/AccountsPage.kt")
        assertTrue("page must render the catalog", page.contains("ComingSoonCatalog.platforms"))
        val sectionStart = page.indexOf("fun ComingSoonSection()")
        assertTrue("Coming Soon section must exist", sectionStart >= 0)
        val sectionEnd = page.indexOf("private fun capabilityLine", sectionStart)
        assertTrue("Coming Soon section must terminate", sectionEnd > sectionStart)
        val section = page.substring(sectionStart, sectionEnd)
        assertFalse("Coming Soon cards must have no buttons", section.contains("ClayButton("))
        assertFalse("Coming Soon cards must have no click handlers", section.contains("onClick"))
        assertFalse("Coming Soon cards must offer no connect tag", page.contains("coming_soon_connect"))
    }

    @Test
    fun hubExposesStableTestTags() {
        val page = src("studio/accounts/AccountsPage.kt")
        for (tag in listOf(
            "TAG_PAGE",
            "TAG_YOUTUBE_CONNECT",
            "TAG_YOUTUBE_DISCONNECT",
            "TAG_YOUTUBE_STATUS",
            "TAG_TWITCH_CONNECT",
            "TAG_TWITCH_DISCONNECT",
            "TAG_TWITCH_STATUS"
        )) {
            assertTrue("hub must tag $tag", page.contains(tag))
        }
    }

    @Test
    fun overlayPointsToAccountsHub() {
        val overlay = src("overlay/OverlayChatController.kt")
        assertTrue(
            "overlay client-ID hint must name the hub",
            overlay.contains("Settings → Accounts & Integrations")
        )
    }
}
