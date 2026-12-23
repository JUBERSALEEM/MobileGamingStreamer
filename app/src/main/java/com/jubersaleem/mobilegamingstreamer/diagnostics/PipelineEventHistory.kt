package com.jubersaleem.mobilegamingstreamer.diagnostics

/** Fixed, key-free categories only. Do not add free-form exception/status strings here. */
enum class PipelineEvent {
    RECORDING_STARTED, RECORDING_STOPPED, OUTPUT_STATE_CHANGED,
    CLEANUP_STARTED, CLEANUP_COMPLETED, CLEANUP_FAILED, SAMPLING_FAILED,
    // Phase 03B follow-up: bounded enum-only watchdog/recovery transitions.
    STALL_RECOVERY_SCHEDULED, STREAM_RETRY_FIRED, WATCHDOG_STOP
}
enum class DiagnosticOutputState { DEGRADED, IDLE, CONNECTING, LIVE, RECONNECTING, FAILED, STOPPED, NOT_MEASURED }

data class PipelineEventEntry(val type: PipelineEvent, val elapsedMs: Long, val slot: Int,
    val durationMs: Long?, val state: DiagnosticOutputState?)

/** Bounded lifecycle history. Not a frame queue, poller, log collector or disk writer. */
class PipelineEventHistory(private val capacity: Int = 128) {
    init { require(capacity in 1..512) }
    private val entries = java.util.ArrayDeque<PipelineEventEntry>(capacity)
    var dropped: Long = 0L
        private set

    @Synchronized fun clear() { entries.clear(); dropped = 0 }
    @Synchronized fun record(type: PipelineEvent, elapsedMs: Long, slot: Int = 0,
        durationMs: Long? = null, state: DiagnosticOutputState? = null) {
        require(slot in 0..3)
        require(elapsedMs >= 0)
        require(durationMs == null || durationMs >= 0)
        if (entries.size == capacity) { entries.removeFirst(); dropped++ }
        entries.addLast(PipelineEventEntry(type, elapsedMs, slot, durationMs, state))
    }
    @Synchronized fun snapshot(): List<PipelineEventEntry> = entries.toList()
}
