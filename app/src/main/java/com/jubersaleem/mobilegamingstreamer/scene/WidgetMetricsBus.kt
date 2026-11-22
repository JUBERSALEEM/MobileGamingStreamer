package com.jubersaleem.mobilegamingstreamer.scene

/**
 * K9 provider-independent metrics bus: the single process-wide holder for
 * the [SceneLiveWidgets.WidgetMetrics] snapshot rendered by VIEWERS and
 * STATUS layers.
 *
 * Writers (each owns its own field, never the whole snapshot):
 * - the broadcast service publishes connection truth via [markLive]
 *   (RTMP publishing state — the same `live` bit the status broadcast
 *   carries);
 * - platform providers (Phase L: YouTube/Twitch) publish viewer counts
 *   via [markViewerCount] / [markViewerState].
 *
 * Readers (GL renderer, editor preview, mini previews) poll [current] at
 * render/tick time — no reactive plumbing, no threads, no lifecycle. The
 * snapshot is immutable and published through a volatile reference, so a
 * GL-thread read racing a provider write always sees a whole snapshot,
 * never a torn one.
 *
 * Persistence ([encodeSnapshot]/[decodeSnapshot]) covers the provider
 * half only: the viewer count/state survives process death so a
 * recreated UI shows the last-known value instead of UNAVAILABLE. The
 * `live` bit is connection truth and is NEVER restored from disk — a
 * restarted process is not live until the service republishes.
 */
object WidgetMetricsBus {
    @Volatile
    private var snapshot: SceneLiveWidgets.WidgetMetrics =
        SceneLiveWidgets.WidgetMetrics.EMPTY

    /** Latest whole snapshot (immutable — safe to hold across a frame). */
    val current: SceneLiveWidgets.WidgetMetrics
        get() = snapshot

    /** Whole-snapshot replace (startup seed, tests). Never throws. */
    fun update(snapshot: SceneLiveWidgets.WidgetMetrics) {
        this.snapshot = snapshot
    }

    /** Service only: overlay connection truth, keep provider fields. */
    fun markLive(live: Boolean) {
        val before = snapshot
        if (before.live == live) return
        snapshot = before.copy(live = live)
    }

    /** Provider only: overlay a delivered count (null clears it). */
    fun markViewerCount(count: Long?) {
        val before = snapshot
        val safe = count?.coerceAtLeast(0L)
        if (before.viewerCount == safe) return
        snapshot = before.copy(viewerCount = safe)
    }

    /** Provider only: overlay readiness (loading/link state). */
    fun markViewerState(state: SceneLiveWidgets.ViewerState) {
        val before = snapshot
        if (before.viewerState == state) return
        snapshot = before.copy(viewerState = state)
    }

    /**
     * Persisted form: `<count>|<STATE>`, count empty when null
     * ("42|LOADING", "|UNAVAILABLE"). The live bit is deliberately
     * excluded (connection truth is never restored from disk).
     */
    fun encodeSnapshot(snapshot: SceneLiveWidgets.WidgetMetrics): String {
        val count = snapshot.viewerCount?.coerceAtLeast(0L)?.toString() ?: ""
        return count + "|" + snapshot.viewerState.name
    }

    /**
     * Tolerant decode: garbage/blank/unknown states self-heal to
     * [SceneLiveWidgets.WidgetMetrics.EMPTY] (live=false always).
     * Never throws.
     */
    fun decodeSnapshot(raw: String?): SceneLiveWidgets.WidgetMetrics {
        if (raw.isNullOrBlank()) return SceneLiveWidgets.WidgetMetrics.EMPTY
        try {
            val parts = raw.split("|")
            if (parts.size != 2) return SceneLiveWidgets.WidgetMetrics.EMPTY
            val count = if (parts[0].isEmpty()) {
                null
            } else {
                val parsed = parts[0].toLongOrNull() ?: return SceneLiveWidgets.WidgetMetrics.EMPTY
                if (parsed < 0L) return SceneLiveWidgets.WidgetMetrics.EMPTY
                parsed
            }
            val state = try {
                SceneLiveWidgets.ViewerState.valueOf(parts[1])
            } catch (_: IllegalArgumentException) {
                return SceneLiveWidgets.WidgetMetrics.EMPTY
            }
            return SceneLiveWidgets.WidgetMetrics(
                viewerCount = count,
                viewerState = state,
                live = false
            )
        } catch (_: Exception) {
            return SceneLiveWidgets.WidgetMetrics.EMPTY
        }
    }
}
