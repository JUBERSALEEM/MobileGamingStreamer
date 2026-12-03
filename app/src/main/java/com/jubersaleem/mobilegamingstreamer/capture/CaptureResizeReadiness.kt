package com.jubersaleem.mobilegamingstreamer.capture

/** EGL-owner gate: pending pre-resize notifications must be drained, not erased.
 * Notification sequence proves temporal arrival only, not producer pixel dimensions.
 */
internal class CaptureResizeReadiness {
    private var boundary = 0L
    fun resizing(lastPublishedArrival: Long) { boundary = lastPublishedArrival }
    fun isPostResizeArrival(observedArrival: Long): Boolean = observedArrival > boundary
}
