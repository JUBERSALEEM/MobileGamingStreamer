package com.jubersaleem.mobilegamingstreamer.capture

/** Render-owner pacing and mailbox actuation. Atomicity here covers only the
 * in-memory controls in one render-owner callback, not codec output, transport
 * or receiver playback. ASI independently observes subsequent codec cadence. */
internal object OutputPacingActuation {
    data class Change(val id: String, val clock: OutputFrameClock, val plan: AsiCoordinator.GroupPlan,
        val mailbox: OutputFrameMailbox? = null)
    internal data class Before(val change: Change, val clock: OutputFrameClock.Snapshot, val limit: Int?)
    class Failed(val rollbackVerified: Boolean, cause: Throwable) : IllegalStateException(
        if (rollbackVerified) "Pacing controls restored; media effect remains unverified"
        else "Pacing control restore unverified; recovery required", cause)

    class Snapshot internal constructor(private val before: List<Before>) {
        val priorFps: Map<String, Int> = before.associate {
            it.change.id to (1_000_000_000L / it.clock.periodNs).toInt().coerceIn(1, 120)
        }
        fun rollback(): Boolean {
            var restored = true
            for (entry in before.asReversed()) {
                try {
                    entry.change.clock.restore(entry.clock)
                    if (entry.change.clock.snapshot() != entry.clock) restored = false
                } catch (_: Throwable) { restored = false }
                try {
                    val mailbox = entry.change.mailbox
                    if (mailbox != null) {
                        mailbox.setPacingLimit(checkNotNull(entry.limit))
                        if (mailbox.pacingLimit() != entry.limit) restored = false
                    }
                } catch (_: Throwable) { restored = false }
            }
            return restored
        }
    }

    fun snapshot(changes: List<Change>): Snapshot? = try {
        Snapshot(changes.map { change ->
            Before(change, change.clock.snapshot(), change.mailbox?.let { checkNotNull(it.pacingLimit()) { "mailbox retired" } })
        })
    } catch (_: Exception) {
        null
    }

    fun apply(clock: OutputFrameClock, plan: AsiCoordinator.GroupPlan, mailbox: OutputFrameMailbox? = null): Int =
        applyBatch(listOf(Change("single", clock, plan, mailbox))).getValue("single")

    /** Validate the entire set before mutation; if any owner fails, restore
     * each control already touched and verify its in-memory state. Caller must
     * invoke this on the render owner; no codec or socket I/O under locks. */
    fun applyBatch(changes: List<Change>): Map<String, Int> = applyBatch(changes) { }

    /** Internal checkpoint permits deterministic lifecycle-race tests against
     * the real clock and mailbox owners; production uses the no-op overload. */
    internal fun applyBatch(changes: List<Change>, afterChange: (Int) -> Unit): Map<String, Int> {
        require(changes.map { it.id }.distinct().size == changes.size && changes.none { it.id.isBlank() })
        require(changes.indices.none { i -> (0 until i).any { j -> changes[i].clock === changes[j].clock } })
        val mailboxes = changes.mapNotNull { it.mailbox }
        require(mailboxes.indices.none { i -> (0 until i).any { j -> mailboxes[i] === mailboxes[j] } })
        changes.forEach { require(it.plan.commandedFps in 1..120 && it.plan.commandedSlots in 1..2) }
        val before = try {
            changes.map { change ->
                Before(change, change.clock.snapshot(), change.mailbox?.let { checkNotNull(it.pacingLimit()) { "mailbox retired" } })
            }
        } catch (error: Exception) {
            // A retired owner cannot be read back, even before mutation.
            throw Failed(false, error)
        }
        try {
            for ((index, entry) in before.withIndex()) {
                val change = entry.change
                change.mailbox?.setPacingLimit(change.plan.commandedSlots)
                change.clock.setFps(change.plan.commandedFps)
                check(change.clock.snapshot().periodNs == OutputFramePacing.periodNsFor(change.plan.commandedFps))
                check(change.mailbox == null || change.mailbox.pacingLimit() == change.plan.commandedSlots)
                afterChange(index)
            }
            // Recheck the full set; a mailbox may retire while another group
            // is being changed. This still cannot fence a change after return.
            for (change in changes) {
                check(change.clock.snapshot().periodNs == OutputFramePacing.periodNsFor(change.plan.commandedFps))
                check(change.mailbox == null || change.mailbox.pacingLimit() == change.plan.commandedSlots)
            }
            return changes.associate { it.id to it.plan.commandedFps }
        } catch (error: Throwable) {
            val restored = Snapshot(before).rollback()
            if (error !is Exception) throw error
            throw Failed(restored, error)
        }
    }
}
