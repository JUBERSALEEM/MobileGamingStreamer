package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats

/** Exact codec-output to local socket-write correlation for one encoder owner.
 * This does not correlate capture, codec input, GL, PCM, or remote playback.
 * Only unchanged callback PTS carried into the RTMP media frame is matched.
 * Any regression or repeated output PTS makes correlation ambiguous until
 * retirement. Video and audio use separate bounded tables. */
internal class SharedCodecSocketLineage(private val ownerId: Long, capacity: Int = 4096,
    private val media: Media = Media.VIDEO) {
    enum class Media { VIDEO, AUDIO }
    init { require(ownerId > 0 && capacity in 16..8192) }
    data class Match(val encoderOwnerId: Long, val destinationSlot: Int, val senderGeneration: Long,
        val codecPtsUs: Long, val encodedAtMs: Long, val socketWriteAtMs: Long, val media: Media = Media.VIDEO)
    private val keys = LongArray(capacity) { -1L }
    private val observed = LongArray(capacity)
    private var lastPts: Long? = null
    private var lastAt: Long? = null
    private var ambiguous = false
    private var retired = false

    private fun slot(pts: Long): Int {
        var x = pts xor (pts ushr 33)
        x *= -49064778989728563L
        x = x xor (x ushr 33)
        return ((x and Long.MAX_VALUE) % keys.size).toInt()
    }

    @Synchronized fun encoded(ptsUs: Long, nowSocketMs: Long) {
        if (retired || ambiguous) return
        if (ptsUs < 0 || nowSocketMs < 0 || lastPts?.let { ptsUs <= it } == true ||
            lastAt?.let { nowSocketMs < it } == true) {
            ambiguous = true
            return
        }
        lastPts = ptsUs; lastAt = nowSocketMs
        val i = slot(ptsUs); keys[i] = ptsUs; observed[i] = nowSocketMs
    }

    @Synchronized fun match(slotId: Int, stats: DeliveryStats.Snapshot?, nowSocketMs: Long): Match? {
        if (retired || ambiguous || slotId < 0 || stats == null || stats.generation <= 0 ||
            stats.event != DeliveryStats.Event.PUBLISH_ACCEPTED || stats.failure != null || nowSocketMs < 0 ||
            stats.eventMs < 0 || stats.eventMs > nowSocketMs) return null
        val pts = (if (media == Media.VIDEO) stats.lastVideoMediaPtsUs else stats.lastAudioMediaPtsUs) ?: return null
        val writeAt = (if (media == Media.VIDEO) stats.lastVideoMediaMs else stats.lastAudioMediaMs) ?: return null
        if (pts < 0 || writeAt < 0 || writeAt > nowSocketMs || nowSocketMs - writeAt >= 10_000) return null
        val i = slot(pts)
        if (keys[i] != pts) return null
        val encodedAt = observed[i]
        // Millisecond equality is ambiguous: require encoding strictly after
        // this socket's publish acceptance, not a pre-reconnect queued frame.
        if (encodedAt <= stats.eventMs || encodedAt > writeAt || nowSocketMs - encodedAt >= 10_000) return null
        return Match(ownerId, slotId, stats.generation, pts, encodedAt, writeAt, media)
    }

    @Synchronized fun retire() { retired = true }
}
