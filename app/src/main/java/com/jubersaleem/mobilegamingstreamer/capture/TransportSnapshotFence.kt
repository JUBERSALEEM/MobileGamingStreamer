package com.jubersaleem.mobilegamingstreamer.capture

/** Reads an immutable diagnostic snapshot outside the owner's lock and only
 * returns it if the same owner and observation generation still exist after
 * the read. A later replacement can still occur after the final check. */
internal object TransportSnapshotFence {
    enum class CorrelationCheck { CURRENT, MEDIA_CHANGED, INVALID }

    /** Correlation and the status snapshot must originate from the same owner
     * and read. A changed media write clears only the correlation; an owner or
     * lifecycle change invalidates the whole observation. */
    inline fun <Owner : Any, Snapshot : Any, Evidence : Any> captureCorrelated(
        owner: () -> Pair<Long, Owner>?, read: (Owner) -> Snapshot,
        correlate: (Long, Snapshot) -> Evidence?,
        current: (Long, Owner, Snapshot) -> CorrelationCheck): Pair<Snapshot, Evidence?>? {
        val (generation, value) = owner() ?: return null
        val snapshot = read(value)
        val evidence = correlate(generation, snapshot)
        return when (current(generation, value, snapshot)) {
            CorrelationCheck.CURRENT -> snapshot to evidence
            CorrelationCheck.MEDIA_CHANGED -> snapshot to null
            CorrelationCheck.INVALID -> null
        }
    }

    inline fun <Owner : Any, Snapshot : Any> capture(owner: () -> Pair<Long, Owner>?,
        read: (Owner) -> Snapshot, current: (Long, Owner, Snapshot) -> Boolean): Snapshot? {
        val (generation, value) = owner() ?: return null
        val result = read(value)
        return result.takeIf { current(generation, value, result) }
    }
}
