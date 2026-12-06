package com.jubersaleem.mobilegamingstreamer.capture

/** An explicitly scoped stop is accepted only by its original startup attempt.
 * Legacy unscoped requests remain supported for existing app/notification callers. */
internal object StopRequestGate {
    fun accepts(scoped: Boolean, requested: String?, current: String?): Boolean =
        !scoped || (!requested.isNullOrBlank() && requested == current)
}
