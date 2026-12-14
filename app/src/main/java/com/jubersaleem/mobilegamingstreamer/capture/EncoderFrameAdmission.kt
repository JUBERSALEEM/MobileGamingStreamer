package com.jubersaleem.mobilegamingstreamer.capture

/** Per-destination admission. Last submitted PTS survives encoder and transport changes.
 * Lock order is encoder owner, then destination transport. The submit operation must only
 * perform local, non-waiting queue admission; it must not perform socket or codec I/O or
 * invoke application callbacks. A successful result means submitted, not delivered. */
internal class EncoderFrameAdmission {
    enum class Result { SUBMITTED, STALE, NON_MONOTONIC }
    // Accessed only while the destination transport lock is held.
    private var lastSubmittedPtsUs: Long? = null

    inline fun submit(encoderLock: Any, transportLock: Any, expectedEncoder: Long,
        currentEncoder: () -> Long, transportCurrent: () -> Boolean, ptsUs: Long,
        enqueue: () -> Unit): Result = synchronized(encoderLock) {
        if (expectedEncoder != currentEncoder()) Result.STALE
        else synchronized(transportLock) {
            when {
                !transportCurrent() -> Result.STALE
                !validTimestamp(ptsUs) -> Result.NON_MONOTONIC
                else -> { enqueue(); noteTimestamp(ptsUs); Result.SUBMITTED }
            }
        }
    }

    // Public to the inline function only; both are called under the transport lock.
    @PublishedApi internal fun validTimestamp(ptsUs: Long): Boolean =
        ptsUs >= 0 && (lastSubmittedPtsUs?.let { ptsUs > it } ?: true)
    @PublishedApi internal fun noteTimestamp(ptsUs: Long) { lastSubmittedPtsUs = ptsUs }
}
