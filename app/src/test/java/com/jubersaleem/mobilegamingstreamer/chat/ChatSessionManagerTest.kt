package com.jubersaleem.mobilegamingstreamer.chat

import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** L4a: manager routing, enablement, link delegation, bus fan-in. */
class ChatSessionManagerTest {
    private val direct = Executor { it.run() }

    private class FakeProvider(
        override val id: ChatProviderId,
        override val maxTextChars: Int = 100
    ) : LinkableChatProvider {
        var starts = 0
        var stops = 0
        var links = 0
        var unlinks = 0
        var sends = 0
        var retries = mutableListOf<String>()
        var host: ChatSessionHost? = null
        var seq = 0

        override var authState: ChatDeviceAuth.State = ChatDeviceAuth.State.Idle

        override fun start(host: ChatSessionHost) {
            starts++
            this.host = host
        }

        override fun stop() {
            stops++
        }

        override fun queueSend(text: String): String {
            sends++
            seq++
            return id.name.lowercase() + "-q$seq"
        }

        override fun retrySend(localId: String) {
            retries += localId
        }

        override fun beginLink() {
            links++
        }

        override fun unlink() {
            unlinks++
        }
    }

    private fun resetBus() {
        ChatBus.reset()
    }

    private fun manager(vararg fakes: FakeProvider): Pair<ChatSessionManager, MapChatManagerPrefs> {
        val prefs = MapChatManagerPrefs()
        val mgr = ChatSessionManager(fakes.associateBy { it.id }, prefs, direct)
        return mgr to prefs
    }

    @Test
    fun lateWorkerCallbacksCannotRepopulateUnlinkedCacheEvenAfterRestart() {
        resetBus()
        val tw = FakeProvider(ChatProviderId.TWITCH)
        val (mgr, _) = manager(tw)
        mgr.setEnabled(ChatProviderId.TWITCH, true)
        val oldHost = tw.host!!
        oldHost.postMessage(ChatMessage("before", tw.id, "a", "private", 1L))
        mgr.unlink(tw.id)
        assertTrue(ChatBus.current.messages.isEmpty())
        mgr.setEnabled(tw.id, true)
        oldHost.postMessage(ChatMessage("late", tw.id, "a", "private", 1L))
        oldHost.postNote(tw.id, "identity", "old name")
        assertTrue(ChatBus.current.messages.isEmpty())
        assertTrue(ChatBus.current.notes.isEmpty())
        tw.host!!.postMessage(ChatMessage("new", tw.id, "a", "new session", 1L))
        assertEquals(listOf("new"), ChatBus.current.messages.map { it.id })
    }

    @Test
    fun startAllStartsOnlyEnabled() {
        resetBus()
        val yt = FakeProvider(ChatProviderId.YOUTUBE)
        val tw = FakeProvider(ChatProviderId.TWITCH)
        val (mgr, prefs) = manager(yt, tw)
        prefs.setEnabled(ChatProviderId.YOUTUBE, true)
        mgr.startAll()
        assertEquals(1, yt.starts)
        assertEquals(0, tw.starts)
        assertTrue(yt.host != null)
        yt.host!!.postNote(ChatProviderId.YOUTUBE, "started", "yes")
        assertEquals("yes", ChatBus.current.notes["YOUTUBE:started"])
    }

    @Test
    fun setEnabledPersistsAndToggles() {
        resetBus()
        val tw = FakeProvider(ChatProviderId.TWITCH)
        val (mgr, prefs) = manager(tw)
        mgr.setEnabled(ChatProviderId.TWITCH, true)
        assertTrue(prefs.isEnabled(ChatProviderId.TWITCH))
        assertEquals(1, tw.starts)
        mgr.setEnabled(ChatProviderId.TWITCH, false)
        assertEquals(1, tw.stops)
    }

    @Test
    fun stopAllStopsEverything() {
        resetBus()
        val yt = FakeProvider(ChatProviderId.YOUTUBE)
        val tw = FakeProvider(ChatProviderId.TWITCH)
        val (mgr, _) = manager(yt, tw)
        mgr.stopAll()
        assertEquals(1, yt.stops)
        assertEquals(1, tw.stops)
    }

    @Test
    fun sendQueuesAndPostsPlaceholder() {
        resetBus()
        val yt = FakeProvider(ChatProviderId.YOUTUBE)
        val (mgr, _) = manager(yt)
        val localId = mgr.send(ChatProviderId.YOUTUBE, "  hello  ")
        assertEquals("youtube-q1", localId)
        assertEquals(1, yt.sends)
        val entry = ChatBus.current.outbox[localId]!!
        assertEquals(ChatSendState.QUEUED, entry.state)
        assertEquals("hello", entry.text)
        // Provider updates overwrite by the same local id.
        mgr.testHost().postSend(entry.copy(state = ChatSendState.SENT))
        assertEquals(ChatSendState.SENT, ChatBus.current.outbox[localId]!!.state)
    }

    @Test
    fun sendWithoutProviderFailsCleanly() {
        resetBus()
        val (mgr, _) = manager()
        val localId = mgr.send(ChatProviderId.TWITCH, "hi")
        assertEquals(ChatSendState.FAILED, ChatBus.current.outbox[localId]!!.state)
    }

    @Test
    fun retryDelegates() {
        resetBus()
        val tw = FakeProvider(ChatProviderId.TWITCH)
        val (mgr, _) = manager(tw)
        mgr.retry(ChatProviderId.TWITCH, "tw-q9")
        assertEquals(listOf("tw-q9"), tw.retries)
    }

