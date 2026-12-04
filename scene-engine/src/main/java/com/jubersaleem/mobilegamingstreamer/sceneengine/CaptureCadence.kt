package com.jubersaleem.mobilegamingstreamer.sceneengine

/** Phase-preserving admission before expensive RGBA conversion; preview defaults to 30fps. */
internal class CaptureCadence(fps: Int) {
    private val period = 1_000_000_000L / fps.coerceIn(1, 60)
    private var next = 0L
    fun reset() { next = 0L }
    fun take(now: Long): Boolean {
        val slack = minOf(1_000_000L, period / 10)
        if (next > 0L && now + slack < next) return false
        if (next == 0L || now - next > period * 4) next = now + period
        else do { next += period } while (next <= now + slack)
        return true
    }
}
