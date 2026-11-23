package com.jubersaleem.mobilegamingstreamer.chat

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Connecting" stuck-guard pins: the link watchdog, the
 * manager-routed OAuth completions, the authorize timeout, the
 * disarm-on-open-failure at every sign-in entry, and the Stream
 * page's startAll + reason parity with Settings. Source-tree pins
 * for wiring the JVM behavior tests cannot reach (activities,
 * Compose, overlay Views).
 */
class YouTubeConnectingStructureTest {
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
    fun providerBoundsEveryArmedLink() {
        val provider = src("chat/YouTubeChatProvider.kt")
        assertTrue(
            "armed links must stamp their start",
            provider.contains("linkArmedAtMs = transport.wallMs()")
        )
        assertTrue(
            "the link-wait must consult the expiry guard",
            provider.contains("linkWaitExpired(linkArmedAtMs")
        )
        assertTrue(
            "an expired link must fail with retry guidance",
            provider.contains("LINK_TIMEOUT_REASON")
        )
    }

    @Test
    fun completionsRouteThroughTheManager() {
        val manager = src("chat/ChatSessionManager.kt")
        assertTrue(
            "manager must forward interactive grants",
            manager.contains("fun interactiveGrant(")
        )
        assertTrue(
            "manager must forward interactive denials",
            manager.contains("fun interactiveDenied(")
        )
        assertTrue(
            "manager must forward interactive failures",
            manager.contains("fun interactiveFailed(")
        )
        assertTrue(
            "completions must revive a stopped-but-enabled provider",
            manager.contains("reviveIfEnabled(id)")
        )
        val activity = src("chat/YouTubeAuthActivity.kt")
        assertTrue(
            "grant must route through the manager",
            activity.contains("interactiveGrant(ChatProviderId.YOUTUBE")
        )
        assertTrue(
            "denial must route through the manager",
            activity.contains("interactiveDenied(ChatProviderId.YOUTUBE")
        )
        assertTrue(
            "failure must route through the manager",
            activity.contains("interactiveFailed(ChatProviderId.YOUTUBE")
        )
    }

    @Test
    fun authorizeCallHasAWatchdog() {
        val activity = src("chat/YouTubeAuthActivity.kt")
        assertTrue(
            "the initial authorize() must be time-bounded",
            activity.contains("AUTH_TIMEOUT_MS") &&
                activity.contains("postDelayed(authorizeWatchdog")
        )
        assertTrue(
            "the watchdog must stand down once the picker launches",
            activity.contains("resolutionLaunched = true")
        )
        assertTrue(
            "completion must be exactly-once against the watchdog",
            activity.contains("completionDelivered")
        )
        assertTrue(
            "destroy must cancel the watchdog",
            activity.contains("removeCallbacks(authorizeWatchdog)")
        )
    }

    @Test
    fun everySignInEntryDisarmsWhenTheUiNeverOpens() {
        val accounts = src("studio/accounts/AccountsPage.kt")
        assertTrue(
            "Settings must disarm when sign-in fails to open",
            accounts.contains("manager.unlink(ChatProviderId.YOUTUBE)") &&
                accounts.contains("Couldn't open Google sign-in")
        )
        val stream = src("StudioPages.kt")
        assertTrue(
            "Stream must disarm when sign-in fails to open",
            stream.contains("manager.unlink(ChatProviderId.YOUTUBE)") &&
                stream.contains("Couldn't open Google sign-in")
        )
        val overlay = src("overlay/OverlayChatController.kt")
        assertTrue(
            "overlay must disarm when sign-in fails to open",
            overlay.contains("manager.unlink(id)") &&
                overlay.contains("Couldn't open Google sign-in.")
        )
        val scenes = src("studio/chat/ChatStatusPanel.kt")
        assertTrue(
            "Scenes must disarm when sign-in fails to open",
            scenes.contains("manager.unlink(ChatProviderId.YOUTUBE)")
        )
    }

    @Test
    fun signInErrorsNameTheConsoleMismatch() {
        // S1 discriminator (no-PC debugging): ApiException 10
        // (DEVELOPER_ERROR = OAuth registration mismatch) must read
        // as a build/config problem on BOTH sign-in paths, never as
        // a generic failure — the user reports the line from the phone.
        val activity = src("chat/YouTubeAuthActivity.kt")
        assertTrue(activity.contains("isn't registered for Google sign-in (error 10)"))
        assertTrue(activity.contains("12501 -> \"Google sign-in was cancelled"))
        val silent = src("chat/ChatAndroidWiring.kt")
        assertTrue(silent.contains("misconfigured for this build (error 10)"))
    }

    @Test
    fun streamPageMatchesSettingsStatusBehavior() {
        val stream = src("StudioPages.kt")
        assertTrue(
            "Stream must start the shared providers (stale-state healing parity)",
            stream.contains("manager.startAll()")
        )
        assertTrue(
            "Stream must surface the bus reason under the pill",
            stream.contains("reason = youTubeReason") && stream.contains("reason?.let {")
        )
    }
}
