package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Pure debounce for `MediaProjection.Callback.onCapturedContentResize` bursts.
 *
 * Android can emit a rapid portrait/landscape size burst while the captured
 * app rotates or while the phone itself is held in portrait. Each accepted
 * size otherwise forces a destructive capture-surface cycle
 * (`VirtualDisplay.setSurface(null)` -> new SurfaceTexture -> `resize` ->
 * `setSurface`), which flashes BOTH the phone's screen-capture surface and
 * the encoded stream. Transient sizes that settle back to the currently
 * applied size must never cause a rebind at all.
 *
 * Only the newest size that stays unchanged for [settleMs] is released, and
 * two destructive rebinds are separated by at least [minApplyGapMs]. A real,
 * persistent orientation change still applies — just once, after settling —
 * so framing and the freshness deadline remain authoritative.
 */
internal class CaptureSizeSettler(
    private val settleMs: Long = 200L,
    private val minApplyGapMs: Long = 600L
) {
    data class Size(val width: Int, val height: Int)

    @Volatile private var applied: Size? = null
    private var candidate: Size? = null
    private var candidateAtMs = 0L
    private var lastAppliedAtMs = Long.MIN_VALUE

    /** Record the size currently attached to the VirtualDisplay (startup or applied resize). */
    @Synchronized fun reset(width: Int, height: Int, nowMs: Long = 0L) {
        applied = Size(width, height).takeIf { it.width > 0 && it.height > 0 }
        candidate = null
        candidateAtMs = 0L
        lastAppliedAtMs = nowMs
    }

    /** Observe one Android content-resize callback. Returns a settled size only when due. */
    @Synchronized fun observe(width: Int, height: Int, nowMs: Long): Size? {
        if (width <= 0 || height <= 0) return null
        val next = Size(width, height)
        // A transient burst that returns to the live size cancels the pending rebind.
        if (next == applied) {
            candidate = null
            candidateAtMs = 0L
            return null
        }
        if (candidate != next) {
            candidate = next
            candidateAtMs = nowMs
        }
        return releaseIfSettled(nowMs)
    }

    /** Called every render/session tick so a single stable callback also settles. */
    @Synchronized fun flush(nowMs: Long): Size? = releaseIfSettled(nowMs)

    /** Earliest time the current candidate can be released, for scheduling a wakeup. */
    @Synchronized fun nextDueDelayMs(nowMs: Long): Long {
        val pending = candidate ?: return 0L
        if (pending == applied) return 0L
        val settleWait = (candidateAtMs + settleMs - nowMs).coerceAtLeast(0L)
        val gapWait = (lastAppliedAtMs + minApplyGapMs - nowMs).coerceAtLeast(0L)
        return maxOf(settleWait, gapWait)
    }

    @Synchronized fun pending(): Size? = candidate?.takeIf { it != applied }

    private fun releaseIfSettled(nowMs: Long): Size? {
        val pending = candidate ?: return null
        if (pending == applied) {
            candidate = null
            return null
        }
        if (nowMs - candidateAtMs < settleMs) return null
        if (nowMs - lastAppliedAtMs < minApplyGapMs) return null
        applied = pending
        lastAppliedAtMs = nowMs
        candidate = null
        candidateAtMs = 0L
        return pending
    }
}
