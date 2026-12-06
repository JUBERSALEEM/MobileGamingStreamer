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
    @Test fun unavailableOwnerNeverReads() {
        var calls = 0
        val value = TransportSnapshotFence.capture<Long, String>(owner = { null },
            read = { calls++; "old" }, current = { _, _, _ -> true })
        assertNull(value); assertEquals(0, calls)
    }
}
