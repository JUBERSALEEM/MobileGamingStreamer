package com.jubersaleem.mobilegamingstreamer.capture

/** One as-of view of independently sampled local inputs. No claim that sensors
 * were sampled simultaneously or that correlation proves cause, capacity or sync. */
internal object WorkloadAssessment {
    enum class State { UNKNOWN, OBSERVING, LOCAL_PROGRESS, PRESSURED }
    enum class PrimaryCause {
        NONE,
        TEMPORARY_SPIKE,
        CAPTURE_INTERRUPTION_OR_STALL,
        AUDIO_DELIVERY_STALL,
        THERMAL_THROTTLING,
        MEMORY_PRESSURE,
        GPU_OR_CONSUMER_CONTENTION,
        EGL_PRESENTATION_BOTTLENECK,
        ENCODER_OVERLOAD,
        NETWORK_CONGESTION_OR_DESTINATION_BACKPRESSURE,
        COMPOUND_LOCAL_AND_NETWORK_PRESSURE,
        INSUFFICIENT_OR_STALE_EVIDENCE
    }
    enum class DegradationKind {
        NONE,
        TEMPORARY_VARIATION,
        SUSTAINED_DEGRADATION,
        UNVERIFIED_OR_STALE
    }
    data class GroupDiagnosis(
        val groupId: String,
        val state: State,
        val primaryCause: PrimaryCause,
        val degradation: DegradationKind,
        val explanation: String
    )
    data class Group(val id: String, val network: AsiCoordinator.Risk,
        val workload: RuntimeWorkloadEvidence.State?, val backpressured: Boolean, val pacingClear: Boolean,
        val bitrateClear: Boolean, val indications: Set<RuntimeWorkloadEvidence.Indication> = emptySet())
    data class Result(
        val atMs: Long = 0,
        val state: State = State.UNKNOWN,
        val groups: Map<String, State> = emptyMap(),
        val reasons: List<String> = emptyMap<String, String>().keys.toList(),
        val primaryCause: PrimaryCause = PrimaryCause.NONE,
        val diagnoses: Map<String, GroupDiagnosis> = emptyMap()
    )
    fun assess(now: Long, groups: List<Group>, capture: Boolean?, memoryClear: Boolean,
        thermal: AsiCoordinator.Risk, audio: AudioEncodedProgress.State): Result {
        val reasons = mutableListOf<String>()
        if (capture != true) reasons += if (capture == false) "capture interruption" else "capture unknown"
        if (!memoryClear) reasons += "memory low or unavailable"
        if (thermal != AsiCoordinator.Risk.CLEAR) reasons += "thermal ${thermal.name.lowercase()}"
        if (audio != AudioEncodedProgress.State.LOCAL_PROGRESS) reasons += "audio ${audio.name.lowercase()}"
        val diagnoses = LinkedHashMap<String, GroupDiagnosis>()
        val mapped = groups.associate { group ->
            val state = when {
                group.network == AsiCoordinator.Risk.CAUTION || group.network == AsiCoordinator.Risk.CRITICAL ||
                    group.backpressured || group.workload == RuntimeWorkloadEvidence.State.PRESSURED -> State.PRESSURED
                group.network != AsiCoordinator.Risk.CLEAR || !group.pacingClear || !group.bitrateClear ||
                    group.workload == null || group.workload == RuntimeWorkloadEvidence.State.UNKNOWN -> State.UNKNOWN
                group.workload == RuntimeWorkloadEvidence.State.OBSERVING -> State.OBSERVING
                else -> State.LOCAL_PROGRESS
            }
            val networkPressured = group.network == AsiCoordinator.Risk.CAUTION || group.network == AsiCoordinator.Risk.CRITICAL
            val hasHandoff = RuntimeWorkloadEvidence.Indication.HANDOFF_DEFICIT in group.indications
            val hasPresentation = RuntimeWorkloadEvidence.Indication.PRESENTATION_DEFICIT in group.indications
            val hasEncoder = RuntimeWorkloadEvidence.Indication.ENCODER_OUTPUT_DEFICIT in group.indications
            val localPressured = group.backpressured || group.workload == RuntimeWorkloadEvidence.State.PRESSURED
            val groupCause = when {
                capture == false -> PrimaryCause.CAPTURE_INTERRUPTION_OR_STALL
                audio == AudioEncodedProgress.State.STALLED -> PrimaryCause.AUDIO_DELIVERY_STALL
                thermal == AsiCoordinator.Risk.CAUTION || thermal == AsiCoordinator.Risk.CRITICAL -> PrimaryCause.THERMAL_THROTTLING
                state == State.OBSERVING && group.indications.isNotEmpty() -> PrimaryCause.TEMPORARY_SPIKE
                networkPressured && localPressured -> PrimaryCause.COMPOUND_LOCAL_AND_NETWORK_PRESSURE
                networkPressured -> PrimaryCause.NETWORK_CONGESTION_OR_DESTINATION_BACKPRESSURE
                hasEncoder -> PrimaryCause.ENCODER_OVERLOAD
                hasPresentation -> PrimaryCause.EGL_PRESENTATION_BOTTLENECK
                hasHandoff || group.backpressured -> PrimaryCause.GPU_OR_CONSUMER_CONTENTION
                state == State.PRESSURED -> PrimaryCause.ENCODER_OVERLOAD
                !memoryClear -> PrimaryCause.MEMORY_PRESSURE
                state == State.UNKNOWN -> PrimaryCause.INSUFFICIENT_OR_STALE_EVIDENCE
                else -> PrimaryCause.NONE
            }
            val degradation = when (state) {
                State.PRESSURED -> DegradationKind.SUSTAINED_DEGRADATION
                State.OBSERVING -> if (group.indications.isNotEmpty()) DegradationKind.TEMPORARY_VARIATION else DegradationKind.NONE
                State.UNKNOWN -> DegradationKind.UNVERIFIED_OR_STALE
                State.LOCAL_PROGRESS -> DegradationKind.NONE
            }
            val explanation = when (groupCause) {
                PrimaryCause.CAPTURE_INTERRUPTION_OR_STALL -> "${group.id}: capture source interrupted or stalled upstream of GPU/encoder"
                PrimaryCause.AUDIO_DELIVERY_STALL -> "${group.id}: audio input or AAC output stalled"
                PrimaryCause.THERMAL_THROTTLING -> "${group.id}: OS thermal throttling (${thermal.name.lowercase()}) constraining workload"
                PrimaryCause.COMPOUND_LOCAL_AND_NETWORK_PRESSURE -> "${group.id}: concurrent destination transport backpressure and local encoder/GPU deficit"
                PrimaryCause.NETWORK_CONGESTION_OR_DESTINATION_BACKPRESSURE -> "${group.id}: destination transport queue pressure without local encoder deficit"
                PrimaryCause.ENCODER_OVERLOAD -> "${group.id}: codec output lagging presented frames while transport is clear"
                PrimaryCause.EGL_PRESENTATION_BOTTLENECK -> "${group.id}: EGL consumer surface swap lagging submitted frames"
                PrimaryCause.GPU_OR_CONSUMER_CONTENTION -> "${group.id}: render-to-encoder mailbox backpressure or GPU fence contention"
                PrimaryCause.MEMORY_PRESSURE -> "${group.id}: OS low-memory pressure"
                PrimaryCause.TEMPORARY_SPIKE -> "${group.id}: transient workload variation below sustained threshold"
                PrimaryCause.INSUFFICIENT_OR_STALE_EVIDENCE -> "${group.id}: missing, stale or unverified post-command evidence"
                PrimaryCause.NONE -> "${group.id}: local capture, render, encoder and transport progressing"
            }
            diagnoses[group.id] = GroupDiagnosis(group.id, state, groupCause, degradation, explanation)
            if (networkPressured)
                reasons += "${group.id}: transport pressure observed"
            if (group.backpressured) reasons += "${group.id}: local render/encoder backpressure observed"
            if (group.workload == RuntimeWorkloadEvidence.State.PRESSURED) group.indications.sortedBy { it.name }.forEach {
                reasons += "${group.id}: " + when (it) {
                    RuntimeWorkloadEvidence.Indication.HANDOFF_DEFICIT -> "local handoff deficit"
                    RuntimeWorkloadEvidence.Indication.PRESENTATION_DEFICIT -> "local presentation deficit"
                    RuntimeWorkloadEvidence.Indication.ENCODER_OUTPUT_DEFICIT -> "local encoder-output deficit"
                }
            }
            if (state != State.LOCAL_PROGRESS && group.indications.isEmpty() && !group.backpressured && !networkPressured)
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
        val overallCause = when {
            capture == false -> PrimaryCause.CAPTURE_INTERRUPTION_OR_STALL
            audio == AudioEncodedProgress.State.STALLED -> PrimaryCause.AUDIO_DELIVERY_STALL
            thermal == AsiCoordinator.Risk.CAUTION || thermal == AsiCoordinator.Risk.CRITICAL -> PrimaryCause.THERMAL_THROTTLING
            diagnoses.values.any { it.primaryCause == PrimaryCause.COMPOUND_LOCAL_AND_NETWORK_PRESSURE } -> PrimaryCause.COMPOUND_LOCAL_AND_NETWORK_PRESSURE
            diagnoses.values.any { it.primaryCause == PrimaryCause.ENCODER_OVERLOAD } -> PrimaryCause.ENCODER_OVERLOAD
            diagnoses.values.any { it.primaryCause == PrimaryCause.EGL_PRESENTATION_BOTTLENECK } -> PrimaryCause.EGL_PRESENTATION_BOTTLENECK
            diagnoses.values.any { it.primaryCause == PrimaryCause.GPU_OR_CONSUMER_CONTENTION } -> PrimaryCause.GPU_OR_CONSUMER_CONTENTION
            diagnoses.values.any { it.primaryCause == PrimaryCause.NETWORK_CONGESTION_OR_DESTINATION_BACKPRESSURE } -> PrimaryCause.NETWORK_CONGESTION_OR_DESTINATION_BACKPRESSURE
            !memoryClear -> PrimaryCause.MEMORY_PRESSURE
            diagnoses.values.any { it.primaryCause == PrimaryCause.TEMPORARY_SPIKE } -> PrimaryCause.TEMPORARY_SPIKE
            state == State.UNKNOWN -> PrimaryCause.INSUFFICIENT_OR_STALE_EVIDENCE
            else -> PrimaryCause.NONE
        }
        return Result(now, state, mapped, reasons, overallCause, diagnoses)
    }
}
