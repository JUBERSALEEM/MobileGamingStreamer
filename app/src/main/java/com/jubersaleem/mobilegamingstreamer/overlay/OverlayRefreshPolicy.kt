package com.jubersaleem.mobilegamingstreamer.overlay

/** Hidden UI must not repeatedly format the service's ASI observations. */
internal object OverlayRefreshPolicy {
    fun shouldRefresh(attached: Boolean, visible: Boolean): Boolean = attached && visible
}
