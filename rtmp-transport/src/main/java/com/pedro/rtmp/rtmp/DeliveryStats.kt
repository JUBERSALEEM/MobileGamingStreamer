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
    val failure: Event? = null, val failureMs: Long? = null,
    /** Source codec timestamps on actual data writes, not RTMP millisecond timestamps or receiver evidence. */
    val lastVideoMediaPtsUs: Long? = null, val lastVideoMediaMs: Long? = null,
    val lastAudioMediaPtsUs: Long? = null, val lastAudioMediaMs: Long? = null)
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
  @Synchronized fun writtenIfCurrent(generation: Long, video: Boolean, bytes: Long, config: Boolean, keyframe: Boolean,
    mediaPtsUs: Long? = null) {
    if (value.generation == generation) written(video, bytes, config, keyframe, mediaPtsUs)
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
  @Synchronized fun written(video: Boolean, bytes: Long, config: Boolean = false, keyframe: Boolean = false,
    mediaPtsUs: Long? = null) {
    if (bytes <= 0) return
    val now = clockMs()
    val pts = mediaPtsUs?.takeIf { it >= 0 && !config }
    times[head] = now; sizes[head] = bytes; kinds[head] = video
    head = (head + 1) % times.size; count = minOf(count + 1, times.size)
    value = if (video) value.copy(videoPackets = value.videoPackets + 1, videoBytes = value.videoBytes + bytes,
      lastVideoMs = now, avcConfig = value.avcConfig || config, keyframe = value.keyframe || keyframe,
      lastVideoMediaPtsUs = pts ?: value.lastVideoMediaPtsUs,
      lastVideoMediaMs = if (pts != null) now else value.lastVideoMediaMs)
    else value.copy(audioPackets = value.audioPackets + 1, audioBytes = value.audioBytes + bytes, lastAudioMs = now,
      lastAudioMediaPtsUs = pts ?: value.lastAudioMediaPtsUs,
      lastAudioMediaMs = if (pts != null) now else value.lastAudioMediaMs)
  }
  /** One newest-first pass supplies both media types and windows. */
  private class WindowAccumulator {
    var packets = 0
    var bytes = 0L
    private var previous = -1L
    private var intervals = 0
    private var mean = 0.0
    private var m2 = 0.0
    fun reset() { packets = 0; bytes = 0; previous = -1; intervals = 0; mean = 0.0; m2 = 0.0 }
    fun add(at: Long, size: Long) {
      packets++; bytes += size
      if (previous >= 0) {
        val deltaInterval = (previous - at).toDouble()
        intervals++
        val delta = deltaInterval - mean
        mean += delta / intervals
        m2 += delta * (deltaInterval - mean)
      }
      previous = at
    }
    fun rate(spanSeconds: Double, truncated: Boolean): Rate = Rate(packets, packets / spanSeconds,
      bytes * 8 / spanSeconds, if (intervals > 0) mean else null,
      if (intervals > 0) kotlin.math.sqrt((m2 / intervals).coerceAtLeast(0.0)) else null, truncated)
  }

  // Reused only while holding this instance's monitor; results remain immutable.
  private val video5 = WindowAccumulator(); private val video30 = WindowAccumulator()
  private val audio5 = WindowAccumulator(); private val audio30 = WindowAccumulator()

  @Synchronized fun snapshot(): Snapshot {
    val now = clockMs()
    val oldest = if (count == times.size) times[head] else epoch
    fun span(windowMs: Long) = (now - maxOf(epoch, now - windowMs, oldest)).coerceAtLeast(1) / 1000.0
    video5.reset(); video30.reset(); audio5.reset(); audio30.reset()
    var fiveSecondWindowEnded = false
    for (offset in 0 until count) {
      val i = (head - 1 - offset + times.size) % times.size
      val age = now - times[i]
      if (age >= 30_000) break
      if (age >= 5_000) fiveSecondWindowEnded = true
      if (age < 0) continue
      if (kinds[i]) {
        video30.add(times[i], sizes[i])
        if (!fiveSecondWindowEnded) video5.add(times[i], sizes[i])
      } else {
        audio30.add(times[i], sizes[i])
        if (!fiveSecondWindowEnded) audio5.add(times[i], sizes[i])
      }
    }
    val span5 = span(5_000); val span30 = span(30_000)
    val truncated5 = count == times.size && now - oldest < 5_000
    val truncated30 = count == times.size && now - oldest < 30_000
    return value.copy(video5 = video5.rate(span5, truncated5), video30 = video30.rate(span30, truncated30),
      audio5 = audio5.rate(span5, truncated5), audio30 = audio30.rate(span30, truncated30))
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
  keyframe: Boolean = false, generation: Long = stats.generation(), mediaPtsUs: Long? = null,
  write: () -> Long): Long {
  if (!stats.isCurrent(generation)) throw java.util.concurrent.CancellationException("Retired transport generation")
  try {
    val bytes = write()
    stats.writtenIfCurrent(generation, video, bytes, config, keyframe, mediaPtsUs)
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
