package com.jubersaleem.mobilegamingstreamer.scene

import android.graphics.Bitmap
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Ephemeral, opt-in capture preview. No disk, network, projection or capture owner.
 * Producer is the existing scene GL thread. Frames are small immutable snapshots.
 */
internal object SceneCapturePreview {
    data class Frame(val bitmap: Bitmap, val atMs: Long, val sourceWidth: Int, val sourceHeight: Int)
    private val mutable = MutableStateFlow<Frame?>(null)
    val frames = mutable.asStateFlow()
    private var owner: Any? = null
    private var readers = 0
    @Synchronized fun subscribe() { readers++ }
    @Synchronized fun unsubscribe() { readers = (readers - 1).coerceAtLeast(0); if (readers == 0) mutable.value = null }
    @Synchronized fun wantsFrames(): Boolean = readers > 0
    @Synchronized fun begin(token: Any) { owner = token; mutable.value = null }
    @Synchronized fun publish(token: Any, bitmap: Bitmap, sourceWidth: Int, sourceHeight: Int) {
        if (owner === token && readers > 0) mutable.value = Frame(bitmap, SystemClock.elapsedRealtime(), sourceWidth, sourceHeight)
    }
    @Synchronized fun end(token: Any) { if (owner === token) { owner = null; mutable.value = null } }
}
