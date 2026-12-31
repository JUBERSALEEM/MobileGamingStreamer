package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Bounded recovery for a native teardown that cannot prove completion.
 *
 * Dual-output EGL / MediaCodec teardown is deliberately fail-closed: a worker
 * whose GPU fence never signals, or whose GL context was lost during teardown,
 * may still be touching shared textures, so destroying those objects inline
 * would corrupt memory. The existing quarantine keeps the worker (and the
 * process-wide capture claim) alive forever, which presents to the user as a
 * broadcast that cannot be stopped cleanly and a next GO LIVE that is always
 * refused with "another screen capture is running or still releasing".
 *
 * After a bounded grace period with no live session and a retained capture
 * claim, the only safe recovery is process termination: the OS reclaims every
 * hung native worker, codec and EGL context atomically, and the next launch
 * starts from clean state. No native object is ever destroyed concurrently
 * with a possibly active worker.
 *
 * Pure Kotlin with no Android dependencies so the decision is JVM-testable.
 */
object StuckCleanupRecoveryPolicy {
    /** Grace window for a quarantined or stalled native cleanup. */
    const val CLEANUP_GRACE_MS = 12_000L

    fun shouldRestartProcess(
        elapsedMs: Long,
        captureHeldAfterRelease: Boolean,
        sessionActive: Boolean
    ): Boolean = elapsedMs >= CLEANUP_GRACE_MS && captureHeldAfterRelease && !sessionActive
}
