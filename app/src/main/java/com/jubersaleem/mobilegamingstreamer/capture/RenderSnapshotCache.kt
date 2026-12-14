package com.jubersaleem.mobilegamingstreamer.capture

/** Render-owner snapshot reuse. The caller must serialize access with the
 * topology lock and increment topologyVersion for every add/remove/clear.
 * Lifecycle values must be immutable and replaced when their state changes. */
internal class RenderSnapshotCache<S : Any, P : Any> {
    @PublishedApi internal var state: S? = null
    @PublishedApi internal var version = Long.MIN_VALUE
    @PublishedApi internal var value: List<P> = emptyList()

    inline fun get(current: S, topologyVersion: Long, build: () -> List<P>): List<P> {
        if (state !== current || version != topologyVersion) {
            value = build()
            state = current
            version = topologyVersion
        }
        return value
    }
}

/** Render-owner change detector. Identity matters even for equal lifecycle values:
 * a new immutable lifecycle snapshot may represent a new owner episode. */
internal class RenderChangeGate<S : Any> {
    private var state: S? = null
    private var version = Long.MIN_VALUE
    fun take(current: S, topologyVersion: Long): Boolean {
        if (state === current && version == topologyVersion) return false
        state = current
        version = topologyVersion
        return true
    }
}
