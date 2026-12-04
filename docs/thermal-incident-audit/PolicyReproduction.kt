package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Targeted reproductions for thermal audit findings T02 and T03.
 *
 * This file compiles against the REAL production `EncodedWorkloadGovernor.kt` (not a copy of
 * its algorithm) using the local JVM harness. It demonstrates, with the actual shipped policy
 * code, the corrected behaviour that the contract suites assert:
 *
 *  - T02: the sustained-severe cap now actually reduces a 30 FPS stream (30 -> 15) instead of
 *    being a flat-30 no-op.
 *  - T03: forecast headroom (>= 0.9f) now constrains the encoded target without any OS status.
 *
 * It is a contract-level reproduction, NOT a thermal measurement. Running it does not measure
 * device heat, energy, or power.
 */
private fun sig(fps: Int, backpressured: Boolean = false) =
    EncodedWorkloadGovernor.Signal("out", fps, backpressured)

/** T02: a 30 FPS stream under sustained severe OS pressure must drop below 30. */
private fun reproduceT02SevereCapBitesThirtyFps(): Boolean {
    val g = EncodedWorkloadGovernor()
    val first = g.update(0, 3, 0, null, listOf(sig(30))).getValue("out")
    // Before the fix this stayed 30 (flat cap no-op). After the fix it must be 15.
    val sustained = g.update(10_000, 3, 10_000, null, listOf(sig(30))).getValue("out")
    return first.fps == 30 && sustained.fps == 15 &&
        sustained.tier == EncodedWorkloadGovernor.Tier.CONSTRAINED
}

/** T03: forecast headroom pressure constrains the encoded target with no OS status. */
private fun reproduceT03ForecastConstrainsEncoded(): Boolean {
    val g = EncodedWorkloadGovernor()
    val sig = sig(30)
    // First observation establishes pressure; the sustained check needs >= 10s of pressure.
    g.update(0, null, null, 0.95f, listOf(sig))
    val sustained = g.update(10_000, null, null, 0.95f, listOf(sig)).getValue("out")
    // Forecast pressure must reduce the encoded target (30 -> 15) and must NOT escalate
    // to CRITICAL, which is an OS-only signal.
    return sustained.fps == 15 && sustained.tier == EncodedWorkloadGovernor.Tier.CONSTRAINED
}

/** Guard: low/invalid forecast is never treated as pressure. */
private fun guardLowForecastIsNotPressure(): Boolean {
    val g = EncodedWorkloadGovernor()
    val ok = g.update(10_000, null, null, 0.2f, listOf(sig(30))).getValue("out").fps == 30
    val nan = EncodedWorkloadGovernor()
        .update(10_000, null, null, Float.NaN, listOf(sig(30))).getValue("out").fps == 30
    return ok && nan
}

fun main() {
    val t02 = reproduceT02SevereCapBitesThirtyFps()
    val t03 = reproduceT03ForecastConstrainsEncoded()
    val guard = guardLowForecastIsNotPressure()
    println("T02 severe cap bites 30 FPS stream: ${if (t02) "PASS" else "FAIL"}")
    println("T03 forecast headroom constrains encoded: ${if (t03) "PASS" else "FAIL"}")
    println("Guard low/invalid forecast not pressure: ${if (guard) "PASS" else "FAIL"}")
    if (!t02 || !t03 || !guard) {
        println("REPRODUCTION FAILED")
        kotlin.system.exitProcess(1)
    }
    println("REPRODUCTION PASSED (contract-level; not a thermal measurement)")
}
