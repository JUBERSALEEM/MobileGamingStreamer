package com.jubersaleem.mobilegamingstreamer.capture

/** Match RootEncoder AAC's frameTime - startTime convention for surface video. */
object SessionMediaClock {
    fun videoPresentationNs(nowNs: Long, epochNs: Long, lastPtsNs: Long): Long =
        FramePacing.nextPresentationNs((nowNs - epochNs).coerceAtLeast(0L), lastPtsNs)
}
