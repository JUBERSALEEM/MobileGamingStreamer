package com.jubersaleem.mobilegamingstreamer.capture

/** Configuration submitted to a single RTMP transport, not receiver evidence.
 * The owner must capture and apply it while the encoder profile is fenced. */
internal data class TransportVideoProfile(val width: Int, val height: Int, val fps: Int) {
    fun apply(setResolution: (Int, Int) -> Unit, setFps: (Int) -> Unit, setQueueCapacity: (Int) -> Unit) {
        setResolution(width, height)
        setFps(fps)
        setQueueCapacity(VideoBacklogPolicy.queueCapacityFor(fps))
    }
}