    @Test
    fun linkAndUnlinkDelegate() {
        resetBus()
        val yt = FakeProvider(ChatProviderId.YOUTUBE)
        val (mgr, _) = manager(yt)
        mgr.beginLink(ChatProviderId.YOUTUBE)
        assertEquals(1, yt.links)
        mgr.unlink(ChatProviderId.YOUTUBE)
        assertEquals(1, yt.unlinks)
        assertEquals(
            ChatConnectionState.DISCONNECTED,
            ChatBus.current.providers[ChatProviderId.YOUTUBE]!!.state
        )
    }

    @Test
    fun linkCodeAndAuthStateSurface() {
        resetBus()
        val yt = FakeProvider(ChatProviderId.YOUTUBE)
        val (mgr, _) = manager(yt)
        assertNull(mgr.linkCode(ChatProviderId.YOUTUBE))
        assertEquals(ChatDeviceAuth.State.Idle, mgr.authState(ChatProviderId.YOUTUBE))
        val code = ChatDeviceAuth.IssuedCode("d", "U1", "https://v", 99L, 1_000L)
        yt.authState = ChatDeviceAuth.State.CodeIssued(code)
        assertEquals("U1", mgr.linkCode(ChatProviderId.YOUTUBE)!!.userCode)
    }

    @Test
    fun hostFansIntoBus() {
        resetBus()
        val yt = FakeProvider(ChatProviderId.YOUTUBE)
        val (mgr, _) = manager(yt)
        val host = mgr.testHost()
        host.postMessage(
            ChatMessage("1", ChatProviderId.YOUTUBE, "Bo", "hey", 5L)
        )
        host.postState(ChatProviderId.YOUTUBE, ChatConnectionState.LIVE)
        host.postNote(ChatProviderId.YOUTUBE, "quota_spent", "12")
        val snap = ChatBus.current
        assertEquals(1, snap.messages.size)
        assertEquals("Bo", snap.messages[0].author)
        assertEquals(
            ChatConnectionState.LIVE,
            snap.providers[ChatProviderId.YOUTUBE]!!.state
        )
        assertEquals("12", snap.notes["YOUTUBE:quota_spent"])
    }

    @Test
    fun providerAccessor() {
        resetBus()
        val yt = FakeProvider(ChatProviderId.YOUTUBE)
        val (mgr, _) = manager(yt)
        assertEquals(yt, mgr.provider(ChatProviderId.YOUTUBE))
        assertNull(mgr.provider(ChatProviderId.TWITCH))
    }

    @Test
    fun managerNeverThrowsOnHostileProviders() {
        resetBus()
        val hostile = object : ChatProvider {
            override val id = ChatProviderId.YOUTUBE
            override val maxTextChars = 1
            override fun start(host: ChatSessionHost) = throw RuntimeException("x")
            override fun stop() = throw RuntimeException("x")
            override fun queueSend(text: String): String = throw RuntimeException("x")
            override fun retrySend(localId: String) = throw RuntimeException("x")
        }
        val mgr = ChatSessionManager(
            mapOf(ChatProviderId.YOUTUBE to hostile),
            MapChatManagerPrefs(), direct
        )
        mgr.startAll()
        mgr.stopAll()
        mgr.setEnabled(ChatProviderId.YOUTUBE, true)
        mgr.retry(ChatProviderId.YOUTUBE, "z")
        mgr.beginLink(ChatProviderId.YOUTUBE)
        mgr.unlink(ChatProviderId.YOUTUBE)
        val failed = mgr.send(ChatProviderId.YOUTUBE, "hi")
        assertEquals(ChatSendState.FAILED, ChatBus.current.outbox[failed]!!.state)
    }

    private class FakeSessionProvider(
        override val id: ChatProviderId
    ) : SessionAwareChatProvider {
        val bound = mutableListOf<ChatSessionMode?>()
        override val maxTextChars: Int = 100
        override fun start(host: ChatSessionHost) {}
        override fun stop() {}
        override fun queueSend(text: String): String = "s-1"
        override fun retrySend(localId: String) {}
        override fun bindSessionMode(mode: ChatSessionMode?) {
            bound += mode
        }
    }

    @Test
    fun bindSessionModeReachesSessionAwareProvidersOnly() {
        val session = FakeSessionProvider(ChatProviderId.YOUTUBE)
        val plain = FakeProvider(ChatProviderId.TWITCH)
        val mgr = ChatSessionManager(
            mapOf(session.id to session, plain.id to plain),
            MapChatManagerPrefs(), direct
        )
        val mode = ChatSessionMode(
            hasYouTubeLeg = false, customOutputCount = 2, startedWallMs = 9L
        )
        mgr.bindSessionMode(mode)
        mgr.bindSessionMode(null)
        assertEquals(listOf(mode, null), session.bound)
        // Binding is lifecycle-neutral: nothing starts or stops.
        assertEquals(0, plain.starts)
        assertEquals(0, plain.stops)
    }

    @Test
    fun sessionMessageCountsIgnoreDuplicatePollDeliveries() {
        resetBus()
        val yt = FakeProvider(ChatProviderId.YOUTUBE)
        val (mgr, _) = manager(yt)
        mgr.setEnabled(ChatProviderId.YOUTUBE, true)
        val host = yt.host!!
        val msg = ChatMessage("dup-1", ChatProviderId.YOUTUBE, "Ann", "hi", 1L)
        host.postMessage(msg)
        host.postMessage(msg)
        host.postMessage(msg)
        assertEquals(1L, mgr.sessionMessageCounts()[ChatProviderId.YOUTUBE])
        mgr.resetSessionMessageCounts()
        assertEquals(0L, mgr.sessionMessageCounts()[ChatProviderId.YOUTUBE])
        host.postMessage(msg.copy(id = "dup-2"))
        assertEquals(1L, mgr.sessionMessageCounts()[ChatProviderId.YOUTUBE])
    }
}
