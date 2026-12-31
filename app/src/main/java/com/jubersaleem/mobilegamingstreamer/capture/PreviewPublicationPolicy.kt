package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Feeds the render-loop paths that publish the capture-session view model —
 * [NativeScenePreviewRegistry] (and only there). Pure: no state, no Android,
 * no latches. Pins the whole "is this publication worth doing?" question so
 * the hot render loop never pays a latch + write for a steady session.
 *
 * The contract: nothing is ever republished when the previous publication is
 * already current for the same session epoch. A stale epoch, a dims change or
 * a non-LIVE state is always worth a publish.
 */
internal object PreviewPublicationPolicy {
    /**
     * Is a publication needed after this call frame?
     * [previousLive] — the last published state was LIVE.
     * [epochCurrent] — the publication epoch still belongs to this session.
     * [width],[height] — the current frame dims.
     */
    fun stale(
        previousLive: Boolean,
        previousWidth: Int,
        previousHeight: Int,
        epochCurrent: Boolean,
        width: Int,
        height: Int,
    ): Boolean =
        !(epochCurrent && previousLive && previousWidth == width && previousHeight == height)
}
