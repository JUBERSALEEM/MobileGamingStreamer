package com.jubersaleem.mobilegamingstreamer.capture

/** A status snapshot must belong to the current process and ASI session.
 * This is a display fence, not proof of output or a control authorization. */
internal object StatusObservationFence {
    fun current(observed: String?, owner: String): Boolean =
        owner.isNotBlank() && observed == owner
}
