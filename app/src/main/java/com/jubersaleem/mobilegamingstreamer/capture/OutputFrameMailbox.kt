package com.jubersaleem.mobilegamingstreamer.capture

/** Fixed leases, not a growing frame queue. No GL/native calls while holding this monitor.
 * Refusing a producer lease is explicit backpressure, before any rendering/allocation.
 * A lease is never reused until the consumer acknowledges GPU completion.
 */
internal class OutputFrameMailbox(private val capacity: Int = 2) {
    init { require(capacity in 2..3) }
    data class Lease(val slot: Int, val epoch: Long, val serial: Long)
    data class Frame(val lease: Lease, val ptsNs: Long, val submittedNs: Long)
    private enum class Owner { FREE, PRODUCER, QUEUED, CONSUMER }
    private val owners = Array(capacity) { Owner.FREE }
    private val queue = java.util.ArrayDeque<Frame>(capacity)
    private var serial = 0L
    private val leases = arrayOfNulls<Lease>(capacity)
    private var epoch = 0L
    private var open = true
    @Volatile var backpressured = 0L; private set
    private var limit = capacity
    @Synchronized fun setLimit(slots: Int) { require(slots in 1..capacity); limit = slots }
    /** Transactional pacing readback; a retired mailbox cannot be committed or restored. */
    @Synchronized internal fun pacingLimit(): Int? = if (open) limit else null
    @Synchronized internal fun setPacingLimit(slots: Int) {
        check(open) { "mailbox retired" }
        require(slots in 1..capacity)
        limit = slots
    }
    @Synchronized fun acquire(): Lease? {
        if (!open) return null
        if (owned() >= limit) { backpressured++; return null }
        val slot = owners.indexOfFirst { it == Owner.FREE }
        if (slot < 0) { backpressured++; return null }
        owners[slot] = Owner.PRODUCER
        return Lease(slot, epoch, ++serial).also { leases[slot] = it }
    }
    @Synchronized fun publish(lease: Lease, ptsNs: Long, nowNs: Long) {
        check(owners[lease.slot] == Owner.PRODUCER && leases[lease.slot] == lease)
        owners[lease.slot] = Owner.QUEUED
        queue.addLast(Frame(lease, ptsNs, nowNs)); (this as java.lang.Object).notifyAll()
    }
    @Synchronized fun abandon(lease: Lease) {
        check(owners[lease.slot] == Owner.PRODUCER && leases[lease.slot] == lease); owners[lease.slot] = Owner.FREE
    }
    @Synchronized fun take(): Frame? {
        while (queue.isEmpty() && open) (this as java.lang.Object).wait()
        val frame = queue.pollFirst() ?: return null
        check(owners[frame.lease.slot] == Owner.QUEUED)
        owners[frame.lease.slot] = Owner.CONSUMER
        return frame
    }
    @Synchronized fun presentable(frame: Frame, nowNs: Long): Boolean =
        open && frame.lease.epoch == epoch && nowNs - frame.submittedNs in 0..MAX_AGE_NS
    @Synchronized fun complete(frame: Frame) {
        check(owners[frame.lease.slot] == Owner.CONSUMER && leases[frame.lease.slot] == frame.lease); owners[frame.lease.slot] = Owner.FREE
    }
    @Synchronized fun invalidate() { epoch++ }
    @Synchronized fun close() { open = false; epoch++; (this as java.lang.Object).notifyAll() }
    @Synchronized fun owned(): Int = owners.count { it != Owner.FREE }
    companion object { const val MAX_AGE_NS = 2_000_000_000L }
}
