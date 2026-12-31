package com.pedro.rtmp.rtmp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DeliveryStatsTest {
  @Test fun eofNotifiesFailureButTimeoutAndIntentionalCancellationDoNot() {
    val stats = DeliveryStats { 1L }; stats.reset(); var notified = 0
    assertTrue(reportReadFailure(java.io.EOFException(), false, true, stats) { notified++ })
    assertEquals(1, notified)
    assertEquals(DeliveryStats.Event.READ_FAILED, stats.snapshot().event)
    assertFalse(reportReadFailure(java.net.SocketTimeoutException(), true, true, stats) { notified++ })
    assertFalse(reportReadFailure(java.util.concurrent.CancellationException(), false, true, stats) { notified++ })
    assertEquals(1, notified)
  }
  @Test fun connectionStagesAreGenerationFencedAndMediaWriteRequiresPublishAcceptance() {
    var now = 10L
    val stats = DeliveryStats { now }
    stats.reset()
    val oldGeneration = stats.generation()
    stats.stageIfCurrent(oldGeneration, DeliveryStats.Stage.ENDPOINT_VALIDATED)
    stats.stageIfCurrent(oldGeneration, DeliveryStats.Stage.PUBLISH_REQUEST_SENT)
    successfulPacketWrite(stats, true) { 100L }
    assertEquals(DeliveryStats.Stage.PUBLISH_REQUEST_SENT, stats.readinessSnapshot().stage)

    now = 20L
    stats.stageIfCurrent(oldGeneration, DeliveryStats.Stage.PUBLISH_ACCEPTED)
    successfulPacketWrite(stats, true) { 100L }
    assertEquals(DeliveryStats.Stage.MEDIA_WRITE, stats.readinessSnapshot().stage)
    assertEquals(20L, stats.readinessSnapshot().stageMs)

    stats.reset()
    stats.stageIfCurrent(oldGeneration, DeliveryStats.Stage.TLS_VERIFIED)
    assertEquals(DeliveryStats.Stage.IDLE, stats.readinessSnapshot().stage)
  }

  @Test fun queuedOldServerEventCannotPromoteANewConnection() {
    val stats = DeliveryStats { 1L }; stats.reset(); val old = stats.generation()
    var live = false
    val queued = { if (stats.isCurrent(old)) live = true }
    stats.reset(); queued()
    assertFalse(live)
    assertTrue(stats.isCurrent(stats.generation()))
  }
  @Test fun retiredSenderCannotWriteOrConfirmTheNewGeneration() {
    val stats = DeliveryStats { 1L }; stats.reset(); val old = stats.generation()
    stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
    var writes = 0
    try {
      successfulPacketWrite(stats, true, config = true, generation = old) { writes++; 100L }
      fail("stale sender must stop before writing")
    } catch (_: java.util.concurrent.CancellationException) { }
    assertEquals(0, writes)
    assertFalse(stats.snapshot().avcConfig)
    assertFalse(stats.hasPublishedAvcConfigAndKeyframe())
  }
  @Test fun retiredReadErrorCannotFailTheNewConnection() {
    val stats = DeliveryStats { 1L }; stats.reset(); val old = stats.generation()
    stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
    var notifications = 0
    assertFalse(reportReadFailure(java.io.EOFException(), false, true, stats, old) { notifications++ })
    assertEquals(0, notifications)
    assertNull(stats.snapshot().failure)
    assertEquals(DeliveryStats.Event.PUBLISH_ACCEPTED, stats.snapshot().event)
  }
  @Test fun oldInflightWriteCannotContaminateNewConnectionCounters() {
    val stats = DeliveryStats { 1L }; stats.reset()
    successfulPacketWrite(stats, true) { stats.reset(); 1000L }
    assertEquals(0L, stats.snapshot().videoPackets)
    assertNull(stats.snapshot().failure)
  }
  @Test fun orderedRingScanPreservesRatesAndVarianceAcrossWrap() {
    var now = 1L
    val stats = DeliveryStats { now }; stats.reset()
    for (i in 1..20000) { now += 10; stats.written(i % 2 == 0, 100) }
    val result = stats.snapshot()
    assertEquals(50.0, result.video5.fps, 0.1)
    assertEquals(50.0, result.video30.fps, 0.1)
    assertEquals(20.0, result.video30.intervalMeanMs!!, 0.0)
    assertEquals(0.0, result.video30.intervalJitterMs!!, 0.0)
    assertEquals(40000.0, result.video30.bitrateBps, 10.0)
    assertFalse(result.video30.truncated)
    now += 31_000
    assertEquals(0, stats.snapshot().video30.packets)
    assertNull(stats.snapshot().video30.intervalJitterMs)
  }
  @Test fun mixedMediaWindowsMatchIndependentReferenceAcrossRingWrap() {
    data class Sample(val at: Long, val bytes: Long, val video: Boolean)
    for (slow in listOf(false, true)) {
      var now = 100L
      val stats = DeliveryStats { now }; stats.reset()
      val samples = mutableListOf<Sample>()
      for (i in 0 until 9000) {
        now += if (slow) 2L + i % 7 else 1L
        val video = i % 3 == 0
        val bytes = 50L + i % 300
        stats.written(video, bytes)
        samples += Sample(now, bytes, video)
      }
      val retained = samples.takeLast(8192)
      val oldest = retained.first().at
      val result = stats.snapshot()
      fun check(actual: DeliveryStats.Rate, video: Boolean, window: Long) {
        val entries = retained.asReversed().takeWhile { now - it.at < window }.filter { it.video == video }
        val span = (now - maxOf(100L, now - window, oldest)).coerceAtLeast(1) / 1000.0
        assertEquals(entries.size, actual.packets)
        assertEquals(entries.size / span, actual.fps, 0.00001)
        assertEquals(entries.sumOf { it.bytes } * 8 / span, actual.bitrateBps, 0.00001)
        assertEquals(now - oldest < window, actual.truncated)
        if (entries.size < 2) assertNull(actual.intervalMeanMs) else {
          val intervals = entries.zipWithNext { a, b -> (a.at - b.at).toDouble() }
          val mean = intervals.average()
          val jitter = kotlin.math.sqrt(intervals.map { (it - mean) * (it - mean) }.average())
          assertEquals(mean, actual.intervalMeanMs!!, 0.00001)
          assertEquals(jitter, actual.intervalJitterMs!!, 0.00001)
        }
      }
      check(result.video5, true, 5_000); check(result.video30, true, 30_000)
      check(result.audio5, false, 5_000); check(result.audio30, false, 30_000)
    }
  }
  @Test fun localVideoReadinessRequiresAcceptedPublishConfigAndWrittenKeyframe() {
    val stats = DeliveryStats { 42L }; stats.reset()
    successfulPacketWrite(stats, false) { 100L }
    assertFalse(stats.hasPublishedAvcConfigAndKeyframe())
    stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
    successfulPacketWrite(stats, true, config = true) { 50L }
    assertFalse(stats.hasPublishedAvcConfigAndKeyframe())
    try { successfulPacketWrite(stats, true, keyframe = true) { throw java.io.EOFException() }; fail("must throw") }
    catch (_: java.io.EOFException) { }
    assertFalse(stats.hasPublishedAvcConfigAndKeyframe())
    stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
    successfulPacketWrite(stats, true, config = true) { 50L }
    successfulPacketWrite(stats, true, keyframe = true) { 200L }
    assertTrue(stats.hasPublishedAvcConfigAndKeyframe())
    stats.event(DeliveryStats.Event.SERVER_REJECTED)
    assertFalse(stats.hasPublishedAvcConfigAndKeyframe())
    stats.reset(); assertFalse(stats.hasPublishedAvcConfigAndKeyframe())
  }
  @Test fun failureCodesAreTerminalButWarningsAreNot() {
    for (code in listOf("NetStream.Publish.BadName", "NetStream.Publish.Failed", "NetConnection.Connect.Closed", "NetStream.Unpublish.Success"))
      assertNotNull(PublishStatus.failure(code))
    assertNull(PublishStatus.failure("YouTube insufficient video"))
    assertNull(PublishStatus.failure("NetStream.Publish.Start"))
    assertNull(PublishStatus.failure("NetStream.Data.Start"))
  }
  @Test fun unsuccessfulVideoWriteDoesNotCountEvenWhileAudioProgresses() {
    var now = 1L
    val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
    successfulPacketWrite(stats, false) { 128L }
    now = 500L
    try { successfulPacketWrite(stats, true) { throw java.io.EOFException() }; fail("must throw") }
    catch (_: java.io.EOFException) { }
    successfulPacketWrite(stats, false) { 128L }
    val snap = stats.snapshot()
    assertEquals(0L, snap.videoPackets); assertEquals(2L, snap.audioPackets)
    assertEquals(DeliveryStats.Event.WRITE_FAILED, snap.failure)
    assertNull(snap.lastVideoMs); assertEquals(500L, snap.lastAudioMs)
  }
  @Test fun successfulWritesMeasureBothWindowsAndConfigRatherThanDequeue() {
    var now = 1L; val stats = DeliveryStats { now }; stats.reset()
    for (frame in 1..1800) {
      now = 1 + frame * 1000L / 60
      successfulPacketWrite(stats, true, config = frame == 1, keyframe = frame == 2) { 1000L }
    }
    now = 30002L
    val snap = stats.snapshot()
    assertEquals(60.0, snap.video5.fps, 0.3); assertEquals(60.0, snap.video30.fps, 0.3)
    assertEquals(480000.0, snap.video30.bitrateBps, 1000.0)
    assertTrue(snap.avcConfig); assertTrue(snap.keyframe)
    stats.reset(); assertEquals(0L, stats.snapshot().videoPackets); assertFalse(stats.snapshot().avcConfig)
  }
  @Test fun teardownRetainsActualFailureUntilNewConnection() {
    val stats = DeliveryStats { 42L }; stats.reset()
    stats.event(DeliveryStats.Event.READ_FAILED); stats.event(DeliveryStats.Event.DISCONNECTED)
    assertEquals(DeliveryStats.Event.READ_FAILED, stats.snapshot().failure)
    stats.reset(); assertNull(stats.snapshot().failure)
  }
}
