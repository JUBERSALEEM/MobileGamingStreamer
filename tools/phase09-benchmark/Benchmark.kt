package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Phase 09 production-path benchmark (pure JVM, no Android).
 *
 * Measures the bounded per-op cost of the unified runtime evidence snapshot and the
 * unified Smart Auto arbitration decision, with the same honest labeling as the
 * Phase 08 benchmark: JVM timings on this sandbox, not a device, not codec, not a
 * transport, not emulator.
 */
fun benchmarkMain() {
    println("PHASE09_BENCH_BEGIN")
    val NOW = 10_000L

    fun healthyInput(now: Long) = RuntimePerformanceEvidence.EvidenceInput(
        sessionId = 1L, atMs = now,
        device = RuntimePerformanceEvidence.Device(
            thermalStatus = 0, thermalStatusAtMs = now,
            thermalHeadroom = 0.3f, thermalHeadroomAtMs = now,
            cpuPercent = 10.0, cpuAtMs = now,
            memoryLow = false, memoryAtMs = now,
            availMemoryBytes = 2_000_000_000L, totalMemoryBytes = 4_000_000_000L,
            batteryPercent = 80, powerSaveMode = false),
        streaming = RuntimePerformanceEvidence.Streaming(targetFps = 60, measuredFps = 60, measuredAtMs = now, windowMs = 500L, backpressured = false),
        network = RuntimePerformanceEvidence.Network(throughputKbps = 800_000L, atMs = now, pressure = false),
        audio = RuntimePerformanceEvidence.Audio(AudioEncodedProgress.State.LOCAL_PROGRESS, now),
        preview = RuntimePerformanceEvidence.Preview(limited = false, previewFps = 60, atMs = now),
        multistream = RuntimePerformanceEvidence.Multistream(groupCount = 1, destinationCount = 2, freshHealthyCount = 2,
            unmeasuredCount = 0, reservationHeld = 0, configuredPixelsPerSecond = 124_416_000L,
            hasEvidence = true),
        transaction = RuntimePerformanceEvidence.Transaction(inFlight = false))

    fun criticalInput(now: Long) = healthyInput(now).let { it.copy(
        device = it.device.copy(thermalStatus = 4, thermalStatusAtMs = now)) }

    val cleanEvidence = RuntimePerformanceEvidence(1L, 15_000L)
    val cleanCoordinator = RuntimeAdaptationCoordinator()

    // ---- 1. Evidence snapshot cost (steady-state, healthy input) ----
    var warm = 0
    for (i in 0 until 2_000) warm += cleanEvidence.snapshot(NOW + i * 1_000L, healthyInput(NOW + i * 1_000L)).overallSeverity.ordinal
    check(warm >= 0)
    val N = 2_000
    val t0 = System.nanoTime()
    var checksum = 0
    for (i in 0 until N) {
        val now = NOW + i * 1_000L
        checksum += cleanEvidence.snapshot(now, healthyInput(now)).reasons.size
    }
    val snapshotNs = (System.nanoTime() - t0) / N
    println("evidence-snapshot")
    println("  checksum=$checksum")
    println("  iters=$N per_op_ns=$snapshotNs per_op_us=${snapshotNs / 1000}")

    // ---- 2. Coordinator evaluate cost (steady-state healthy) ----
    val steps = 2_000
    var lastActionDesc = ""
    for (i in 0 until 200) cleanCoordinator.evaluate(NOW + i * 1_000L, cleanEvidence.snapshot(NOW + i * 1_000L, healthyInput(NOW + i * 1_000L)))
    checksum = 0
    val d0 = System.nanoTime()
    for (i in 0 until steps) {
        val now = NOW + 200_000L + i * 1_000L
        val decision = cleanCoordinator.evaluate(now, cleanEvidence.snapshot(now, healthyInput(now)))
        checksum += decision.action.ordinal
        lastActionDesc = decision.reason
    }
    val evalNs = (System.nanoTime() - d0) / steps
    println("coordinator-evaluate")
    println("  checksum=$checksum checksum-lastReason=${lastActionDesc.take(40)}")
    println("  iters=$steps per_op_ns=$evalNs per_op_us=${evalNs / 1000}")

    // ---- 3. Coordinator decision honesty under critical thermal (no oscillation) ----
    val emergencyCoordinator = RuntimeAdaptationCoordinator()
    var emergencyRuns = 0
    var held = 0
    for (i in 0 until 500) {
        val now = NOW + i * 1_000L
        val decision = emergencyCoordinator.evaluate(now, cleanEvidence.snapshot(now, criticalInput(now)))
        if (decision.action == RuntimeAdaptationCoordinator.Action.EMERGENCY) emergencyRuns++
        if (decision.action == RuntimeAdaptationCoordinator.Action.HOLD) held++
    }
    check(emergencyRuns == 500) { "critical thermal must yield EMERGENCY every tick ($emergencyRuns/500)" }
    println("coordinator-critical-thermal-emergency")
    println("  iters=500 emergency=$emergencyRuns hold=$held")

    // ---- 4. Coordinator stale-fence honesty (evidence fenced to a different session) ----
    // Snapshot is built against sessionId=2 while the input carries sessionId=1: the fence
    // demotes the whole snapshot to UNKNOWN and the coordinator holds.
    val fencedCoordinator = RuntimeAdaptationCoordinator()
    val fencedEvidence = RuntimePerformanceEvidence(2L, 15_000L)
    val stale = fencedCoordinator.evaluate(NOW, fencedEvidence.snapshot(NOW, healthyInput(NOW)))
    check(stale.action == RuntimeAdaptationCoordinator.Action.HOLD) { "session fence must hold" }
    check(!stale.restoreEligible) { "session fence must not claim recovery" }
    check(stale.evidence.sessionStale) { "session fence must be observable" }
    println("coordinator-session-fence-hold")
    println("  action=${stale.action} restoreEligible=${stale.restoreEligible} sessionStale=${stale.evidence.sessionStale}")

    println("PHASE09_BENCH_END")
    println("JVM microbenchmark only; not Android scheduling, receiver, thermal, battery or codec evidence.")
}

fun main() = benchmarkMain()
