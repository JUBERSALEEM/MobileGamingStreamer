package com.jubersaleem.mobilegamingstreamer.chat

import java.util.LinkedHashMap

/** Bounded provider-side replay filter; preserves the first-seen message order. */
class ChatMessageDeduplicator(private val capacity: Int = DEFAULT_CAPACITY) {
    private val seen = LinkedHashMap<String, Unit>()

    init { require(capacity > 0) }

    @Synchronized
    fun filter(chatId: String, messages: List<ChatMessage>): List<ChatMessage> {
        if (chatId.isBlank() || messages.isEmpty()) return messages
        val delivered = ArrayList<ChatMessage>(messages.size)
        for (message in messages) {
            val key = "$chatId\u001f${message.id}"
            if (seen.containsKey(key)) continue
            seen[key] = Unit
            delivered += message
            while (seen.size > capacity) {
                val oldest = seen.entries.iterator()
                if (!oldest.hasNext()) break
                oldest.next()
                oldest.remove()
            }
        }
        return delivered
    }

    @Synchronized
    fun clear() { seen.clear() }

    @Synchronized
    fun size(): Int = seen.size

    companion object { const val DEFAULT_CAPACITY = 2_048 }
}
