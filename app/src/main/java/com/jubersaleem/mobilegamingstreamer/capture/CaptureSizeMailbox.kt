package com.jubersaleem.mobilegamingstreamer.capture

/** Latest content size, not an output/encoder size. One mailbox per capture session.
 * Android 34+ projection-content bounds are authoritative (app sharing can differ
 * from the physical display). Once observed, configuration fallback cannot retake
 * authority merely because its callback arrived later. take() consumes work, not
 * authority; only clear()/a new session restores the fallback.
 */
internal class CaptureSizeMailbox {
    enum class Requester { DISPLAY_CONFIGURATION, PROJECTION_CONTENT }
    data class Size(val width: Int, val height: Int, val requester: Requester = Requester.DISPLAY_CONFIGURATION) {
        fun differsFrom(width: Int, height: Int): Boolean = this.width != width || this.height != height
    }
    private var pending: Size? = null
    private var contentAuthority = false

    @Synchronized fun offer(width: Int, height: Int, requester: Requester = Requester.DISPLAY_CONFIGURATION) {
        // Invalid observations cannot suppress a still-needed startup fallback.
        if (width <= 0 || height <= 0) return
        if (requester == Requester.PROJECTION_CONTENT) contentAuthority = true
        else if (contentAuthority) return
        pending = Size(width, height, requester)
    }
    @Synchronized fun take(): Size? = pending.also { pending = null }
    @Synchronized fun clear() { pending = null; contentAuthority = false }
}
