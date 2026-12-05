package com.pedro.rtmp.rtmp

/** Per-client fixed-schema observations; no endpoint, payload, description or credentials. */
class DeliveryStats(private val clockMs: () -> Long = { System.nanoTime() / 1_000_000 }) {
  enum class Event { IDLE, CONNECTING, PUBLISH_ACCEPTED, SERVER_REJECTED, SERVER_UNPUBLISHED, SERVER_CLOSED, READ_FAILED, WRITE_FAILED, DISCONNECTED }
  data class Rate(val packets: Int = 0, val fps: Double = 0.0, val bitrateBps: Double = 0.0,
    val intervalMeanMs: Double? = null, val intervalJitterMs: Double? = null, val truncated: Boolean = false)
  data class Snapshot(val generation: Long, val event: Event, val eventMs: Long,
    val videoPackets: Long, val audioPackets: Long, val videoBytes: Long, val audioBytes: Long,
    val lastVideoMs: Long?, val lastAudioMs: Long?, val avcConfig: Boolean, val keyframe: Boolean,
    val video5: Rate = Rate(), val video30: Rate = Rate(), val audio5: Rate = Rate(), val audio30: Rate = Rate(),
    val failure: Event? = null, val failureMs: Long? = null)
  private var value = Snapshot(0, Event.IDLE, 0, 0, 0, 0, 0, null, null, false, false)
  private val times = LongArray(8192)
  private val sizes = LongArray(8192)
  private val kinds = BooleanArray(8192)
  private var head = 0
  private var count = 0
  private var epoch = 0L
  @Synchronized fun eventIfCurrent(generation: Long, event: Event) {
    if (value.generation == generation) event(event)
  }
  @Synchronized fun writtenIfCurrent(generation: Long, video: Boolean, bytes: Long, config: Boolean, keyframe: Boolean) {
    if (value.generation == generation) written(video, bytes, config, keyframe)
  }
  @Synchronized fun generation(): Long = value.generation
  /** Cheap current-generation state without scanning rate-history rings. */
  @Synchronized fun readinessSnapshot(): Snapshot = value
  @Synchronized fun isCurrent(generation: Long): Boolean = value.generation == generation
  /** Current accepted publication and socket-write evidence; not receiver or decode proof. */
  @Synchronized fun hasPublishedAvcConfigAndKeyframe(): Boolean =
    value.event == Event.PUBLISH_ACCEPTED && value.failure == null && value.avcConfig && value.keyframe
  @Synchronized fun reset() {
    epoch = clockMs(); head = 0; count = 0
    value = Snapshot(value.generation + 1, Event.CONNECTING, epoch, 0, 0, 0, 0, null, null, false, false)
  }
  @Synchronized fun event(event: Event) {
    val failure = event in setOf(Event.SERVER_REJECTED, Event.SERVER_UNPUBLISHED, Event.SERVER_CLOSED, Event.READ_FAILED, Event.WRITE_FAILED)
    value = value.copy(event = event, eventMs = clockMs(),
      failure = if (failure) event else value.failure, failureMs = if (failure) clockMs() else value.failureMs)
  }
  /** Invoke only AFTER successful socket write, never on dequeue/queue admission. */
  @Synchronized fun written(video: Boolean, bytes: Long, config: Boolean = false, keyframe: Boolean = false) {
    if (bytes <= 0) return
    val now = clockMs()
    times[head] = now; sizes[head] = bytes; kinds[head] = video
    head = (head + 1) % times.size; count = minOf(count + 1, times.size)
    value = if (video) value.copy(videoPackets = value.videoPackets + 1, videoBytes = value.videoBytes + bytes,
      lastVideoMs = now, avcConfig = value.avcConfig || config, keyframe = value.keyframe || keyframe)
    else value.copy(audioPackets = value.audioPackets + 1, audioBytes = value.audioBytes + bytes, lastAudioMs = now)
  }
  private fun rate(video: Boolean, seconds: Int, now: Long): Rate {
    val window = seconds * 1000L
    val oldest = if (count == times.size) times[head] else epoch
    val span = (now - maxOf(epoch, now - window, oldest)).coerceAtLeast(1) / 1000.0
    var packets = 0
    var bytes = 0L
    var previous = -1L
    var intervals = 0
    var mean = 0.0
    var m2 = 0.0
    // Ring is already time-ordered. Walk newest first, stop outside the window;
    // no per-packet lists, sorting, zip pairs or squared-deviation allocations.
    for (offset in 0 until count) {
      val i = (head - 1 - offset + times.size) % times.size
      val age = now - times[i]
      if (age >= window) break
      if (age < 0 || kinds[i] != video) continue
      packets++; bytes += sizes[i]
      if (previous >= 0) {
        val interval = (previous - times[i]).toDouble()
        intervals++
        val delta = interval - mean
        mean += delta / intervals
        m2 += delta * (interval - mean)
      }
      previous = times[i]
    }
    return Rate(packets, packets / span, bytes * 8 / span,
      if (intervals > 0) mean else null,
      if (intervals > 0) kotlin.math.sqrt((m2 / intervals).coerceAtLeast(0.0)) else null,
      count == times.size && now - oldest < window)
  }

  @Synchronized fun snapshot(): Snapshot {
    val now = clockMs()
    return value.copy(video5 = rate(true, 5, now), video30 = rate(true, 30, now),
      audio5 = rate(false, 5, now), audio30 = rate(false, 30, now))
  }
}

/** RTMP server codes, not a parser for arbitrary human warnings/descriptions. */
object PublishStatus {
  fun failure(code: String?): DeliveryStats.Event? = when (code) {
    "NetConnection.Connect.Rejected", "NetConnection.Connect.Failed", "NetStream.Publish.BadName",
    "NetStream.Publish.Failed", "NetStream.Publish.Denied", "NetStream.Publish.Rejected", "NetStream.Failed" -> DeliveryStats.Event.SERVER_REJECTED
    "NetConnection.Connect.Closed" -> DeliveryStats.Event.SERVER_CLOSED
    "NetStream.Unpublish.Success", "NetStream.Play.UnpublishNotify" -> DeliveryStats.Event.SERVER_UNPUBLISHED
    else -> null
  }
}

/** The production socket-write accounting boundary, also exercised by deterministic failure injection. */
inline fun successfulPacketWrite(stats: DeliveryStats, video: Boolean, config: Boolean = false,
  keyframe: Boolean = false, generation: Long = stats.generation(), write: () -> Long): Long {
  if (!stats.isCurrent(generation)) throw java.util.concurrent.CancellationException("Retired transport generation")
  try {
    val bytes = write()
    stats.writtenIfCurrent(generation, video, bytes, config, keyframe)
    return bytes
  } catch (error: Exception) {
    if (error !is java.util.concurrent.CancellationException) stats.eventIfCurrent(generation, DeliveryStats.Event.WRITE_FAILED)
    throw error
  }
}

/** True means the reader must end; a nonterminal timeout is not a server rejection. */
inline fun reportReadFailure(error: Throwable, timedOut: Boolean, enabled: Boolean,
  stats: DeliveryStats, generation: Long = stats.generation(), notify: () -> Unit): Boolean {
  if (timedOut || error is java.util.concurrent.CancellationException || !stats.isCurrent(generation)) return false
  stats.eventIfCurrent(generation, DeliveryStats.Event.READ_FAILED)
  if (enabled && stats.isCurrent(generation)) notify()
  return true
}
