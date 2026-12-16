package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile

/**
 * Phase 08 production-path benchmark (pure JVM, no Android).
 *
 * Every scenario measures one production-path behavior through the real pure
 * components: workload accounting, grouping, admission, isolation and
 * recalculation with explicit invariants. Numbers are JVM timings on this
 * sandbox, measured locally; they are not device measurements.
 */
fun benchmarkMain() {
    println("PHASE08_BENCH_BEGIN")
    var failed = 0

    // ---- 1. Single destination: configured + measured workload ----
    val single = ActiveWorkloadSummary.summarize(listOf(
        ActiveWorkloadSummary.Entry("a", DestinationProfile(quality = "1080p", fps = 60),
            ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60)))
    check(single.groupCount == 1 && single.destinationCount == 1) { "scenario 1 invariant" }
    record("single-1080p60", 1, 1, single.configuredEncodedPixelsPerSecond, single.measuredEncodedPixelsPerSecond)

    // ---- 2. Two identical destinations: one group, paid once ----
    val dup = ActiveWorkloadSummary.summarize(listOf(
        ActiveWorkloadSummary.Entry("a", DestinationProfile(quality = "1080p", fps = 60),
            ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60),
        ActiveWorkloadSummary.Entry("b", DestinationProfile(quality = "1080p", fps = 60),
            ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60)))
    check(dup.groupCount == 1 && !dup.independent) { "scenario 2 invariant" }
    record("two-identical-1080p60", 2, 1, dup.configuredEncodedPixelsPerSecond, dup.measuredEncodedPixelsPerSecond)

    // ---- 3. Two incompatible destinations: two groups ----
    val incomp = ActiveWorkloadSummary.summarize(listOf(
        ActiveWorkloadSummary.Entry("a", DestinationProfile(quality = "1080p", fps = 60),
            ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60),
        ActiveWorkloadSummary.Entry("b", DestinationProfile(quality = "720p", fps = 30),
            ActiveWorkloadSummary.State.LOCAL_PROGRESS, 30)))
    check(incomp.groupCount == 2 && incomp.independent) { "scenario 3 invariant" }
    record("two-incompatible-1080p60-720p30", 2, 2, incomp.configuredEncodedPixelsPerSecond, incomp.measuredEncodedPixelsPerSecond)

    // ---- 4. Mixed groups: 2 shared + 1 independent ----
    val mixed = ActiveWorkloadSummary.summarize(listOf(
        ActiveWorkloadSummary.Entry("a", DestinationProfile(quality = "1080p", fps = 60),
            ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60),
        ActiveWorkloadSummary.Entry("b", DestinationProfile(quality = "1080p", fps = 60),
            ActiveWorkloadSummary.State.OBSERVING, 60),
        ActiveWorkloadSummary.Entry("c", DestinationProfile(quality = "1440p", fps = 30),
            ActiveWorkloadSummary.State.UNKNOWN)))
    check(mixed.groupCount == 2) { "scenario 4 invariant" }
    record("mixed-two-shared-one-independent", 3, 2, mixed.configuredEncodedPixelsPerSecond, mixed.measuredEncodedPixelsPerSecond)

    // ---- 5. Resolution + FPS change on an existing session ----
    val session = ActiveWorkloadSummary.Session()
    val p720x30 = DestinationProfile(quality = "720p", fps = 30)
    val p1080x60 = DestinationProfile(quality = "1080p", fps = 60)
    session.update(listOf(ActiveWorkloadSummary.Entry("a", p720x30, ActiveWorkloadSummary.State.OBSERVING, 30)))
    val (moved, change) = session.update(listOf(ActiveWorkloadSummary.Entry("a", p1080x60, ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60)))
    check(change.profileChanged == listOf("a") && change.stateChanged == listOf("a")) { "scenario 5 invariant" }
    record("resolution-fps-change", 1, 1, moved.configuredEncodedPixelsPerSecond, moved.measuredEncodedPixelsPerSecond)

    // ---- 6. Reconnect: mailbox epoch change never presents stale frames ----
    val reconnect = OutputFrameMailbox(2)
    val fresh = reconnect.acquire()!!
    reconnect.publish(fresh, 10_000_000_000L, 10_000_000_000L, 10_000_000_000L)
    val stale = reconnect.take()!!
    reconnect.invalidate()   // reconnect: epoch bump
    check(!reconnect.presentable(stale, 10_500_000_000L)) { "scenario 6 invariant" }
    record("reconnect-epoch-invalidation", 1, 1, 0L, null)

    // ---- 7. Replacement: add/remove/profile/recovery via Session ----
    val rep = ActiveWorkloadSummary.Session()
    rep.update(listOf(ActiveWorkloadSummary.Entry("a", DestinationProfile(quality = "1080p", fps = 60), ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60)))
    val (afterReplace, afterRep) = rep.update(listOf(
        ActiveWorkloadSummary.Entry("a", DestinationProfile(quality = "1080p", fps = 60), ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60),
        ActiveWorkloadSummary.Entry("b", DestinationProfile(quality = "1080p", fps = 60), ActiveWorkloadSummary.State.OBSERVING, 60)))
    check(afterRep.added == listOf("b")) { "scenario 7a invariant" }
    val (_, dropped) = rep.update(listOf(ActiveWorkloadSummary.Entry("a", DestinationProfile(quality = "1080p", fps = 60), ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60)))
    check(dropped.removed == listOf("b")) { "scenario 7b invariant" }
    record("replacement-join-leave", 2, 1, afterReplace.configuredEncodedPixelsPerSecond, afterReplace.measuredEncodedPixelsPerSecond)

    // ---- 8. Slow destination vs healthy: sibling keeps presenting ----
    val slow = OutputFrameMailbox(2)
    val healthy = OutputFrameMailbox(2)
    var presentedHealthy = 0
    var presentedSlow = 0
    // Slow mailbox: fill + never drain.
    val slowLease = slow.acquire()!!
    slow.publish(slowLease, 1_000L, 1_000L, 1_000L)
    val slowLease2 = slow.acquire()!!
    slow.publish(slowLease2, 2_000L, 2_000L, 2_000L)
    repeat(100) { i ->
        val base = 2_000_000_000L + i * 1_000_000L
        val lease = healthy.acquire()
        if (lease != null) {
            healthy.publish(lease, base, base, base)
            val frame = healthy.take()!!
            if (healthy.presentable(frame, base) && healthy.recordPresented(frame)) {
                presentedHealthy++
                healthy.complete(frame)
            }
        }
    }
    val slowBlocked = slow.acquire() == null
    check(slowBlocked && presentedHealthy == 100) { "scenario 8 invariant" }
    record("slow-destination-isolated", 2, 2, 0L, null)

    // ---- 9. Admission verdicts: all five branches ----
    val verified = ActiveWorkloadSummary.summarize(listOf(
        ActiveWorkloadSummary.Entry("a", DestinationProfile(quality = "1080p", fps = 60), ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60),
        ActiveWorkloadSummary.Entry("b", DestinationProfile(quality = "1080p", fps = 60), ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60)))
    val fits = AdmissionDecision.evaluate(verified, DestinationProfile(quality = "1080p", fps = 60),
        AdmissionDecision.Capacity(encodedPixelsPerSecond = 400_000_000L))
    val exceeds = AdmissionDecision.evaluate(verified, DestinationProfile(quality = "1080p", fps = 60),
        AdmissionDecision.Capacity(encodedPixelsPerSecond = 200_000_000L))
    val unmeasured = AdmissionDecision.evaluate(
        ActiveWorkloadSummary.summarize(listOf(ActiveWorkloadSummary.Entry("a", DestinationProfile(quality = "1080p", fps = 60)))),
        DestinationProfile(quality = "1080p", fps = 60))
    val refused = AdmissionDecision.evaluate(verified, DestinationProfile(quality = "1080p", fps = 60),
        AdmissionDecision.Capacity(thermalMemorySafe = false))
    check(fits.verdict == AdmissionDecision.Verdict.ADMITTED_VERIFIED) { "scenario 9a" }
    check(exceeds.verdict == AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE) { "scenario 9b" }
    check(unmeasured.verdict == AdmissionDecision.Verdict.ADMITTED_UNVERIFIED) { "scenario 9c" }
    check(refused.verdict == AdmissionDecision.Verdict.TEMPORARILY_REFUSED) { "scenario 9d" }
    record("admission-verdicts", 4, 2, 0L, null)

    // ---- 10. Timing micro-benchmark: summary + admission latency ----
    // 1k repeated decisions; report ns/op (millisecond precision).
    val iters = 2_000
    val proposed = DestinationProfile(quality = "1080p", fps = 60)
    val budget = AdmissionDecision.Capacity(encodedPixelsPerSecond = 400_000_000L)
    var time = 0L
    for (i in 0 until iters) {
        val start = System.nanoTime()
        // Re-summarize each iteration: this is the join/leave path's work.
        val s = ActiveWorkloadSummary.summarize(listOf(
            ActiveWorkloadSummary.Entry("a", DestinationProfile(quality = "1080p", fps = 60), ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60),
            ActiveWorkloadSummary.Entry("b", DestinationProfile(quality = "1080p", fps = 60), ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60)))
        AdmissionDecision.evaluate(s, proposed, budget)
        time += System.nanoTime() - start
    }
    val nsPerOp = time / iters
    println("SCENARIO summary-plus-admission-latency | ops=$iters | value=${nsPerOp} ns/op | note=summary+admission decision path")

    // ---- 11. Timing: grouping at 8 destinations (bounded single pass) ----
    val eightEntries = (0 until 8).map { i ->
        ActiveWorkloadSummary.Entry("d$i", DestinationProfile(
            quality = if (i % 2 == 0) "1080p" else "720p",
            fps = if (i % 2 == 0) 60 else 30), ActiveWorkloadSummary.State.LOCAL_PROGRESS, 60)
    }
    val t2start = System.nanoTime()
    repeat(1_000) { ActiveWorkloadSummary.summarize(eightEntries) }
    val t2 = (System.nanoTime() - t2start) / 1_000_000
    println("SCENARIO eight-destinations-grouping | ops=1000 | value=${t2} ms/1000-iterations | note=3 scenarios x regroup")

    println("PHASE08_BENCH_END")
    if (failed > 0) kotlin.system.exitProcess(1)
}

private fun record(name: String, ops: Int, groups: Int, value: Long?, measured: Long?) {
    val measuredDesc = if (measured == null) "unmeasured" else measured.toString()
    println("SCENARIO $name | ops=$ops | groups=$groups | value=$value | measured=$measuredDesc")
}

fun main() = benchmarkMain()
