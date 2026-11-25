package com.jubersaleem.mobilegamingstreamer.chat

/**
 * Keeps the newest chat session binding so it is never lost (pure).
 *
 * The service binds the session as soon as a broadcast starts. The chat
 * manager may not have been built yet at that moment. Without a latch, the
 * binding would be dropped and the YouTube worker would later resolve an
 * unrelated broadcast. With one, the manager receives the binding when it is
 * built.
 *
 * The holder calls [record] and [replay] while holding its own lock, so a
 * binding that arrives during manager construction cannot interleave with the
 * replay and be lost.
 */
class ChatBindingLatch {

    private var pending: ChatSessionMode? = null

    /** Records the newest binding. A null clears it (teardown). */
    @Synchronized
    fun record(mode: ChatSessionMode?) {
        pending = mode
    }

    /** The newest recorded binding, or null. */
    @Synchronized
    fun current(): ChatSessionMode? = pending

    /** Hands the newest binding to [apply] exactly as recorded. */
    @Synchronized
    fun replay(apply: (ChatSessionMode?) -> Unit) {
        apply(pending)
    }
}
