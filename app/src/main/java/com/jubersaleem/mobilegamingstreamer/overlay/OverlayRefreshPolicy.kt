package com.jubersaleem.mobilegamingstreamer.overlay

/** Hidden UI must not repeatedly format the service's ASI observations. */
internal object OverlayRefreshPolicy {
    fun shouldRefresh(attached: Boolean, visible: Boolean): Boolean = attached && visible

    /** The chat surface (panel, or the layer-2 cards) must not refresh while the
     * overlay is hidden or detached — a 1.5s wake + bus read + hint repaint costs
     * the same as a tick even when nothing is visible. */
    fun chatHidden(attached: Boolean, userHidden: Boolean): Boolean = !attached || userHidden

    /** Layer-2 cards are visible only while their ticker is running and the
     * overlay is attached and not user-hidden. Stopping the ticker (bubble,
     * collapse, dismiss, destroy) must hide the window too — otherwise the
     * last cards stay frozen over gameplay. */
    fun cardsVisible(ticking: Boolean, attached: Boolean, userHidden: Boolean): Boolean =
        ticking && attached && !userHidden

    /** Defer optional formatting under the preview safety budget; event callbacks remain immediate. */
    fun intervalMs(previewConstrained: Boolean): Long = if (previewConstrained) 3_000L else 1_000L
}
