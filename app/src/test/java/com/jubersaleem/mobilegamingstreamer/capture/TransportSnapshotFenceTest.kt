package com.jubersaleem.mobilegamingstreamer.capture

import com.pedro.rtmp.rtmp.DeliveryStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TransportSnapshotFenceTest {
    @Test fun replacedOwnerAndResetSameClientCannotPublishOldSnapshot() {
        var ownerGeneration = 1L
        var owner = DeliveryStats { 1_000L }.also { it.reset(); it.event(DeliveryStats.Event.PUBLISH_ACCEPTED) }
        fun capture(change: (DeliveryStats) -> Unit): DeliveryStats.Snapshot? = TransportSnapshotFence.capture(
            owner = { ownerGeneration to owner },
            read = { client -> client.snapshot().also { change(client) } },
            current = { generation, client, snapshot ->
                generation == ownerGeneration && client === owner && client.isCurrent(snapshot.generation)
            })
        assertEquals(DeliveryStats.Event.PUBLISH_ACCEPTED, capture {}!!.event)
        assertNull(capture { ownerGeneration++; owner = DeliveryStats { 1_000L }.also { it.reset() } })
        assertNull(capture { it.reset() })
        assertEquals(DeliveryStats.Event.CONNECTING, capture {}!!.event)
    }
    @Test fun correlatedObservationNeverCombinesReplacementWithOldSnapshot() {
        var ownerGeneration = 1L
        var owner = DeliveryStats { 1_000L }.also { it.reset(); it.event(DeliveryStats.Event.PUBLISH_ACCEPTED) }
        fun capture(change: (DeliveryStats) -> Unit): Pair<DeliveryStats.Snapshot, String?>? =
            TransportSnapshotFence.captureCorrelated(
                owner = { ownerGeneration to owner },
                read = { it.snapshot() },
                correlate = { _, snapshot -> change(owner); "matched-${snapshot.generation}" },
                current = { generation, client, snapshot ->
                    val latest = client.readinessSnapshot()
                    when {
                        generation != ownerGeneration || client !== owner || latest.generation != snapshot.generation ||
                            latest.event != snapshot.event || latest.failure != snapshot.failure -> TransportSnapshotFence.CorrelationCheck.INVALID
                        latest.lastVideoMediaPtsUs != snapshot.lastVideoMediaPtsUs ||
                            latest.lastVideoMediaMs != snapshot.lastVideoMediaMs -> TransportSnapshotFence.CorrelationCheck.MEDIA_CHANGED
                        else -> TransportSnapshotFence.CorrelationCheck.CURRENT
                    }
                })
        assertEquals("matched-1", capture {}!!.second)
        val advanced = capture { it.written(true, 1, mediaPtsUs = 42) }
        assertNull(advanced!!.second)
        assertNull(advanced.first.lastVideoMediaPtsUs)
        assertNull(capture { it.event(DeliveryStats.Event.WRITE_FAILED) })
        owner = DeliveryStats { 1_000L }.also { it.reset(); it.event(DeliveryStats.Event.PUBLISH_ACCEPTED) }
        assertNull(capture { it.reset() })
        assertNull(capture { ownerGeneration++; owner = DeliveryStats { 1_000L }.also { it.reset() } })
    }
    @Test fun unavailableOwnerNeverReads() {
        var calls = 0
        val value = TransportSnapshotFence.capture<Long, String>(owner = { null },
            read = { calls++; "old" }, current = { _, _, _ -> true })
        assertNull(value); assertEquals(0, calls)
    }
}
