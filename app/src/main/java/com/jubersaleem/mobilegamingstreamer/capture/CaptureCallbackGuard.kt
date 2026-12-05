package com.jubersaleem.mobilegamingstreamer.capture

/** Identity of a capture resource matters separately from the broadcast token:
 * fresh consent can replace a projection while retaining the same stream. */
internal object CaptureCallbackGuard {
    fun isCurrent(candidate: Any?, active: Any?, stopping: Boolean): Boolean =
        !stopping && candidate != null && candidate === active
}
