package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats
import org.junit.Assert.*
import org.junit.Test

class DeliveryHealthTest {
  private val live = OutputAggregate.OutputStatus("YouTube", OutputAggregate.OutputState.LIVE)
  @Test fun terminalEventsNeverRemainLive() {
    val stats = DeliveryStats { 1000L }; stats.reset()
    for (event in listOf(DeliveryStats.Event.SERVER_REJECTED, DeliveryStats.Event.SERVER_CLOSED,
        DeliveryStats.Event.READ_FAILED, DeliveryStats.Event.WRITE_FAILED, DeliveryStats.Event.SERVER_UNPUBLISHED)) {
      stats.event(event)
      assertEquals(OutputAggregate.OutputState.FAILED, DeliveryHealth.present(live, stats.snapshot(), 1000L).state)
    }
  }
  @Test fun latePublishCallbackCannotEraseFailureInTheSameTransportGeneration() {
    var now = 1_000L
    val stats = DeliveryStats { now }; stats.reset()
    stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED); stats.written(true, 1000)
    stats.event(DeliveryStats.Event.WRITE_FAILED)
    now += 1; stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED) // delayed callback from failed transport
    val result = DeliveryHealth.present(live, stats.snapshot(), now)
    assertEquals(OutputAggregate.OutputState.FAILED, result.state)
    assertEquals("WRITE_FAILED", result.detail)
    assertTrue(OutputAggregate.combine(result, live.copy(label = "Other")).live)
    // A fresh transport generation may independently become live.
    stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED); stats.written(true, 1000)
    assertEquals(OutputAggregate.OutputState.LIVE, DeliveryHealth.present(live, stats.snapshot(), now).state)
  }
  @Test fun audioCannotMaskStaleVideoAndResumptionClearsDegraded() {
    var now = 1000L; val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
    stats.written(true, 1000)
    now = 15000L; stats.written(false, 1000)
    val degraded = DeliveryHealth.present(live, stats.snapshot(), now)
    assertEquals(OutputAggregate.OutputState.DEGRADED, degraded.state)
    assertTrue(degraded.detail.contains("audio continues"))
    assertFalse(OutputAggregate.combine(degraded, null).live)
    assertTrue(OutputAggregate.combine(degraded, null).alive)
    stats.written(true, 1000)
    assertEquals(OutputAggregate.OutputState.LIVE, DeliveryHealth.present(live, stats.snapshot(), now).state)
  }
  @Test fun oneFailedDestinationDoesNotStopHealthySiblingOrOverrideRetry() {
    val stats = DeliveryStats { 1000L }; stats.reset(); stats.event(DeliveryStats.Event.READ_FAILED)
    val failed = DeliveryHealth.present(live, stats.snapshot(), 1000)
    assertTrue(OutputAggregate.combine(failed, live.copy(label = "Other")).live)
    assertFalse(OutputAggregate.sessionExhausted(failed, live.copy(label = "Other")))
    val retry = live.copy(state = OutputAggregate.OutputState.RECONNECTING)
    assertEquals(retry, DeliveryHealth.present(retry, stats.snapshot(), 1000))
  }
  @Test fun sustainedLowBitrateIsDegradedButNeverAServerDisconnect() {
    var now = 1000L; val stats = DeliveryStats { now }; stats.reset(); stats.event(DeliveryStats.Event.PUBLISH_ACCEPTED)
    for (i in 1..40) { now += 1000; stats.written(true, 100) }
    val result = DeliveryHealth.present(live, stats.snapshot(), now)
    assertEquals(OutputAggregate.OutputState.DEGRADED, result.state)
    assertEquals(DeliveryStats.Event.PUBLISH_ACCEPTED, stats.snapshot().event)
    assertTrue(OutputAggregate.combine(result, null).alive)
  }
  @Test fun missingTelemetryDoesNotInventFailure() {
    assertEquals(live, DeliveryHealth.present(live, null, 100000))
  }
}
