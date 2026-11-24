package com.jubersaleem.mobilegamingstreamer.studio.accounts

import com.jubersaleem.mobilegamingstreamer.chat.ChatBus
import com.jubersaleem.mobilegamingstreamer.chat.ChatConnectionState
import com.jubersaleem.mobilegamingstreamer.chat.ChatDeviceAuth
import com.jubersaleem.mobilegamingstreamer.chat.ChatProviderId
import com.jubersaleem.mobilegamingstreamer.chat.ChatSessionHost
import com.jubersaleem.mobilegamingstreamer.chat.ChatSessionManager
import com.jubersaleem.mobilegamingstreamer.chat.LinkableChatProvider
import com.jubersaleem.mobilegamingstreamer.chat.MapChatManagerPrefs
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Accounts & Integrations hub: status mapping, connect plans, the
 * Coming Soon catalog, and shared-provider connect/disconnect
 * delegation. The Compose page renders these pure decisions, so
 * pinning them here pins the page's behavior without a device.
 */
class AccountLinkStateTest {
    private val yt = ChatProviderId.YOUTUBE
    private val tw = ChatProviderId.TWITCH
    private val granted = ChatDeviceAuth.Tokens("tok", null, 0L)
    private val authorized = ChatDeviceAuth.State.Authorized(granted)

    private fun status(
        id: ChatProviderId = yt,
        enabled: Boolean = true,
        blank: Boolean = false,
        auth: ChatDeviceAuth.State? = authorized,
        conn: ChatConnectionState = ChatConnectionState.LIVE
    ): AccountLinkStatus {
        return accountLinkStatus(id, enabled, blank, auth, conn)
    }

    @Test
    fun disabledIsNeverConnected() {
        assertEquals(
            AccountLinkStatus.NOT_CONNECTED,
            status(enabled = false, auth = authorized, conn = ChatConnectionState.LIVE)
        )
    }

    @Test
    fun twitchWithoutClientIdNeedsConfig() {
        assertEquals(AccountLinkStatus.CONFIG_REQUIRED, status(id = tw, blank = true))
    }

    @Test
    fun youTubeIgnoresClientId() {
        assertEquals(
            AccountLinkStatus.CONNECTED,
            status(id = yt, blank = true, auth = authorized, conn = ChatConnectionState.LIVE)
        )
    }

    /**
     * A recorded grant is the link. Chat's connection state is a
     * separate nuance: requiring LIVE made a linked account read as
     * "connecting" forever whenever no broadcast existed yet, which
     * is exactly the reported "signed in, never connects".
     */
    @Test
    fun connectedComesFromAuthorizationAlone() {
        assertEquals(AccountLinkStatus.CONNECTED, status())
        // Parked waiting for a broadcast, a blip, quota exhausted:
        // still linked, still able to GO LIVE.
        assertEquals(
            AccountLinkStatus.CONNECTED,
            status(auth = authorized, conn = ChatConnectionState.RECONNECTING)
        )
        assertEquals(
            AccountLinkStatus.CONNECTED,
            status(auth = authorized, conn = ChatConnectionState.CONNECTING)
        )
        assertEquals(
            AccountLinkStatus.CONNECTED,
            status(auth = authorized, conn = ChatConnectionState.DISCONNECTED)
        )
        // No grant: LIVE wire or not, never connected.
        assertEquals(
            AccountLinkStatus.AUTH_REQUIRED,
            status(auth = ChatDeviceAuth.State.Idle, conn = ChatConnectionState.DISCONNECTED)
        )
        assertEquals(
            AccountLinkStatus.AUTH_REQUIRED,
            status(auth = ChatDeviceAuth.State.Idle, conn = ChatConnectionState.LIVE)
        )
    }

