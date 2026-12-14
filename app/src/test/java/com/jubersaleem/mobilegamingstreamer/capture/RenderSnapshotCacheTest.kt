package com.jubersaleem.mobilegamingstreamer.capture

import org.junit.Assert.*
import org.junit.Test

class RenderSnapshotCacheTest {
    @Test fun reusesStableSnapshotAndRebuildsOnLifecycleOrTopologyChanges() {
        val cache = RenderSnapshotCache<PipelineSet, String>()
        var state = PipelineSet(listOf(PipelineLifecycle("a"), PipelineLifecycle("b"))).startAll()
        val members = mutableListOf("a", "b")
        var builds = 0
        fun snapshot(version: Long): List<String> = cache.get(state, version) {
            builds++
            members.filter { state.byId(it)?.state?.let { phase ->
                phase.isActive && phase != PipelineState.RECONNECTING
            } == true }
        }
        val first = snapshot(1)
        repeat(100) { assertTrue(first === snapshot(1)) }
        assertEquals(1, builds)
        state = state.onConnected("a").onMediaSent("a").beginReconnect("a", FailureReason.TRANSPORT_FAILED)
        assertEquals(listOf("b"), snapshot(1))
        assertEquals(2, builds)
        state = state.onConnected("a")
        assertEquals(listOf("a", "b"), snapshot(1))
        members.remove("b")
        assertEquals(listOf("a"), snapshot(2))
        assertEquals(4, builds)
        state = state.fail("a", FailureReason.INTERNAL)
        assertTrue(snapshot(2).isEmpty())
    }

    @Test fun equalButNewLifecycleIdentityStillInvalidates() {
        val cache = RenderSnapshotCache<PipelineSet, String>()
        val old = PipelineSet(listOf(PipelineLifecycle("a")))
        val newer = old.copy()
        var builds = 0
        cache.get(old, 1) { builds++; listOf("old") }
        assertEquals(listOf("new"), cache.get(newer, 1) { builds++; listOf("new") })
        assertEquals(2, builds)
    }
    @Test fun sharedOwnerRemainsActiveForLiveFollowerAndRearmsAfterReconnect() {
        val cache = RenderSnapshotCache<PipelineSet, String>()
        var state = PipelineSet(listOf(
            PipelineLifecycle("owner", PipelineState.FAILED),
            PipelineLifecycle("follower", PipelineState.LIVE),
            PipelineLifecycle("independent", PipelineState.LIVE)))
        val groups = mapOf("owner" to listOf("owner", "follower"), "independent" to listOf("independent"))
        val pipelines = listOf("owner", "independent")
        fun snapshot(): List<String> = cache.get(state, 1L) {
            pipelines.filter { id -> groups.getValue(id).any { member ->
                state.byId(member)?.state?.let { it.isActive && it != PipelineState.RECONNECTING } == true
            } }
        }
        assertEquals(listOf("owner", "independent"), snapshot())
        state = state.beginReconnect("follower", FailureReason.TRANSPORT_FAILED)
        assertEquals(listOf("independent"), snapshot())
        state = state.onConnected("follower")
        assertEquals(listOf("owner", "independent"), snapshot())
    }
    @Test fun retirementScanRunsOncePerLifecycleOrTopologyChange() {
        val gate = RenderChangeGate<PipelineSet>()
        val start = PipelineSet(listOf(PipelineLifecycle("a"))).startAll()
        assertTrue(gate.take(start, 0))
        repeat(100) { assertFalse(gate.take(start, 0)) }
        assertTrue(gate.take(start, 1)) // new pipeline even if lifecycle is unchanged
        assertFalse(gate.take(start, 1))
        val terminal = start.fail("a", FailureReason.INTERNAL)
        assertTrue(gate.take(terminal, 1))
        assertFalse(gate.take(terminal, 1))
        assertTrue(gate.take(terminal.copy(), 1))
    }
}
