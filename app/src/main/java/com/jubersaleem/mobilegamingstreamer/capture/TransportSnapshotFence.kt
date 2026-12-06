package com.jubersaleem.mobilegamingstreamer.capture

/** Reads an immutable diagnostic snapshot outside the owner's lock and only
 * returns it if the same owner and observation generation still exist after
 * the read. A later replacement can still occur after the final check. */
internal object TransportSnapshotFence {
    inline fun <Owner : Any, Snapshot : Any> capture(owner: () -> Pair<Long, Owner>?,
        read: (Owner) -> Snapshot, current: (Long, Owner, Snapshot) -> Boolean): Snapshot? {
        val (generation, value) = owner() ?: return null
        val result = read(value)
        return result.takeIf { current(generation, value, result) }
    }
}
