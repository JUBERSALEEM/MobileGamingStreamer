package com.jubersaleem.mobilegamingstreamer.capture

/** Identity of the flow that launched one Android picker, not the current UI
 * when its asynchronous result returns. No consent or endpoint is retained. */
internal object ProjectionPickerFence {
    enum class Kind { START, REAUTH, TEST }
    data class Ticket(val kind: Kind, val attempt: String)
    fun ticket(kind: Kind, attempt: String?): Ticket? = attempt?.takeIf { it.isNotBlank() }?.let { Ticket(kind, it) }
    fun accepts(launched: Ticket?, current: Ticket?): Boolean =
        launched != null && launched.attempt.isNotBlank() && launched == current
}
