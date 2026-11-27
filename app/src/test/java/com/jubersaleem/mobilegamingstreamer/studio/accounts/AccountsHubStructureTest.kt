package com.jubersaleem.mobilegamingstreamer.studio.accounts

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class AccountsHubStructureTest {
    private fun src(name: String): String = listOf(File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/$name"), File("src/main/java/com/jubersaleem/mobilegamingstreamer/$name")).first { it.isFile }.readText()
    @Test fun accountsRouteAndDirectSignInAreWired() {
        val bridge = src("ArcstreamActivityBridge.kt")
        assertTrue(bridge.contains("SettingsRoutes.ACCOUNTS ->"))
        assertTrue(bridge.contains("ArcstreamProviderControls(manager, actions.onYouTubeSignIn)"))
        assertTrue(bridge.contains("signInYouTube = actions.onYouTubeSignIn"))
        val providers = src("ArcstreamProviderControls.kt")
        assertTrue(providers.contains("manager.unlink(id); manager.setEnabled(id, false)"))
        assertTrue(providers.contains("if(id == ChatProviderId.YOUTUBE) onYouTubeSignIn()"))
        assertTrue(providers.contains("manager.beginLink(id)"))
        assertTrue(providers.contains("manager.linkCode(id)"))
    }
    @Test fun mainOwnsTheSingleRealOAuthFlow() {
        val main = src("MainActivity.kt")
        assertTrue(main.contains("manager.beginLink(ChatProviderId.YOUTUBE)"))
        assertTrue(main.contains("YouTubeAuthActivity.open(this)"))
        assertTrue(main.contains("manager.unlink(ChatProviderId.YOUTUBE)"))
        val page = src("studio/accounts/AccountsPage.kt")
        assertFalse(page.contains("AuthorizationRequest"))
        assertFalse(page.contains("YouTubeChatProvider("))
        assertFalse(page.contains("ChatTokenStore"))
    }
    @Test fun noSecondAuthActivity() {
        val dir = listOf(File("app/src/main/java/com/jubersaleem/mobilegamingstreamer/chat"),File("src/main/java/com/jubersaleem/mobilegamingstreamer/chat")).first { it.isDirectory }
        assertEquals(listOf("YouTubeAuthActivity.kt"),dir.listFiles()!!.filter { it.name.endsWith("AuthActivity.kt") }.map { it.name })
    }
    @Test fun viewModelsContainNoTokens() {
        val page = src("studio/accounts/AccountsPage.kt")
        listOf("accessToken", "refreshToken", "client_secret", "println(", "Log.d").forEach { assertFalse(page.contains(it)) }
    }
    @Test fun unsupportedProvidersCannotStartOAuth() {
        assertTrue(src("studio/accounts/AccountLinkState.kt").contains("CAN_START_OAUTH = false"))
        val bridge = src("ArcstreamActivityBridge.kt")
        assertFalse(bridge.contains("ChatProviderId.INSTAGRAM"))
    }
}
