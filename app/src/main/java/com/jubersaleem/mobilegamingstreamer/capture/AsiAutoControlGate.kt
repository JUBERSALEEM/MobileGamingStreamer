package com.jubersaleem.mobilegamingstreamer.capture

/** A live preference message belongs only to the session from which it was sent. */
internal object AsiAutoControlGate {
    fun accepts(requestSession: Long, currentSession: Long, stopping: Boolean,
        activeResource: Boolean, hasValue: Boolean): Boolean =
        requestSession > 0 && requestSession == currentSession && !stopping && activeResource && hasValue
}
