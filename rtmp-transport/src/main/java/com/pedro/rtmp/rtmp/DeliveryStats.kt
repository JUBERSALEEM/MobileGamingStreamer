package com.pedro.rtmp.rtmp

/** Per-client fixed-schema observations; no endpoint, payload, description or credentials. */
/** All timestamps share SystemClock.elapsedRealtime(), the same monotonic
 * clock used by service watchdogs and diagnostics, so stall durations and
 * freshness checks compare values from one clock domain. */
class DeliveryStats(private val clockMs: () -> Long = { android.os.SystemClock.elapsedRealtime() }) {
  enum class Event { IDLE, CONNECTING, PUBLISH_ACCEPTED, SERVER_REJECTED, SERVER_UNPUBLISHED, SERVER_CLOSED, READ_FAILED, WRITE_FAILED, DISCONNECTED }
  /** Last verified local connection milestone; never a receiver/playback claim. */
  enum class Stage {
    IDLE, ENDPOINT_VALIDATED, SOCKET_CONNECTING, TRANSPORT_ESTABLISHED, TLS_VERIFIED,
    RTMP_HANDSHAKE_COMPLETE, CONNECT_REQUEST_SENT, CONNECT_ACCEPTED, AUTHENTICATED,
    STREAM_CREATED, PUBLISH_REQUEST_SENT, PUBLISH_ACCEPTED, MEDIA_WRITE
  }
  data class Rate(val packets: Int = 0, val fps: Double = 0.0, val bitrateBps: Double = 0.0,
    val intervalMeanMs: Double? = null, val intervalJitterMs: Double? = null, val truncated: Boolean = false)
  data class Snapshot(val generation: Long, val event: Event, val eventMs: Long,
    val videoPackets: Long, val audioPackets: Long, val videoBytes: Long, val audioBytes: Long,
    val lastVideoMs: Long?, val lastAudioMs: Long?, val avcConfig: Boolean, val keyframe: Boolean,
    val video5: Rate = Rate(), val video30: Rate = Rate(), val audio5: Rate = Rate(), val audio30: Rate = Rate(),
    val failure: Event? = null, val failureMs: Long? = null,
    /** Source codec timestamps on actual data writes, not RTMP millisecond timestamps or receiver evidence. */
    val lastVideoMediaPtsUs: Long? = null, val lastVideoMediaMs: Long? = null,
    val lastAudioMediaPtsUs: Long? = null, val lastAudioMediaMs: Long? = null,
    val stage: Stage = Stage.IDLE, val stageMs: Long = 0L)
  private var gen = 0L
  private var currentEvent = Event.IDLE
  private var currentEventMs = 0L
  private var currentStage = Stage.IDLE
  private var currentStageMs = 0L
  private var videoPackets = 0L
  private var audioPackets = 0L
  private var videoBytes = 0L
  private var audioBytes = 0L
  private var lastVideoMs = -1L
  private var lastAudioMs = -1L
  private var avcConfig = false
  private var keyframe = false
  private var failureEvent: Event? = null
  private var failureMs = -1L
  private var lastVideoMediaPtsUs = -1L
  private var lastVideoMediaMs = -1L
  private var lastAudioMediaPtsUs = -1L
  private var lastAudioMediaMs = -1L
  private var cachedReadiness: Snapshot? = Snapshot(0, Event.IDLE, 0, 0, 0, 0, 0, null, null, false, false)
  private val times = LongArray(8192)
  private val sizes = LongArray(8192)
  private val kinds = BooleanArray(8192)
  private var head = 0
  private var count = 0
  private var epoch = 0L
  private fun buildReadiness(): Snapshot = cachedReadiness ?: Snapshot(
    generation = gen,
    event = currentEvent,
    eventMs = currentEventMs,
    videoPackets = videoPackets,
    audioPackets = audioPackets,
    videoBytes = videoBytes,
    audioBytes = audioBytes,
    lastVideoMs = if (lastVideoMs >= 0L) lastVideoMs else null,
    lastAudioMs = if (lastAudioMs >= 0L) lastAudioMs else null,
    avcConfig = avcConfig,
    keyframe = keyframe,
    failure = failureEvent,
    failureMs = if (failureMs >= 0L) failureMs else null,
    lastVideoMediaPtsUs = if (lastVideoMediaPtsUs >= 0L) lastVideoMediaPtsUs else null,
    lastVideoMediaMs = if (lastVideoMediaMs >= 0L) lastVideoMediaMs else null,
    lastAudioMediaPtsUs = if (lastAudioMediaPtsUs >= 0L) lastAudioMediaPtsUs else null,
    lastAudioMediaMs = if (lastAudioMediaMs >= 0L) lastAudioMediaMs else null,
    stage = currentStage,
    stageMs = currentStageMs
  ).also { cachedReadiness = it }
  @Synchronized fun eventIfCurrent(generation: Long, event: Event) {
    if (gen == generation) event(event)
  }
  @Synchronized fun writtenIfCurrent(generation: Long, video: Boolean, bytes: Long, config: Boolean, keyframe: Boolean,
    mediaPtsUs: Long? = null) {
    if (gen == generation) written(video, bytes, config, keyframe, mediaPtsUs)
  }
  @Synchronized fun generation(): Long = gen
  /** Retire the current transport generation immediately so queued callbacks and writes are stale. */
  @Synchronized fun retire(): Long {
    gen += 1L
    currentEvent = Event.DISCONNECTED
    currentEventMs = clockMs()
    cachedReadiness = null
    return gen
  }
  @Synchronized fun stageIfCurrent(generation: Long, stage: Stage) {
    if (gen != generation || currentStage == stage) return
    currentStage = stage
    currentStageMs = clockMs()
    cachedReadiness = null
  }
  @Synchronized fun currentStage(): Stage = currentStage
  /** Cheap current-generation state without scanning rate-history rings. */
  @Synchronized fun readinessSnapshot(): Snapshot = buildReadiness()
  @Synchronized fun isCurrent(generation: Long): Boolean = gen == generation
  /** Current accepted publication and socket-write evidence; not receiver or decode proof. */
  @Synchronized fun hasPublishedAvcConfigAndKeyframe(): Boolean =
    currentEvent == Event.PUBLISH_ACCEPTED && failureEvent == null && avcConfig && keyframe
  @Synchronized fun reset() {
    epoch = clockMs(); head = 0; count = 0
    gen += 1L
    currentEvent = Event.CONNECTING
    currentEventMs = epoch
    currentStage = Stage.IDLE
    currentStageMs = epoch
    videoPackets = 0L; audioPackets = 0L; videoBytes = 0L; audioBytes = 0L
    lastVideoMs = -1L; lastAudioMs = -1L
    avcConfig = false; keyframe = false
    failureEvent = null; failureMs = -1L
    lastVideoMediaPtsUs = -1L; lastVideoMediaMs = -1L
    lastAudioMediaPtsUs = -1L; lastAudioMediaMs = -1L
    cachedReadiness = null
  }
  @Synchronized fun event(event: Event) {
    val now = clockMs()
    val failure = event == Event.SERVER_REJECTED || event == Event.SERVER_UNPUBLISHED ||
      event == Event.SERVER_CLOSED || event == Event.READ_FAILED || event == Event.WRITE_FAILED
    currentEvent = event
    currentEventMs = now
    if (failure) {
      failureEvent = event
      failureMs = now
    }
    cachedReadiness = null
  }
  /** Invoke only AFTER successful socket write, never on dequeue/queue admission. */
  @Synchronized fun written(video: Boolean, bytes: Long, config: Boolean = false, keyframe: Boolean = false,
    mediaPtsUs: Long? = null) {
    if (bytes <= 0) return
    val now = clockMs()
    val validPts = if (!config && mediaPtsUs != null && mediaPtsUs >= 0L) mediaPtsUs else -1L
    times[head] = now; sizes[head] = bytes; kinds[head] = video
    head = (head + 1) % times.size; count = minOf(count + 1, times.size)
    if (video) {
      videoPackets += 1L
      videoBytes += bytes
      lastVideoMs = now
      if (config) avcConfig = true
      if (keyframe) this.keyframe = true
      if (validPts >= 0L) {
        lastVideoMediaPtsUs = validPts
        lastVideoMediaMs = now
      }
    } else {
      audioPackets += 1L
      audioBytes += bytes
      lastAudioMs = now
      if (validPts >= 0L) {
        lastAudioMediaPtsUs = validPts
        lastAudioMediaMs = now
      }
    }
    if (currentStage == Stage.PUBLISH_ACCEPTED || currentStage == Stage.MEDIA_WRITE) {
      currentStage = Stage.MEDIA_WRITE
      currentStageMs = now
    }
    cachedReadiness = null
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
    return buildReadiness().copy(video5 = video5.rate(span5, truncated5), video30 = video30.rate(span30, truncated30),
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
