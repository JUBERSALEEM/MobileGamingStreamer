package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Encoder-thread watchdog. Some codecs implement I_FRAME_INTERVAL as a frame
 * count, stretching a 2-second GOP to 12 seconds at a 10fps static repeat floor.
 * Request sync frames by media time instead, without raising the repeat rate.
 * A request is not proof the device produced an IDR; inspect actual keyframes.
 */
internal class KeyframeCadence {
    private var lastKeyframeUs: Long? = null
    private var firstFrameUs: Long? = null
    private var lastRequestUs: Long? = null
    var lastGapUs: Long? = null
        private set

    fun onFrame(ptsUs: Long, isKeyframe: Boolean): Boolean {
        if (firstFrameUs == null) firstFrameUs = ptsUs
        if (isKeyframe) {
            lastGapUs = lastKeyframeUs?.let { ptsUs - it }
            lastKeyframeUs = ptsUs
            lastRequestUs = null
            return false
        }
        val since = lastKeyframeUs ?: firstFrameUs ?: ptsUs
        if (ptsUs - since < TARGET_US) return false
        val previousRequest = lastRequestUs
        if (previousRequest != null && ptsUs - previousRequest < RETRY_US) return false
        lastRequestUs = ptsUs
        return true
    }

    companion object {
        const val TARGET_US = 2_000_000L
        const val RETRY_US = 1_000_000L
        const val WARNING_GAP_US = 4_000_000L
    }
}
