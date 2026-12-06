package com.jubersaleem.mobilegamingstreamer.capture

/** UI-side ordering within a separately verified status owner. All calls on the
 * overlay handler. The caller must reject snapshots for a non-current owner. */
internal class FpsStatusSnapshot {
    private var owner = ""
    private var fps = 0
    private var at = 0L
    fun observe(owner: String, fps: Int, atMs: Long) {
        if (owner.isBlank()) { clear(); return }
        if (this.owner != owner) { clear(); this.owner = owner }
        if (atMs < at || atMs < 0) return
        this.fps = fps
        at = atMs
    }
    fun value(nowMs: Long, currentOwner: String): Int =
        if (StatusObservationFence.current(owner, currentOwner)) RecentEncoderFps.fresh(fps, at, nowMs) else 0
    fun clear() { owner = ""; fps = 0; at = 0L }
}
