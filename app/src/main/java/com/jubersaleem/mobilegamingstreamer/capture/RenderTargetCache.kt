package com.jubersaleem.mobilegamingstreamer.capture

/** Parent-GL-owner confined. Targets are reused only within the same context and size. */
internal class RenderTargetCache<T : Any>(private val dispose: (T) -> Unit) {
    private data class Entry<T>(val width: Int, val height: Int, val target: T)
    private val targets = mutableMapOf<String, Entry<T>>()

    fun get(id: String, width: Int, height: Int, create: () -> T): T {
        require(width > 0 && height > 0)
        val old = targets[id]
        if (old != null && old.width == width && old.height == height) return old.target
        // Remove before disposal/creation: a failed resize cannot leave a dead name cached.
        if (old != null) { targets.remove(id); dispose(old.target) }
        return create().also { targets[id] = Entry(width, height, it) }
    }
    fun remove(id: String) { targets.remove(id)?.let { dispose(it.target) } }
    fun releaseOutput(id: String) {
        targets.keys.filter { it == id || it.startsWith("$id:") }.forEach(::remove)
    }
    fun clear() { targets.keys.toList().forEach(::remove) }
}
