package com.jubersaleem.mobilegamingstreamer.overlay

/** Hidden UI must not repeatedly format the service's ASI observations. */
internal object OverlayRefreshPolicy {
    fun shouldRefresh(attached: Boolean, visible: Boolean): Boolean = attached && visible

    /** Defer optional formatting under the preview safety budget; event callbacks remain immediate. */
    fun intervalMs(previewConstrained: Boolean): Long = if (previewConstrained) 3_000L else 1_000L
}
