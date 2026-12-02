package com.jubersaleem.mobilegamingstreamer.overlay

/** Main-thread confined. Window authorization is checked at use, not just service start.
 * No broadcast/projection ownership is held here. Android failures are classified by the adapter.
 */
internal class OverlayWindowOwner<T : Any>(
    private val permitted: () -> Boolean,
    private val windowFailure: (RuntimeException) -> Boolean,
    private val unavailable: () -> Unit
) {
    private val attached = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<T, Boolean>())
    private var closed = false
    fun allowed(): Boolean {
        if (closed) return false
        if (permitted()) return true
        closed = true
        unavailable()
        return false
    }
    fun attach(window: T, action: () -> Unit): Boolean {
        if (!allowed()) return false
        if (window in attached) return true
        return try { action(); attached.add(window); true }
        catch (error: RuntimeException) {
            if (!windowFailure(error)) throw error
            closed = true
            unavailable()
            false
        }
    }
    fun update(window: T, action: () -> Unit): Boolean {
        if (!allowed() || window !in attached) return false
        return try { action(); true }
        catch (error: RuntimeException) {
            if (!windowFailure(error)) throw error
            closed = true
            unavailable()
            false
        }
    }
    fun detach(window: T, action: () -> Unit) {
        if (!attached.remove(window)) return
        try { action() } catch (error: RuntimeException) {
            if (!windowFailure(error)) throw error
        }
    }
    fun close() { closed = true }
}
