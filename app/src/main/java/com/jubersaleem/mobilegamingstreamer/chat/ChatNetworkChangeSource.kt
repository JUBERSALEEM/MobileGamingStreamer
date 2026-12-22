package com.jubersaleem.mobilegamingstreamer.chat

/** Minimal seam for an OS default-network change; pure JVM tests use a deterministic source. */
fun interface ChatNetworkChangeSource {
    /** Register a listener for a change to the active default network. */
    fun register(listener: () -> Unit): AutoCloseable

    companion object {
        val NONE = ChatNetworkChangeSource { AutoCloseable {} }
    }
}