    @Test
    fun twitchAuthorizedFollowsConnectionMotion() {
        assertEquals(
            AccountLinkStatus.CONNECTING,
            status(id = tw, auth = authorized, conn = ChatConnectionState.CONNECTING)
        )
        assertEquals(
            AccountLinkStatus.RECONNECTING,
            status(id = tw, auth = authorized, conn = ChatConnectionState.RECONNECTING)
        )
        assertEquals(
            AccountLinkStatus.CONNECTION_ERROR,
            status(id = tw, auth = authorized, conn = ChatConnectionState.ERROR)
        )
        // Transient DISCONNECTED around a live grant (worker restart).
        assertEquals(
            AccountLinkStatus.CONNECTING,
            status(id = tw, auth = authorized, conn = ChatConnectionState.DISCONNECTED)
        )
    }

    @Test
    fun pendingDeviceCodeReadsAsConnecting() {
        val code = ChatDeviceAuth.IssuedCode("d", "USER-CODE", "https://example.test", 0L, 5_000L)
        assertEquals(
            AccountLinkStatus.CONNECTING,
            status(
                id = tw,
                auth = ChatDeviceAuth.State.CodeIssued(code),
                conn = ChatConnectionState.DISCONNECTED
            )
        )
    }

    @Test
    fun deniedAndExpiredNeedAuth() {
        assertEquals(
            AccountLinkStatus.AUTH_REQUIRED,
            status(auth = ChatDeviceAuth.State.Denied("nope"), conn = ChatConnectionState.ERROR)
        )
        assertEquals(
            AccountLinkStatus.AUTH_REQUIRED,
            status(auth = ChatDeviceAuth.State.Expired("lapsed"), conn = ChatConnectionState.ERROR)
        )
    }

    @Test
    fun youTubeFailureNeedsAuth() {
        // Every YouTube Failed reason is link-oriented (tap LINK /
        // relink / sign-in), so the remedy is always a fresh grant.
        assertEquals(
            AccountLinkStatus.AUTH_REQUIRED,
            status(
                auth = ChatDeviceAuth.State.Failed("YouTube sign-in expired — relink."),
                conn = ChatConnectionState.ERROR
            )
        )
    }

    @Test
    fun twitchFailureReadsAsConnectionError() {
        // Twitch Failed reasons are network-oriented ("Couldn't
        // reach Twitch"), not grant-oriented.
        assertEquals(
            AccountLinkStatus.CONNECTION_ERROR,
            status(
                id = tw,
                auth = ChatDeviceAuth.State.Failed("Couldn't reach Twitch. Check the network."),
                conn = ChatConnectionState.ERROR
            )
        )
        assertEquals(
            AccountLinkStatus.RECONNECTING,
            status(
                id = tw,
                auth = ChatDeviceAuth.State.Failed("Couldn't reach Twitch. Check the network."),
                conn = ChatConnectionState.RECONNECTING
            )
        )
    }

    @Test
    fun idleFollowsWorkerMotionOtherwiseNeedsAuth() {
        assertEquals(
            AccountLinkStatus.CONNECTING,
            status(auth = ChatDeviceAuth.State.Idle, conn = ChatConnectionState.CONNECTING)
        )
        assertEquals(
            AccountLinkStatus.RECONNECTING,
            status(auth = ChatDeviceAuth.State.Idle, conn = ChatConnectionState.RECONNECTING)
        )
        assertEquals(
            AccountLinkStatus.AUTH_REQUIRED,
            status(auth = ChatDeviceAuth.State.Idle, conn = ChatConnectionState.ERROR)
        )
        assertEquals(
            AccountLinkStatus.AUTH_REQUIRED,
            status(auth = null, conn = ChatConnectionState.DISCONNECTED)
        )
    }

    @Test
    fun primaryActionMatrix() {
        assertEquals(AccountAction.DISCONNECT, primaryAccountAction(AccountLinkStatus.CONNECTED))
        assertEquals(AccountAction.DISCONNECT, primaryAccountAction(AccountLinkStatus.CONNECTING))
        assertEquals(AccountAction.DISCONNECT, primaryAccountAction(AccountLinkStatus.RECONNECTING))
        assertEquals(AccountAction.CONNECT, primaryAccountAction(AccountLinkStatus.NOT_CONNECTED))
        assertEquals(AccountAction.CONNECT, primaryAccountAction(AccountLinkStatus.AUTH_REQUIRED))
        assertEquals(AccountAction.CONNECT, primaryAccountAction(AccountLinkStatus.CONFIG_REQUIRED))
        assertEquals(AccountAction.CONNECT, primaryAccountAction(AccountLinkStatus.CONNECTION_ERROR))
    }

