package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile

/**
 * Phase 08 production-path benchmark (pure JVM, no Android).
 *
 * Every scenario measures one production-path behavior through the real pure
 * components: workload accounting, grouping, admission, isolation, pre-start
 * admission and publication — with explicit invariants. Numbers are JVM timings
 * on this sandbox, measured locally; they are not device measurements.
 */
fun benchmarkMain() {
    println("PHASE08_BENCH_BEGIN")
    var failed = 0
    val NOW = 10_000L

    fun fresh(id: String, p: DestinationProfile, fps: Int,
              state: ActiveWorkloadSummary.State = ActiveWorkloadSummary.State.LOCAL_PROGRESS) =
        ActiveWorkloadSummary.Entry.fresh(id, p, fps, state, 1L, NOW, 500L)

    // ---- 1. Single destination: configured + measured workload ----
    val single = ActiveWorkloadSummary.summarize(listOf(
        fresh("a", DestinationProfile(quality = "1080p", fps = 60), 60)), NOW)
    check(single.groupCount == 1 && single.destinationCount == 1) { "scenario 1 invariant" }
    record("single-1080p60", 1, 1, single.configuredEncodedPixelsPerSecond, single.freshMeasuredEncodedPixelsPerSecond)

    // ---- 2. Two identical destinations: one group, paid once ----
    val dup = ActiveWorkloadSummary.summarize(listOf(
        fresh("a", DestinationProfile(quality = "1080p", fps = 60), 60),
        fresh("b", DestinationProfile(quality = "1080p", fps = 60), 60)), NOW)
    check(dup.groupCount == 1 && !dup.independent) { "scenario 2 invariant" }
    record("two-identical-1080p60", 2, 1, dup.configuredEncodedPixelsPerSecond, dup.freshMeasuredEncodedPixelsPerSecond)

    // ---- 3. Two incompatible destinations: two groups ----
    val incomp = ActiveWorkloadSummary.summarize(listOf(
        fresh("a", DestinationProfile(quality = "1080p", fps = 60), 60),
        fresh("b", DestinationProfile(quality = "720p", fps = 30), 30)), NOW)
    check(incomp.groupCount == 2 && incomp.independent) { "scenario 3 invariant" }
    record("two-incompatible-1080p60-720p30", 2, 2, incomp.configuredEncodedPixelsPerSecond, incomp.freshMeasuredEncodedPixelsPerSecond)

    // ---- 4. Mixed groups: 2 shared + 1 independent ----
    val mixed = ActiveWorkloadSummary.summarize(listOf(
        fresh("a", DestinationProfile(quality = "1080p", fps = 60), 60),
        fresh("b", DestinationProfile(quality = "1080p", fps = 60), 60,
            ActiveWorkloadSummary.State.OBSERVING),
        fresh("c", DestinationProfile(quality = "1440p", fps = 30), 30,
            ActiveWorkloadSummary.State.UNKNOWN)), NOW)
    check(mixed.groupCount == 2) { "scenario 4 invariant" }
    record("mixed-two-shared-one-independent", 3, 2, mixed.configuredEncodedPixelsPerSecond, mixed.freshMeasuredEncodedPixelsPerSecond)

    // ---- 5. Resolution + FPS change on an existing session ----
    val session = ActiveWorkloadSummary.Session()
    val p720x30 = DestinationProfile(quality = "720p", fps = 30)
    val p1080x60 = DestinationProfile(quality = "1080p", fps = 60)
    session.update(listOf(fresh("a", p720x30, 30, ActiveWorkloadSummary.State.OBSERVING)), NOW)
    val (moved, change) = session.update(listOf(
        fresh("a", p1080x60, 60, ActiveWorkloadSummary.State.LOCAL_PROGRESS)), NOW)
    check(change.profileChanged == listOf("a") && change.stateChanged == listOf("a")) { "scenario 5 invariant" }
    record("resolution-fps-change", 1, 1, moved.configuredEncodedPixelsPerSecond, moved.freshMeasuredEncodedPixelsPerSecond)

    // ---- 6. Reconnect: mailbox epoch change never presents stale frames ----
    val reconnect = OutputFrameMailbox(2)
    val fresh_ = reconnect.acquire()!!
    reconnect.publish(fresh_, 10_000_000_000L, 10_000_000_000L, 10_000_000_000L)
    val stale = reconnect.take()!!
    reconnect.invalidate()
    check(!reconnect.presentable(stale, 10_500_000_000L)) { "scenario 6 invariant" }
    record("reconnect-epoch-invalidation", 1, 1, 0L, null)

    // ---- 7. Replacement: add/remove via Session ----
    val rep = ActiveWorkloadSummary.Session()
    rep.update(listOf(fresh("a", p1080x60, 60)), NOW)
    val (afterReplace, afterRep) = rep.update(listOf(
        fresh("a", p1080x60, 60),
        fresh("b", p1080x60, 60, ActiveWorkloadSummary.State.OBSERVING)), NOW)
    check(afterRep.added == listOf("b")) { "scenario 7a invariant" }
    val (_, dropped) = rep.update(listOf(fresh("a", p1080x60, 60)), NOW)
    check(dropped.removed == listOf("b")) { "scenario 7b invariant" }
    record("replacement-join-leave", 2, 1, afterReplace.configuredEncodedPixelsPerSecond, afterReplace.freshMeasuredEncodedPixelsPerSecond)

    // ---- 8. Slow destination vs healthy: sibling keeps presenting ----
    val slow = OutputFrameMailbox(2)
    val healthy = OutputFrameMailbox(2)
    var presentedHealthy = 0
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

    // ---- 9. Admission verdicts: all four branches + unsafe refusal ----
    val verified = ActiveWorkloadSummary.summarize(listOf(
        fresh("a", p1080x60, 60),
        fresh("b", p1080x60, 60)), NOW)
    val fits = AdmissionDecision.evaluate(verified, DestinationProfile(quality = "1080p", fps = 60),
        AdmissionDecision.Capacity(encodedPixelsPerSecond = 400_000_000L,
            safety = AdmissionDecision.SafetyState.SAFE))
    // A new independent 1440p60 group: existing shared 1080p60 group pays 124M px/s;
    // the proposal adds 2560*1440*60 = 221M more — projected 345M exceeds 200M.
    val exceeds = AdmissionDecision.evaluate(verified, DestinationProfile(quality = "1440p", fps = 60),
        AdmissionDecision.Capacity(encodedPixelsPerSecond = 200_000_000L,
            safety = AdmissionDecision.SafetyState.SAFE))
    val unmeasured = AdmissionDecision.evaluate(
        ActiveWorkloadSummary.summarize(listOf(ActiveWorkloadSummary.Entry("a", p1080x60)), NOW),
        DestinationProfile(quality = "1080p", fps = 60))
    val refused = AdmissionDecision.evaluate(verified, DestinationProfile(quality = "1080p", fps = 60),
        AdmissionDecision.Capacity(safety = AdmissionDecision.SafetyState.UNSAFE))
    check(fits.verdict == AdmissionDecision.Verdict.ADMITTED_VERIFIED) { "scenario 9a" }
    check(exceeds.verdict == AdmissionDecision.Verdict.CONSERVATIVE_ALTERNATIVE) { "scenario 9b" }
    check(unmeasured.verdict == AdmissionDecision.Verdict.ADMITTED_UNVERIFIED) { "scenario 9c" }
    check(refused.verdict == AdmissionDecision.Verdict.TEMPORARILY_REFUSED) { "scenario 9d" }
    record("admission-verdicts", 4, 2, 0L, null)

    // ---- 10. Timing micro-benchmark: summary + admission latency ----
    val iters = 2_000
    val proposed = DestinationProfile(quality = "1080p", fps = 60)
    val budget = AdmissionDecision.Capacity(encodedPixelsPerSecond = 400_000_000L,
        safety = AdmissionDecision.SafetyState.SAFE)
    var time = 0L
    for (i in 0 until iters) {
        val start = System.nanoTime()
        val s = ActiveWorkloadSummary.summarize(listOf(
            fresh("a", p1080x60, 60),
            fresh("b", p1080x60, 60)), NOW)
        AdmissionDecision.evaluate(s, proposed, budget)
        time += System.nanoTime() - start
    }
    val nsPerOp = time / iters
    println("SCENARIO summary-plus-admission-latency | ops=$iters | value=${nsPerOp} ns/op | note=summary+admission decision path")

    // ---- 11. Timing: grouping at 8 destinations (bounded single pass) ----
    val eightEntries = (0 until 8).map { i ->
        fresh("d$i", DestinationProfile(quality = if (i % 2 == 0) "1080p" else "720p",
            fps = if (i % 2 == 0) 60 else 30), 60)
    }
    val t2start = System.nanoTime()
    repeat(1_000) { ActiveWorkloadSummary.summarize(eightEntries, NOW) }
    val t2 = (System.nanoTime() - t2start) / 1_000_000
    println("SCENARIO eight-destinations-grouping | ops=1000 | value=${t2} ms/1000-iterations | note=3 scenarios x regroup")

    // ---- 12. Pre-start admission: batch projection (group-join-aware) ----
    val preStart = SessionAdmission.evaluate(listOf(
        "a" to p1080x60,
        "b" to p1080x60,
        "c" to DestinationProfile(quality = "720p", fps = 30)), thermalStatus = 0)
    check(preStart.verdict == AdmissionDecision.Verdict.ADMITTED_UNVERIFIED) { "scenario 12 invariant" }
    check(preStart.groupCount == 2) { "scenario 12 group-count invariant" }
    record("pre-start-admission", 1, preStart.groupCount, preStart.workloadPixelsPerSecond, null)

    // ---- 13. Live-join revalidation: admission over a join batch ----
    val nowL = 10_000L
    val liveEntries = listOf(
        fresh("a", DestinationProfile(quality = "1080p", fps = 60), 60),
        fresh("b", DestinationProfile(quality = "1080p", fps = 60), 60))
    val liveSum = ActiveWorkloadSummary.summarize(liveEntries, nowL)
    check(liveSum.groupCount == 1 && liveSum.freshHealthyCount == 2) { "scenario 13 invariant" }
    val joinProposal = DestinationProfile(quality = "720p", fps = 30)
    val joinAdmission = AdmissionDecision.evaluate(liveSum, joinProposal,
        capacity = AdmissionDecision.Capacity(encodedPixelsPerSecond = 500_000_000L, uplinkKbps = 1_000_000L,
            maxGroups = 8, safety = AdmissionDecision.SafetyState.SAFE), nowMs = nowL)
    val joinIncremental = ActiveWorkloadSummary.incrementalEncoderPixelsPerSecond(liveSum, joinProposal)
    check(joinIncremental.requiresNewEncoder) { "scenario 13 incremental invariant" }
    check(joinAdmission.verdict == AdmissionDecision.Verdict.ADMITTED_VERIFIED) { "scenario 13 admission invariant" }
    record("live-join-revalidation", 1, liveSum.groupCount + 1, joinAdmission.projection?.encoderPixelsPerSecond, null)

    // ---- 14. Duplicate-id admission: refused by the same batch path ----
    val dupAdmission = SessionAdmission.evaluate(listOf(
        "a" to p1080x60, "a" to p1080x60, "b" to DestinationProfile(quality = "720p", fps = 30)), thermalStatus = 0)
    check(dupAdmission.verdict == AdmissionDecision.Verdict.UNSUPPORTED) { "scenario 14 invariant" }
    check(dupAdmission.invalidIds == listOf("a")) { "scenario 14 invalid-ids invariant" }
    record("duplicate-id-admission", 1, dupAdmission.groupCount, dupAdmission.workloadPixelsPerSecond, null)

    // ---- 15. Concurrent reservation: identity-fenced registry serializes, releases on a path ----
    val registry = JoinReservationRegistry(sessionId = 1L, maxDestinations = 2)
    val acquires = java.util.concurrent.atomic.AtomicInteger(0)
    val foreign = java.util.concurrent.atomic.AtomicBoolean(false)
    val threads = (0 until 8).map {
        Thread({
            val token = registry.tryAcquire("slot-$it", 1L)
            if (token != null) {
                acquires.incrementAndGet()
                registry.release(token)
                // A released token must not be releasable again.
                if (registry.release(token)) foreign.set(true)
            }
        }).apply { start() }
    }
    threads.forEach { it.join() }
    check(acquires.get() >= 1) { "scenario 15 invariant" }
    check(!foreign.get()) { "scenario 15 double-release invariant" }
    check(registry.heldDestinationIds().isEmpty()) { "scenario 15 release-all invariant" }
    val retry = registry.tryAcquire("retry", 1L)
    check(retry != null) { "scenario 15 retry invariant" }
    registry.release(retry!!)
    record("concurrent-reservation", acquires.get(), 1, null, null)

    println("PHASE08_BENCH_END")
    if (failed > 0) kotlin.system.exitProcess(1)
}

private fun record(name: String, ops: Int, groups: Int, value: Long?, measured: Long?) {
    val measuredDesc = if (measured == null) "unmeasured" else measured.toString()
    println("SCENARIO $name | ops=$ops | groups=$groups | value=$value | measured=$measuredDesc")
}

fun main() = benchmarkMain()
