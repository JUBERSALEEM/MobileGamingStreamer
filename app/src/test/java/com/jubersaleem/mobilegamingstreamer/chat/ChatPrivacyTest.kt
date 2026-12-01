package com.jubersaleem.mobilegamingstreamer.chat

import org.junit.Assert.*
import org.junit.Test

class ChatPrivacyTest {
    @Test fun unlinkCachePurgePreservesOtherProvider() {
        ChatBus.reset()
        try {
            ChatProviderId.values().forEach { provider ->
                ChatBus.postMessage(ChatMessage("1", provider, "author", "private text", 1L))
                ChatBus.postSend(ChatSend(provider.name, provider, "pending", ChatSendState.QUEUED))
                ChatBus.postNote(provider, "identity", "private name")
            }
            ChatBus.clearProvider(ChatProviderId.TWITCH)
            assertEquals(listOf(ChatProviderId.YOUTUBE), ChatBus.current.messages.map { it.provider })
            assertEquals(setOf("YOUTUBE"), ChatBus.current.outbox.keys)
            assertFalse(ChatBus.current.notes.keys.any { it.startsWith("TWITCH:") })
            assertFalse(ChatBus.current.receivedCounts.containsKey(ChatProviderId.TWITCH))
        } finally {
            ChatBus.reset()
        }
    }

    @Test fun concurrentUpdatesDoNotLoseProviderCounts() {
        ChatBus.reset()
        try {
            val threads = ChatProviderId.values().map { provider ->
                Thread {
                    repeat(500) { index ->
                        ChatBus.postMessage(ChatMessage("$index", provider, "a", "t", 1L))
                    }
                }.apply { start() }
            }
            threads.forEach { it.join() }
            assertEquals(1000L, ChatBus.current.totalReceived())
        } finally {
            ChatBus.reset()
        }
    }
}
