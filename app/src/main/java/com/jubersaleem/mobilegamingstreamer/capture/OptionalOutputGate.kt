package com.jubersaleem.mobilegamingstreamer.capture

/** One-way publication for a dynamically attached optional destination. The
 * encoder threads skip its dormant sender until the control thread is about
 * to connect it. Once activated it stays active for this stream object, so
 * reconnect and late callbacks retain the sender's own lifecycle semantics. */
internal class OptionalOutputGate {
    @Volatile var active = false; private set
    fun activate() { active = true }
}
