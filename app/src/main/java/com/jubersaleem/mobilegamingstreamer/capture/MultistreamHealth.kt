package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Bounded, session-fenced per-group health evidence — the honest input for
 * the multistream Smart Auto aggregate.
 *
 * Every measurement is identity-bound: the [configKey] is the exact
 * "WxH@fps" the encoder was working at when the window was sampled, the
 * [codecGeneration] is the encoder generation that produced the window, and
 * [measuredAtMs] is the window-closed timestamp. A window that does not match
 * the live configuration at read time is STALE/invalid, never "healthy".
 *
 * Pure Kotlin; no OS access; no allocation beyond the returned records.
 */
internal data class GroupHealthWindow(
    val groupId: String,
    val configKey: String,
    val targetFps: Int,
    val codecGeneration: Long,
    val windowMs: Long,
    val frames: Long,
    val measuredAtMs: Long
) {
    /** Actual measured FPS in the window; 0 when the window is unusable. */
    val measuredFps: Int get() = if (windowMs <= 0L || frames < 0L) 0 else (frames * 1000L / windowMs).toInt()

    /** Measured / target ratio (0 when target is invalid). */
    val ratio: Double get() = if (targetFps <= 0 || measuredFps <= 0) 0.0 else measuredFps.toDouble() / targetFps

    /** True when the measurement carries usable evidence. */
    fun usable(): Boolean = frames > 0L && windowMs > 0L && measuredAtMs >= 0L

    /** True when the window closed within [freshnessMs] of [nowMs] (and is not future). */
    fun fresh(nowMs: Long, freshnessMs: Long = 15_000L): Boolean =
        measuredAtMs >= 0L && nowMs >= measuredAtMs && nowMs - measuredAtMs <= freshnessMs
}

/** Health classification for ONE encoder group. Never fabricated as healthy. */
internal enum class GroupHealth {
    /** Sustained (>= 1.5 s) measured window at >= 90% of target, no backpressure. */
    HEALTHY,
    /** Sustained or non-sustained window below the healthy band but >= 60%. */
    OBSERVING,
    /** Sustained 50-60% band or pressure — optional work must yield. */
    CONSTRAINED,
    /** Below 50% of target or worst-case delivery. */
    CRITICAL,
    /** Window exists but is expired — fresh evidence could not be established. */
    STALE,
    /** A member of the group is in a terminal FAILED state. */
    FAILED,
    /** No usable/identity-consistent window — nothing honest to report. */
    UNKNOWN
}

/** Thresholds and aggregate composition for the multistream Smart Auto view. */
internal object MultistreamHealth {
    const val MIN_HEALTHY_WINDOW_MS = 1_500L

    /**
     * Classify ONE group. [window] is the honest measurement from the sweep;
     * [currentConfigKey] and [currentGeneration] must be the LIVE values at read time.
     * [backpressured] disables HEALTHY classification; [memberFailed] forces FAILED.
     */
    fun classify(
        window: GroupHealthWindow?,
        nowMs: Long,
        currentConfigKey: String?,
        currentGeneration: Long?,
        backpressured: Boolean = false,
        memberFailed: Boolean = false,
        freshnessMs: Long = 15_000L
    ): GroupHealth {
        if (memberFailed) return GroupHealth.FAILED
        if (window == null || !window.usable()) return GroupHealth.UNKNOWN
        // Future timestamps are never accepted — the window is meaningless.
        if (window.measuredAtMs > nowMs) return GroupHealth.UNKNOWN
        // Identity: wrong generation / wrong config / wrong target / mismatched shape —
        // never healthy. Treated as UNKNOWN, never silently re-classified.
        if (currentGeneration == null || currentGeneration <= 0L ||
            window.codecGeneration != currentGeneration) return GroupHealth.UNKNOWN
        if (currentConfigKey == null || currentConfigKey.isBlank() ||
            window.configKey != currentConfigKey) return GroupHealth.UNKNOWN
        if (window.ratio <= 0.0) return GroupHealth.UNKNOWN
        if (!window.fresh(nowMs, freshnessMs)) return GroupHealth.STALE
        val ratio = window.ratio
        return when {
            backpressured -> GroupHealth.CONSTRAINED
            ratio >= 0.90 && window.windowMs >= MIN_HEALTHY_WINDOW_MS -> GroupHealth.HEALTHY
            ratio >= 0.90 -> GroupHealth.OBSERVING   // transient, not sustained
            ratio >= 0.60 -> GroupHealth.OBSERVING
            ratio >= 0.50 -> GroupHealth.CONSTRAINED
            else -> GroupHealth.CRITICAL
        }
    }

    /** The aggregate never hides a degraded sibling: each HEALTHY count is genuinely healthy. */
    fun aggregate(classifications: List<GroupHealth>): MultistreamAggregate {
        var healthy = 0; var degraded = 0; var stale = 0; var failed = 0; var unmeasured = 0
        for (c in classifications) when (c) {
            GroupHealth.HEALTHY -> healthy++
            GroupHealth.OBSERVING, GroupHealth.CONSTRAINED, GroupHealth.CRITICAL -> degraded++
            GroupHealth.STALE -> stale++
            GroupHealth.FAILED -> failed++
            GroupHealth.UNKNOWN -> unmeasured++
        }
        return MultistreamAggregate(healthy, degraded, stale, failed, unmeasured)
    }
}

/**
 * Bounded aggregate over the active encoder groups. Every count is explicit so
 * healthy siblings are never inflated by degraded ones.
 */
internal class MultistreamAggregate(
    val healthyCount: Int,
    val degradedCount: Int,
    val staleCount: Int,
    val failedCount: Int,
    val unmeasuredCount: Int
) {
    val groupCount: Int get() = healthyCount + degradedCount + staleCount + failedCount + unmeasuredCount

    val measuredDegraded: Int get() = degradedCount

    /** True only when at least one group is honestly healthy. */
    val hasHealthyGroup: Boolean get() = healthyCount > 0

    /** Healthy fraction of the measured groups — never fabricated. */
    val healthyFraction: Double
        get() {
            val measured = healthyCount + degradedCount
            return if (measured == 0) 0.0 else healthyCount.toDouble() / measured
        }
}
