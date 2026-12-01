package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Who holds the screen capture (Directive Priority 3).
 *
 * BROADCAST covers both the dual-output and the shared single-output paths:
 * they draw from one MediaProjection, so they are one owner. DIAGNOSTIC is the
 * H.264 capture test, which has its own projection and VirtualDisplay.
 */
enum class CaptureOwner { BROADCAST, DIAGNOSTIC, DESIGNER }

/**
 * Single-owner gate for screen capture (pure, no Android types).
 *
 * - At most one owner holds the capture at a time.
 * - Each acquisition returns a new ticket. A release succeeds only with the
 *   ticket that is current, so a stale or repeated release cannot free a
 *   newer owner's capture.
 * - Refusal is explicit (null), never a silent second owner.
 */
class CaptureOwnerGate {
    private val lock = Any()
    private var holder: CaptureOwner? = null
    private var currentTicket: Long = 0L

    /** A new ticket if the capture was free, or null when another owner holds it. */
    fun acquire(owner: CaptureOwner): Long? = synchronized(lock) {
        if (holder != null) return null
        holder = owner
        currentTicket += 1L
        currentTicket
    }

    /** Frees the capture only when [ticket] is the current holder's ticket. */
    fun release(ticket: Long): Boolean = synchronized(lock) {
        if (holder == null || ticket != currentTicket) return false
        holder = null
        true
    }

    /** The owner now holding the capture, or null when it is free. */
    fun holder(): CaptureOwner? = synchronized(lock) { holder }
}

/** The one gate for this process. Both services use it, so they exclude each other. */
object CaptureOwnership {
    val gate = CaptureOwnerGate()
}
