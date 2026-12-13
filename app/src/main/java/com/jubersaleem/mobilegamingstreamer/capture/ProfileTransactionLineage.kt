package com.jubersaleem.mobilegamingstreamer.capture

/** Local destination proof after a switch, on the socket monotonic clock. The
 * caller must separately revalidate transaction ownership and transport fences. */
internal object ProfileTransactionLineage {
    fun fresh(session: Long, group: String, destination: String, captureGeneration: Long,
        encoderGeneration: Long, socketEpochMs: Long, slot: Int, audioRequired: Boolean,
        video: VideoFrameLineage.Match?, audio: SharedCodecSocketLineage.Match?): Boolean {
        if (video == null || !video.sampledScreen || video.sessionId != session ||
            video.encoderGroupId != group || video.destinationId != destination ||
            video.captureGeneration != captureGeneration || video.encoderGeneration != encoderGeneration ||
            (video.captureAcquiredAtMs ?: -1L) <= socketEpochMs ||
            video.encodedAtMs <= socketEpochMs || video.socketWriteAtMs <= socketEpochMs) return false
        return !audioRequired || (audio != null && slot >= 0 &&
            audio.media == SharedCodecSocketLineage.Media.AUDIO && audio.encoderOwnerId == session &&
            audio.destinationSlot == slot && audio.senderGeneration == video.senderGeneration &&
            audio.encodedAtMs > socketEpochMs && audio.socketWriteAtMs > socketEpochMs)
    }
}
