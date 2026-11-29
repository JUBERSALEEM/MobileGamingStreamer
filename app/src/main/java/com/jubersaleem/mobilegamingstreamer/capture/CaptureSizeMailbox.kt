package com.jubersaleem.mobilegamingstreamer.capture

/** Latest content size, not an output/encoder size. One mailbox per capture session. */
internal class CaptureSizeMailbox {
    data class Size(val width: Int, val height: Int)
    private var pending: Size? = null

    @Synchronized fun offer(width: Int, height: Int) {
        // Ignore transient empty callbacks; never reuse a size from another session.
        if (width > 0 && height > 0) pending = Size(width, height)
    }
    @Synchronized fun take(): Size? = pending.also { pending = null }
    @Synchronized fun clear() { pending = null }
}
