package com.jubersaleem.mobilegamingstreamer.capture

import java.util.concurrent.atomic.AtomicBoolean

/** One owned producer buffer per output. All methods except signal() are render-owner confined. */
internal class SceneBufferGate<K> {
    private val available = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    var pending: K? = null; private set
    var last: K? = null; private set
    var hasFrame = false; private set
    private var submittedAtNs = 0L
    fun signal() { if (!closed.get()) available.set(true) }
    fun ready(): Boolean = !closed.get() && pending != null && available.get()
    fun submit(key: K, nowNs: Long) {
        check(!closed.get() && pending == null) { "Scene already owns an outstanding buffer" }
        pending = key; submittedAtNs = nowNs
    }
    fun latched() {
        check(ready()) { "No completed Scene buffer to latch" }
        available.set(false)
        last = pending; pending = null; hasFrame = true
    }
    fun timedOut(nowNs: Long): Boolean = pending != null && nowNs - submittedAtNs >= 2_000_000_000L
    fun close() { closed.set(true); available.set(false); pending = null; last = null; hasFrame = false }
}
