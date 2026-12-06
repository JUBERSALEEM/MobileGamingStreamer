package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.capture.AsiControlFeed
import com.jubersaleem.mobilegamingstreamer.capture.AsiCoordinator
import java.lang.management.ManagementFactory

/** Synthetic JVM formatter cost, not Android CPU, battery or frame-time measurement. */
fun main() {
    val plan = AsiCoordinator.Plan(atMs = 1000, sessionId = 1, state = AsiCoordinator.State.CAUTION)
    val snapshot = AsiControlFeed.Snapshot(plan)
    val bean = ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean
    if (bean?.isThreadAllocatedMemorySupported == true) bean.isThreadAllocatedMemoryEnabled = true
    val thread = Thread.currentThread().id
    fun run(opportunities: Int, guarded: Boolean): Triple<Int, Long, Long?> {
        var count = 0
        var checksum = 0
        val beforeAlloc = bean?.takeIf { it.isThreadAllocatedMemoryEnabled }?.getThreadAllocatedBytes(thread)
        val start = System.nanoTime()
        repeat(opportunities) { i ->
            // Fixed synthetic schedule: one visible tick in ten.
            if (!guarded || OverlayRefreshPolicy.shouldRefresh(true, i % 10 == 0)) {
                checksum += FloatingAsiModel.render(snapshot, 1001, true, true, 1).detail.length
                count++
            }
        }
        val elapsed = System.nanoTime() - start
        val allocated = beforeAlloc?.let { bean!!.getThreadAllocatedBytes(thread) - it }
        check(checksum > 0)
        return Triple(count, elapsed, allocated)
    }
    repeat(4) { run(10_000, false); run(10_000, true) }
    val baseline = run(50_000, false)
    val guarded = run(50_000, true)
    println("Synthetic 50,000 ticker opportunities; 10% visible; same fresh coordinator snapshot")
    println("baseline format_calls=${baseline.first} wall_ms=${baseline.second / 1_000_000} thread_alloc_bytes=${baseline.third ?: "unavailable"}")
    println("visibility-gated format_calls=${guarded.first} wall_ms=${guarded.second / 1_000_000} thread_alloc_bytes=${guarded.third ?: "unavailable"}")
    println("JVM formatter microbenchmark only; not Android scheduling, receiver, thermal or battery evidence.")
}
