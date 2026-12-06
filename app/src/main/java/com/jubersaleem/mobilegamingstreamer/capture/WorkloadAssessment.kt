package com.jubersaleem.mobilegamingstreamer.capture

/** One as-of view of independently sampled local inputs. No claim that sensors
 * were sampled simultaneously or that correlation proves cause, capacity or sync. */
internal object WorkloadAssessment {
    enum class State { UNKNOWN, OBSERVING, LOCAL_PROGRESS, PRESSURED }
    data class Group(val id: String, val network: AsiCoordinator.Risk,
        val workload: RuntimeWorkloadEvidence.State?, val backpressured: Boolean, val pacingClear: Boolean,
        val bitrateClear: Boolean, val indications: Set<RuntimeWorkloadEvidence.Indication> = emptySet())
    data class Result(val atMs: Long = 0, val state: State = State.UNKNOWN,
        val groups: Map<String, State> = emptyMap(), val reasons: List<String> = emptyList())
    fun assess(now: Long, groups: List<Group>, capture: Boolean?, memoryClear: Boolean,
        thermal: AsiCoordinator.Risk, audio: AudioEncodedProgress.State): Result {
        val reasons = mutableListOf<String>()
        if (capture != true) reasons += if (capture == false) "capture interruption" else "capture unknown"
        if (!memoryClear) reasons += "memory low or unavailable"
        if (thermal != AsiCoordinator.Risk.CLEAR) reasons += "thermal ${thermal.name.lowercase()}"
        if (audio != AudioEncodedProgress.State.LOCAL_PROGRESS) reasons += "audio ${audio.name.lowercase()}"
        val mapped = groups.associate { group ->
            val state = when {
                group.network == AsiCoordinator.Risk.CAUTION || group.network == AsiCoordinator.Risk.CRITICAL ||
                    group.backpressured || group.workload == RuntimeWorkloadEvidence.State.PRESSURED -> State.PRESSURED
                group.network != AsiCoordinator.Risk.CLEAR || !group.pacingClear || !group.bitrateClear ||
                    group.workload == null || group.workload == RuntimeWorkloadEvidence.State.UNKNOWN -> State.UNKNOWN
                group.workload == RuntimeWorkloadEvidence.State.OBSERVING -> State.OBSERVING
                else -> State.LOCAL_PROGRESS
            }
            if (group.network == AsiCoordinator.Risk.CAUTION || group.network == AsiCoordinator.Risk.CRITICAL)
                reasons += "${group.id}: transport pressure observed"
            if (group.backpressured) reasons += "${group.id}: local render/encoder backpressure observed"
            if (group.workload == RuntimeWorkloadEvidence.State.PRESSURED) group.indications.sortedBy { it.name }.forEach {
                reasons += "${group.id}: " + when (it) {
                    RuntimeWorkloadEvidence.Indication.HANDOFF_DEFICIT -> "local handoff deficit"
                    RuntimeWorkloadEvidence.Indication.PRESENTATION_DEFICIT -> "local presentation deficit"
                    RuntimeWorkloadEvidence.Indication.ENCODER_OUTPUT_DEFICIT -> "local encoder-output deficit"
                }
            }
            if (state != State.LOCAL_PROGRESS && group.indications.isEmpty() && !group.backpressured && group.network != AsiCoordinator.Risk.CAUTION && group.network != AsiCoordinator.Risk.CRITICAL)
                reasons += "${group.id}: ${state.name.lowercase()} local output or transport"
            group.id to state
        }
        val state = when {
            capture == false || thermal == AsiCoordinator.Risk.CAUTION || thermal == AsiCoordinator.Risk.CRITICAL ||
                audio == AudioEncodedProgress.State.STALLED || State.PRESSURED in mapped.values -> State.PRESSURED
            groups.isEmpty() || capture != true || !memoryClear || thermal != AsiCoordinator.Risk.CLEAR ||
                audio == AudioEncodedProgress.State.UNKNOWN || State.UNKNOWN in mapped.values -> State.UNKNOWN
            audio != AudioEncodedProgress.State.LOCAL_PROGRESS || State.OBSERVING in mapped.values -> State.OBSERVING
            else -> State.LOCAL_PROGRESS
        }
        return Result(now, state, mapped, reasons)
    }
}
