package com.jubersaleem.mobilegamingstreamer.capture

/** Fixed leases, not a growing frame queue. No GL/native calls while holding this monitor.
 * Refusing a producer lease is explicit backpressure, before any rendering/allocation.
 * A lease is never reused until the consumer acknowledges GPU completion.
 */
internal class OutputFrameMailbox(private val capacity: Int = 2) {
    init { require(capacity in 2..3) }
    data class Lease(val slot: Int, val epoch: Long, val serial: Long)
    data class Frame(
        val lease: Lease,
        val ptsNs: Long,
        val submittedNs: Long,
        val capturedAtNs: Long = submittedNs
    )
    private enum class Owner { FREE, PRODUCER, QUEUED, CONSUMER }
    private val owners = Array(capacity) { Owner.FREE }
    private val queue = java.util.ArrayDeque<Frame>(capacity)
    private var serial = 0L
    private val leases = arrayOfNulls<Lease>(capacity)
    private val admittedSerial = LongArray(capacity) { -1L }
    private val admittedAtNs = LongArray(capacity) { 0L }
    private var lastPresentedPtsNs = Long.MIN_VALUE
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
        admittedSerial[slot] = -1L
        admittedAtNs[slot] = 0L
        return Lease(slot, epoch, ++serial).also { leases[slot] = it }
    }
    @Synchronized fun publish(lease: Lease, ptsNs: Long, nowNs: Long, capturedAtNs: Long = nowNs) {
        check(owners[lease.slot] == Owner.PRODUCER && leases[lease.slot] == lease)
        owners[lease.slot] = Owner.QUEUED
        queue.addLast(Frame(lease, ptsNs, nowNs, capturedAtNs)); (this as java.lang.Object).notifyAll()
    }
    @Synchronized fun abandon(lease: Lease) {
        check(owners[lease.slot] == Owner.PRODUCER && leases[lease.slot] == lease)
        admittedSerial[lease.slot] = -1L
        admittedAtNs[lease.slot] = 0L
        owners[lease.slot] = Owner.FREE
    }
    @Synchronized fun take(): Frame? {
        while (queue.isEmpty() && open) (this as java.lang.Object).wait()
        val frame = queue.pollFirst() ?: return null
        check(owners[frame.lease.slot] == Owner.QUEUED)
        owners[frame.lease.slot] = Owner.CONSUMER
        admittedSerial[frame.lease.slot] = -1L
        admittedAtNs[frame.lease.slot] = 0L
        return frame
    }
    @Synchronized fun leaseValid(frame: Frame): Boolean =
        open && frame.lease.slot in 0 until capacity &&
            owners[frame.lease.slot] == Owner.CONSUMER &&
            leases[frame.lease.slot] == frame.lease &&
            frame.lease.epoch == epoch
    /**
     * Separates capture/mailbox freshness at consumer admission ([MAX_AGE_NS]) from
     * bounded GPU fence completion waiting ([MAX_GPU_WAIT_NS]).
     *
     * - First call on a consumer-owned [frame] (pre-GPU admission): requires a valid current-epoch
     *   lease, monotonic [Frame.ptsNs], fresh capture provenance at submission
     *   (`submittedNs - capturedAtNs in 0..MAX_AGE_NS`), and fresh dequeue age
     *   (`nowNs - submittedNs in 0..MAX_AGE_NS` and `nowNs - capturedAtNs in 0..MAX_AGE_NS`).
     * - Subsequent call on the same admitted [frame] (post-GPU fence completion): requires the
     *   lease and epoch to remain valid, monotonic [Frame.ptsNs], and bounded GPU wait duration
     *   (`nowNs - admittedAtNs in 0..MAX_GPU_WAIT_NS`). A slow GPU fence within [MAX_GPU_WAIT_NS]
     *   does not invalidate a frame that was fresh at admission, whereas a frame that was stale at
     *   submission or admission is never admitted.
     */
    @Synchronized fun presentable(frame: Frame, nowNs: Long): Boolean {
        if (!leaseValid(frame)) return false
        if (frame.ptsNs <= lastPresentedPtsNs) return false
        if (frame.submittedNs - frame.capturedAtNs !in 0..MAX_AGE_NS) return false
        val slot = frame.lease.slot
        if (admittedSerial[slot] != frame.lease.serial) {
            val freshAtAdmission =
                nowNs - frame.submittedNs in 0..MAX_AGE_NS &&
                nowNs - frame.capturedAtNs in 0..MAX_AGE_NS
            if (!freshAtAdmission) return false
            admittedSerial[slot] = frame.lease.serial
            admittedAtNs[slot] = nowNs
            return true
        }
        val gpuWaitNs = nowNs - admittedAtNs[slot]
        if (nowNs < frame.submittedNs || gpuWaitNs !in 0..MAX_GPU_WAIT_NS) {
            admittedSerial[slot] = -1L
            return false
        }
        return true
    }
    @Synchronized fun recordPresented(frame: Frame): Boolean {
        if (!leaseValid(frame) || admittedSerial[frame.lease.slot] != frame.lease.serial) return false
        if (frame.ptsNs <= lastPresentedPtsNs) return false
        lastPresentedPtsNs = frame.ptsNs
        return true
    }
    @Synchronized fun complete(frame: Frame) {
        val slot = frame.lease.slot
        check(owners[slot] == Owner.CONSUMER && leases[slot] == frame.lease)
        if (open && frame.lease.epoch == epoch &&
            admittedSerial[slot] == frame.lease.serial &&
            frame.ptsNs > lastPresentedPtsNs) {
            lastPresentedPtsNs = frame.ptsNs
        }
        admittedSerial[slot] = -1L
        admittedAtNs[slot] = 0L
        owners[slot] = Owner.FREE
    }
    @Synchronized fun invalidate() {
        epoch++
        admittedSerial.fill(-1L)
    }
    @Synchronized fun close() {
        open = false
        epoch++
        admittedSerial.fill(-1L)
        (this as java.lang.Object).notifyAll()
    }
    @Synchronized fun owned(): Int = owners.count { it != Owner.FREE }
    companion object {
        const val MAX_AGE_NS = 250_000_000L
        const val MAX_GPU_WAIT_NS = 2_000_000_000L
    }
}
