package com.jubersaleem.mobilegamingstreamer.capture

/** A UI command belongs to the attempt actually displayed when it was issued.
 * Scope is checked at delivery, before touching settings, media or consent. */
internal object LiveSessionControlGate {
    fun accepts(requestedAttempt: String?, currentAttempt: String?, stopping: Boolean,
        activeResource: Boolean, hasValue: Boolean = true): Boolean =
        !stopping && activeResource && hasValue && StopRequestGate.accepts(true, requestedAttempt, currentAttempt)
}
