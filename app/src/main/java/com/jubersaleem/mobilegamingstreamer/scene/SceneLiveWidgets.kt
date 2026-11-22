package com.jubersaleem.mobilegamingstreamer.scene

/**
 * K9 data-widget contract: provider-independent live metrics rendered as
 * scene layers (VIEWERS viewer count, STATUS on-air indicator).
 *
 * A widget never knows its provider. [WidgetMetrics] is a snapshot pushed
 * by the broadcast session (RTMP connection truth) and — in Phase L — by
 * platform providers (YouTube/Twitch viewer counts). Renderers and
 * previews call [render] with the latest snapshot; identical input always
 * yields identical text on stream and in every preview.
 *
 * Viewer-count states (the unavailable/disconnected/loading/zero ladder):
 * - [ViewerState.LOADING]: provider attached, first value not yet
 *   delivered (or the bus holds no snapshot yet).
 * - [ViewerState.UNAVAILABLE]: no provider attached (RTMP-only stream has
 *   no viewer-count source; provider APIs disabled).
 * - [ViewerState.DISCONNECTED]: provider attached but its link dropped
 *   (auth expiry, network, quota) — distinct from LOADING because the
 *   value shown before may be stale, and distinct from UNAVAILABLE
 *   because recovery is expected.
 * - value present: live count, or explicit zero ("0") when the provider
 *   reports an empty room. Zero is a value, never a placeholder.
 */
object SceneLiveWidgets {
    /**
     * Fixed-box measure string for VIEWERS (widest plausible "88,888"
     * compact count — stable placement forever, same pattern as the
     * H9 clock boxes).
     */
    const val VIEWERS_WORST_CASE = "88,888"

    /**
     * Fixed-box measure string for STATUS ("OFF AIR" is the widest of
     * the rendered labels).
     */
    const val STATUS_WORST_CASE = "OFF AIR"

    /**
     * Display tokens rendered for a missing viewer count. Public so the
     * GL renderer, the editor preview, and tests spell them identically.
     */
    const val VIEWERS_LOADING_TOKEN = "…"
    const val VIEWERS_UNAVAILABLE_TOKEN = "–"
    const val VIEWERS_DISCONNECTED_TOKEN = "!"

    /** Display labels for the on-air indicator. */
    const val STATUS_LIVE_LABEL = "LIVE"
    const val STATUS_OFF_AIR_LABEL = "OFF AIR"

    /** Provider-readiness ladder for the viewer count. */
    enum class ViewerState {
        /** Provider attached, first value not yet delivered. */
        LOADING,

        /** No provider attached — no viewer-count source exists. */
        UNAVAILABLE,

        /** Provider attached but its link dropped; recovery expected. */
        DISCONNECTED,
    }

    /**
     * One immutable metrics snapshot. [viewerCount] is null unless the
     * provider delivered a value; [viewerState] explains a null count.
     * [live] is connection truth (RTMP publishing), never derived from
     * provider data.
     */
    data class WidgetMetrics(
        val viewerCount: Long? = null,
        val viewerState: ViewerState = ViewerState.UNAVAILABLE,
        val live: Boolean = false,
    ) {
        companion object {
            /** Empty snapshot before any provider/session data arrives. */
            val EMPTY = WidgetMetrics()
        }
    }

    /**
     * Rendered text for a VIEWERS layer. A delivered count formats
     * compact (1.2K); a null count renders its state token. Negative
     * counts clamp to zero (a provider glitch must not print "-3").
     */
    fun renderViewers(metrics: WidgetMetrics): String {
        val count = metrics.viewerCount
        if (count != null) return formatCount(count.coerceAtLeast(0L))
        return when (metrics.viewerState) {
            ViewerState.LOADING -> VIEWERS_LOADING_TOKEN
            ViewerState.UNAVAILABLE -> VIEWERS_UNAVAILABLE_TOKEN
            ViewerState.DISCONNECTED -> VIEWERS_DISCONNECTED_TOKEN
        }
    }

    /** Rendered text for a STATUS layer: live truth only. */
    fun renderStatus(metrics: WidgetMetrics): String =
        if (metrics.live) STATUS_LIVE_LABEL else STATUS_OFF_AIR_LABEL

    /**
     * Compact ASCII count: raw below 1,000, one-decimal K/M/B above
     * (1,500 → "1.5K", 12,000 → "12K", 2,500,000 → "2.5M").
     * Locale-independent: hand-rolled, never localized digits.
     */
    fun formatCount(count: Long): String {
        val safe = count.coerceAtLeast(0L)
        if (safe < 1_000L) return safe.toString()
        val scaled: Double
        val suffix: String
        if (safe < 1_000_000L) {
            scaled = safe / 1_000.0
            suffix = "K"
        } else if (safe < 1_000_000_000L) {
            scaled = safe / 1_000_000.0
            suffix = "M"
        } else {
            scaled = safe / 1_000_000_000.0
            suffix = "B"
        }
        var rounded = kotlin.math.round(scaled * 10) / 10.0
        var suffixOut = suffix
        // Rounding can push a value into the next unit (999.9K → 1M):
        // promote instead of printing "1000K".
        if (rounded >= 1000.0 && suffixOut != "B") {
            rounded /= 1000.0
            suffixOut = if (suffixOut == "K") "M" else "B"
        }
        val text = if (rounded == kotlin.math.floor(rounded)) {
            rounded.toLong().toString()
        } else {
            // One decimal, ASCII dot, no grouping.
            val whole = kotlin.math.floor(rounded).toLong()
            val frac = kotlin.math.round((rounded - whole) * 10).toInt()
            "$whole.$frac"
        }
        return text + suffixOut
    }
}
