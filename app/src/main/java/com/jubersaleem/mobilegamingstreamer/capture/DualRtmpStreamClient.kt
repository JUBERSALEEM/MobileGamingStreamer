package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.common.socket.base.SocketType
import com.pedro.library.util.streamclient.RtmpStreamClient
import com.pedro.library.util.streamclient.StreamBaseClient

/**
 * N2 dual-output client: one [StreamBaseClient] over TWO independent
 * [RtmpStreamClient]s fed by the single shared encoder.
 *
 * - Configuration fans out to both outputs (retry budgets, logging,
 *   cache sizing, socket options): the two destinations stay
 *   identically tuned.
 * - Telemetry getters report the PRIMARY output, preserving the M6
 *   stream-health semantics byte-for-byte in single-output mode.
 *   Per-output truth lives on [primary]/[secondary] directly.
 * - `reTry` retries the primary (the service recovery driver keeps
 *   its single-output behavior); the secondary gets its own
 *   [reTrySecondary] so one destination's recovery never disturbs
 *   the other (N3 failure isolation).
 */
class DualRtmpStreamClient(
    val primary: RtmpStreamClient,
    val secondary: RtmpStreamClient
) : StreamBaseClient() {

    /** Retry the secondary output only (independent recovery). */
    fun reTrySecondary(delay: Long, reason: String, backupUrl: String? = null): Boolean {
        return secondary.reTry(delay, reason, backupUrl)
    }

    override fun setAuthorization(user: String?, password: String?) {
        primary.setAuthorization(user, password)
        secondary.setAuthorization(user, password)
    }

    override fun reTry(delay: Long, reason: String, backupUrl: String?): Boolean {
        return primary.reTry(delay, reason, backupUrl)
    }

  override fun setReTries(reTries: Int) {
    primary.setReTries(reTries)
    secondary.setReTries(reTries)
  }

  /** Realign one destination's retry budget without touching the sibling. */
  fun setPrimaryReTries(reTries: Int) = primary.setReTries(reTries)
  fun setSecondaryReTries(reTries: Int) = secondary.setReTries(reTries)

    override fun hasCongestion(percentUsed: Float): Boolean {
        return primary.hasCongestion(percentUsed)
    }

    /** Secondary congestion (dashboard/second-output health). */
    fun hasSecondaryCongestion(percentUsed: Float): Boolean {
        return secondary.hasCongestion(percentUsed)
    }

    override fun setLogs(enabled: Boolean) {
        primary.setLogs(enabled)
        secondary.setLogs(enabled)
    }

    override fun setCheckServerAlive(enabled: Boolean) {
        primary.setCheckServerAlive(enabled)
        secondary.setCheckServerAlive(enabled)
    }

    override fun resizeCache(newSize: Int) {
        primary.resizeCache(newSize)
        secondary.resizeCache(newSize)
    }

    override fun clearCache() {
        primary.clearCache()
        secondary.clearCache()
    }

    override fun getCacheSize(): Int = primary.getCacheSize()
    override fun getItemsInCache(): Int = primary.getItemsInCache()
    override fun getQueueBytesOut(): Long = primary.getQueueBytesOut()
    override fun getSentAudioFrames(): Long = primary.getSentAudioFrames()
    override fun getSentVideoFrames(): Long = primary.getSentVideoFrames()
    override fun getBytesSend(): Long = primary.getBytesSend()
    override fun getDroppedAudioFrames(): Long = primary.getDroppedAudioFrames()
    override fun getDroppedVideoFrames(): Long = primary.getDroppedVideoFrames()

    override fun resetSentAudioFrames() {
        primary.resetSentAudioFrames()
        secondary.resetSentAudioFrames()
    }

    override fun resetSentVideoFrames() {
        primary.resetSentVideoFrames()
        secondary.resetSentVideoFrames()
    }

    override fun resetDroppedAudioFrames() {
        primary.resetDroppedAudioFrames()
        secondary.resetDroppedAudioFrames()
    }

    override fun resetDroppedVideoFrames() {
        primary.resetDroppedVideoFrames()
        secondary.resetDroppedVideoFrames()
    }

    override fun resetBytesSend() {
        primary.resetBytesSend()
        secondary.resetBytesSend()
    }

    override fun setOnlyAudio(onlyAudio: Boolean) {
        primary.setOnlyAudio(onlyAudio)
        secondary.setOnlyAudio(onlyAudio)
    }

    override fun setOnlyVideo(onlyVideo: Boolean) {
        primary.setOnlyVideo(onlyVideo)
        secondary.setOnlyVideo(onlyVideo)
    }

    override fun setBitrateExponentialFactor(factor: Float) {
        primary.setBitrateExponentialFactor(factor)
        secondary.setBitrateExponentialFactor(factor)
    }

    override fun getBitrateExponentialFactor(): Float {
        return primary.getBitrateExponentialFactor()
    }

    override fun setSocketType(type: SocketType) {
        primary.setSocketType(type)
        secondary.setSocketType(type)
    }

    override fun setSocketTimeout(timeout: Long) {
        primary.setSocketTimeout(timeout)
        secondary.setSocketTimeout(timeout)
    }

    override fun setDelay(millis: Long) {
        primary.setDelay(millis)
        secondary.setDelay(millis)
    }
}