    @Test
    fun connectPlanNeverLinksAuthorized() {
        assertEquals(ConnectPlan.AlreadyConnected, connectPlan(yt, authorized, false))
        assertEquals(ConnectPlan.AlreadyConnected, connectPlan(tw, authorized, false))
    }

    @Test
    fun connectPlanRoutesByProvider() {
        assertEquals(
            ConnectPlan.OpenGoogleSignIn,
            connectPlan(yt, ChatDeviceAuth.State.Idle, false)
        )
        assertEquals(
            ConnectPlan.BeginDeviceLink,
            connectPlan(tw, ChatDeviceAuth.State.Idle, false)
        )
        assertEquals(ConnectPlan.NeedClientId, connectPlan(tw, ChatDeviceAuth.State.Idle, true))
        // A failed grant retries through the same provider flow.
        assertEquals(
            ConnectPlan.OpenGoogleSignIn,
            connectPlan(yt, ChatDeviceAuth.State.Failed("x"), false)
        )
    }

    @Test
    fun catalogNeverStartsOAuth() {
        assertFalse(
            "Coming Soon cards must never start OAuth",
            ComingSoonCatalog.CAN_START_OAUTH
        )
        assertTrue("catalog must list its research", ComingSoonCatalog.platforms.isNotEmpty())
        for (platform in ComingSoonCatalog.platforms) {
            assertTrue(platform.name.isNotBlank())
            assertTrue("every card cites its official docs", platform.docs.isNotBlank())
            assertTrue("every card carries an honest summary", platform.summary.isNotBlank())
        }
    }

    @Test
    fun kickHonestlyReportsNoBackendlessChatRead() {
        // Kick delivers received chat over server webhooks only —
        // the card must not promise on-device chat reading.
        val kick = ComingSoonCatalog.platforms.first { it.name == "Kick" }
        assertFalse(kick.chatRead)
        assertTrue(kick.chatSend)
    }

    // Shared-provider delegation: the hub drives the same manager
    // calls as the Scenes panel and the overlay, so connect and
    // disconnect land on one provider and broadcast to every
    // surface through ChatBus.

    private class FakeLinkable(
        override val id: ChatProviderId,
        override val maxTextChars: Int = 100
    ) : LinkableChatProvider {
        var links = 0
        var unlinks = 0
        override var authState: ChatDeviceAuth.State = ChatDeviceAuth.State.Idle
        override fun start(host: ChatSessionHost) {}
        override fun stop() {}
        override fun queueSend(text: String): String = "q"
        override fun retrySend(localId: String) {}
        override fun beginLink() {
            links++
        }

        override fun unlink() {
            unlinks++
            authState = ChatDeviceAuth.State.Idle
        }
    }

    private fun manager(vararg fakes: FakeLinkable): ChatSessionManager {
        ChatBus.reset()
        return ChatSessionManager(
            fakes.associateBy { it.id },
            MapChatManagerPrefs(),
            Executor { it.run() }
        )
    }

    @Test
    fun connectDelegatesToSharedProvider() {
        val twFake = FakeLinkable(tw)
        val mgr = manager(twFake)
        mgr.beginLink(tw)
        assertEquals(1, twFake.links)
    }

    @Test
    fun disconnectClearsGrantAndBroadcastsToAllSurfaces() {
        val ytFake = FakeLinkable(yt)
        ytFake.authState = authorized
        val mgr = manager(ytFake)
        mgr.unlink(yt)
        assertEquals(1, ytFake.unlinks)
        assertTrue(ytFake.authState is ChatDeviceAuth.State.Idle)
        // Every surface (hub, Scenes panel, overlay) reads this bus.
        assertEquals(
            ChatConnectionState.DISCONNECTED,
            ChatBus.current.providers[yt]?.state
        )
    }
}
