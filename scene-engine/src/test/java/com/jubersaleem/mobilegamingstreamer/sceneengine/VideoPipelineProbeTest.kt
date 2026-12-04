package com.jubersaleem.mobilegamingstreamer.sceneengine

import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class VideoPipelineProbeTest {
    @After fun disable() { VideoPipelineProbe.configure(false) }

    @Test fun stalledStageRetainsLastProgressRatherThanBecomingUnmeasured() {
        VideoPipelineProbe.configure(true)
        VideoPipelineProbe.record(VideoPipelineProbe.Stage.CAPTURE_PUBLISH)
        val first = VideoPipelineProbe.snapshot().single()
        val stopped = VideoPipelineProbe.snapshot(first.lastEventNs + 10_000_000_000).single()
        assertEquals(0, stopped.events)
        assertEquals(0.0, stopped.fps, 0.0)
        assertEquals(10000L, stopped.silentMs)
        assertEquals(first.lastEventNs, stopped.lastEventNs)
        assertEquals(1L, stopped.totalEvents)
        assertTrue(VideoPipelineProbe.snapshot().none { it.stage == VideoPipelineProbe.Stage.ENCODER_INPUT })
    }

    @Test fun bothWindowsMeasureActualBoundaryRatesIndependently() {
        VideoPipelineProbe.configure(true)
        val epoch = System.nanoTime()
        for (frame in 1..1800) {
            val at = epoch + frame * 16_666_667L
            VideoPipelineProbe.record(VideoPipelineProbe.Stage.CAPTURE_ARRIVAL, atNs = at)
            if (frame % 2 == 0) VideoPipelineProbe.record(VideoPipelineProbe.Stage.SCENE_SOURCE, atNs = at)
        }
        val now = epoch + 30_000_001_000L
        for (window in listOf(5, 30)) {
            val samples = VideoPipelineProbe.snapshot(now, window)
            assertEquals(60.0, samples.single { it.stage == VideoPipelineProbe.Stage.CAPTURE_ARRIVAL }.fps, 0.3)
            assertEquals(30.0, samples.single { it.stage == VideoPipelineProbe.Stage.SCENE_SOURCE }.fps, 0.3)
            assertTrue(samples.all { it.intervalJitterMs!! < 0.01 })
        }
    }

    @Test fun disabledProbeRetainsNoFrameSamples() {
        VideoPipelineProbe.configure(false)
        repeat(2000) { VideoPipelineProbe.record(VideoPipelineProbe.Stage.CAPTURE_COPY) }
        assertEquals(0L, VideoPipelineProbe.start())
        assertTrue(VideoPipelineProbe.snapshot().isEmpty())
    }

    @Test fun stageAndOutputSamplesDoNotMerge() {
        VideoPipelineProbe.configure(true)
        repeat(3) { VideoPipelineProbe.record(VideoPipelineProbe.Stage.SCENE_DRAW, lane = 1) }
        repeat(5) { VideoPipelineProbe.record(VideoPipelineProbe.Stage.ENCODED_VIDEO, lane = 1) }
        repeat(7) { VideoPipelineProbe.record(VideoPipelineProbe.Stage.SCENE_DRAW, lane = 2) }
        val records = VideoPipelineProbe.snapshot()
        assertEquals(3, records.size)
        assertEquals(3, records.single { it.stage == VideoPipelineProbe.Stage.SCENE_DRAW && it.lane == 1 }.events)
        assertEquals(7, records.single { it.stage == VideoPipelineProbe.Stage.SCENE_DRAW && it.lane == 2 }.events)
        assertEquals(5, records.single { it.stage == VideoPipelineProbe.Stage.ENCODED_VIDEO }.events)
    }

    @Test fun ringsAreBoundedAndReportTruncationInsteadOfHidingIt() {
        VideoPipelineProbe.configure(true)
        repeat(10000) { VideoPipelineProbe.record(VideoPipelineProbe.Stage.ENCODED_VIDEO, ptsNs = it * 16_666_667L) }
        val sample = VideoPipelineProbe.snapshot().single()
        assertEquals(4096, sample.events)
        assertTrue(sample.truncated)
        assertEquals(0L, sample.nonIncreasingPtsTotal)
    }

    @Test fun backwardsPtsIsReportedWithoutInventingAgeOrQueue() {
        VideoPipelineProbe.configure(true)
        VideoPipelineProbe.record(VideoPipelineProbe.Stage.ENCODED_VIDEO, ptsNs = 100)
        VideoPipelineProbe.record(VideoPipelineProbe.Stage.ENCODED_VIDEO, ptsNs = 50)
        val sample = VideoPipelineProbe.snapshot().single()
        assertEquals(1L, sample.nonIncreasingPtsTotal)
        assertNull(sample.ageP95Ms)
        assertNull(sample.queueMax)
        assertNull(sample.avgMs)
    }

    @Test fun boundedDurationsHaveSeparateAgeAndQueueFields() {
        VideoPipelineProbe.configure(true)
        repeat(10) {
            VideoPipelineProbe.record(VideoPipelineProbe.Stage.SCENE_DRAW,
                startedNs = System.nanoTime() - 2_000_000L, ageNs = 12_000_000L,
                queue = it, allocationBytes = 4096)
        }
        val sample = VideoPipelineProbe.snapshot().single()
        assertTrue(sample.avgMs!! >= 2.0)
        assertTrue(sample.p50Ms!! >= 2.0)
        assertTrue(sample.p99Ms!! >= sample.p95Ms!!)
        assertTrue(sample.p95Ms!! >= sample.p50Ms!!)
        assertEquals(12.0, sample.ageP95Ms!!, 0.0)
        assertEquals(9, sample.queueMax)
        assertEquals(40960L, sample.allocationBytes)
    }

    @Test fun resettingSamplesDoesNotEraseLiveResourceOwnership() {
        VideoPipelineProbe.resource(VideoPipelineProbe.Resource.CAPTURE_PRODUCER, 1)
        try {
            val before = VideoPipelineProbe.resourceCounts().getValue(VideoPipelineProbe.Resource.CAPTURE_PRODUCER)
            VideoPipelineProbe.configure(true)
            VideoPipelineProbe.configure(false)
            assertEquals(before, VideoPipelineProbe.resourceCounts().getValue(VideoPipelineProbe.Resource.CAPTURE_PRODUCER))
        } finally { VideoPipelineProbe.resource(VideoPipelineProbe.Resource.CAPTURE_PRODUCER, -1) }
    }
}
