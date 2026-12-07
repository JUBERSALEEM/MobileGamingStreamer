package com.jubersaleem.mobilegamingstreamer.capture

/** Presentation only. All interpretation uses the coordinator's actual, timestamped
 * observations. No control decisions, capacity inference or retained device profile. */
internal object AsiControlModel {
    data class Row(val label: String, val value: String)
    data class View(val status: String, val detail: String, val signals: List<Row>,
        val workload: List<Row>, val commands: List<Row>, val recovery: String,
        val history: List<AsiControlFeed.Event>)

    fun render(snapshot: AsiControlFeed.Snapshot, now: Long, sessionPresent: Boolean): View {
        val plan = snapshot.plan
        if (!sessionPresent || plan == null) return View("Waiting for a streaming session",
            "ASI will show observations and decisions when the streaming service starts a session.",
            emptyList(), emptyList(), emptyList(), "Not assessed", emptyList())
        val freshPlan = now >= plan.atMs && now - plan.atMs <= 15_000
        if (!freshPlan) return View("Observations stale", "No recent coordinator update; current safety and workload are unknown.",
            emptyList(), emptyList(), emptyList(), "Not assessed while observations are stale", snapshot.history.reversed())
        val m = plan.measurements
        fun <T> fresh(reading: AsiCoordinator.Measurement<T>?): Boolean = reading != null &&
            reading.freshness == AsiCoordinator.Freshness.FRESH && reading.sampledAtMs?.let { now >= it && now - it <= 15_000 } == true
        val status = if (fresh(m?.thermalStatus) || fresh(m?.thermalHeadroom)) plan.thermalRisk.name else "UNKNOWN"
        val memory = if (fresh(m?.memoryLow)) when (m?.memoryLow?.value) {
            true -> "OS reports low memory"
            false -> if (plan.memoryPreviewLimited) "Clear reading; protection still latched" else "No OS low-memory warning"
            null -> "Unknown"
        } else "Unknown or stale"
        val capture = if (fresh(m?.captureHealthy)) when (m?.captureHealthy?.value) {
            true -> "Local capture evidence available"
            false -> "Local capture interrupted or unhealthy"
            null -> "Unknown"
        } else "Unknown or stale"
        val sharedNetwork = if (fresh(m?.network)) plan.networkRisk.name else "UNKNOWN"
        val independent = plan.independentNetworks.values.filter { now >= it.sampledAtMs && now - it.sampledAtMs <= 15_000 && it.valid }
        val network = when {
            independent.isNotEmpty() -> "${independent.count { it.queuePressure }} of ${independent.size} measured codec groups report queue pressure"
            else -> "Shared-path assessment: $sharedNetwork"
        }
        val groupsFresh = fresh(m?.groups)
        val groupInputs = if (groupsFresh) m?.groups?.value.orEmpty() else emptyList()
        val audioFresh = plan.audioAtMs?.let { now >= it && now - it <= 5000 } == true
        val audio = if (!audioFresh) "Unknown or stale" else when (plan.audioState) {
            AudioEncodedProgress.State.UNKNOWN -> "Input or AAC output unavailable"
            AudioEncodedProgress.State.OBSERVING -> "Observing local input and AAC output"
            AudioEncodedProgress.State.LOCAL_PROGRESS -> "Local input and AAC output progressing; sync unverified"
            AudioEncodedProgress.State.STALLED -> "Input or AAC output stalled; cause unconfirmed"
        }
        val legs = plan.audioLegs?.takeIf { now >= it.atMs && now - it.atMs <= 5_000 }
        fun inputState(state: AudioCaptureProgress.State?): String = when (state) {
            AudioCaptureProgress.State.LOCAL_PROGRESS -> "Local PCM input progressing"
            AudioCaptureProgress.State.STALLED -> "Required PCM input stalled"
            AudioCaptureProgress.State.OBSERVING -> "Observing required PCM input"
            AudioCaptureProgress.State.UNKNOWN, null -> "Unknown or unavailable"
        }
        fun encoderState(state: AudioEncodedProgress.State?): String = when (state) {
            AudioEncodedProgress.State.LOCAL_PROGRESS -> "Local AAC output progressing"
            AudioEncodedProgress.State.STALLED -> "Local AAC output stalled"
            AudioEncodedProgress.State.OBSERVING -> "Observing local AAC output"
            AudioEncodedProgress.State.UNKNOWN, null -> "Unknown or unavailable"
        }
        val signals = listOf(Row("Thermal risk", status), Row("Memory", memory), Row("Capture", capture),
            Row("Audio", audio), Row("PCM input", inputState(legs?.capture)),
            Row("AAC output", encoderState(legs?.encoded)), Row("Transport", network))
        val indications = mutableListOf<String>()
        if (plan.audioProtectionLimited) indications += "audio input or encoder interruption"
        if (status == "CAUTION" || status == "CRITICAL") indications += "thermal pressure"
        if (memory.startsWith("OS reports")) indications += "OS memory pressure"
        if (capture.startsWith("Local capture interrupted")) indications += "capture interruption"
        if (groupInputs.any { it.backpressured }) indications += "render/encoder backpressure"
        if (sharedNetwork == "CAUTION" || independent.any { it.queuePressure }) indications += "transport queue pressure"
        val detail = if (indications.isEmpty()) "No specific limiting resource established from available signals."
            else "Observed indications: ${indications.joinToString()}. A root cause is not confirmed."
        val workload = mutableListOf(
            Row("Session control", if (plan.automaticWorkload) "Automatic workload control enabled" else "Custom: video workload and bitrate remain manual; safety may limit preview"),
            Row("Encoder groups", if (groupsFresh) "${plan.groups.size} observed" else "Unknown or stale"),
            Row("Preview policy cap", "${plan.previewFps} fps planned; pacing unverified"),
            Row("Sustainable envelope", "Not qualified across gameplay, audio, GPU and network"))
        val local = plan.localWorkload
        val localFresh = local.sampledAtMs?.let { now >= it && now - it <= 5_000 } == true
        val localDescription = if (!localFresh) "Unknown or stale" else when (local.state) {
            LocalWorkloadQualification.State.UNKNOWN -> "Missing or stale safety inputs"
            LocalWorkloadQualification.State.OBSERVING -> "Gathering representative local evidence · ${local.observedMs / 1000}s"
            LocalWorkloadQualification.State.LOCAL_WINDOW -> "${local.observedMs / 1000}s of local progress across ${local.groups} encoder group(s); not device capacity or receiver proof"
            LocalWorkloadQualification.State.PRESSURED -> "Local pressure or interruption observed"
            LocalWorkloadQualification.State.INCONCLUSIVE -> "Intermediate encoder path; matched frames and sustained capacity unproven"
        }
        workload += Row("Local workload assessment", localDescription)
        if (localFresh && local.state == LocalWorkloadQualification.State.LOCAL_WINDOW) local.envelope.forEach { envelope ->
            workload += Row("Observed local context · ${envelope.id}",
                "${envelope.requestedPixelsPerSecond} requested pixels/s · ${envelope.appliedFps}/${envelope.requestedFps} fps applied/requested · capture ${envelope.captureWidth}×${envelope.captureHeight} · preview ${if (envelope.previewAttached) "attached" else "detached"}; not a device capacity or receiver guarantee")
        }
        val combined = plan.workloadAssessment
        val combinedFresh = now >= combined.atMs && now - combined.atMs <= 5_000 && combined.groups.isNotEmpty()
        workload += Row("Combined A/V inputs", if (!combinedFresh) "Unknown or stale" else
            "${combined.state.name.lowercase().replace('_', ' ')} · " +
                (if (combined.reasons.isEmpty()) "Local capture, audio, safety and transport progress observed" else combined.reasons.joinToString()) +
                "; independent samples, not causation, audibility or receiver proof")
        if (groupsFresh && plan.groups.isNotEmpty()) {
            val capped = plan.groups.values.count { it.commandedFps < it.requestedFps || it.commandedSlots < 2 }
            workload += Row("Workload plans", "$capped of ${plan.groups.size} constrained; effect not verified here")
        }
        groupInputs.forEach { group ->
            val timestamps = group.videoTimestamp?.takeIf { now >= it.atMs && now - it.atMs <= 5_000 }
            val timestampText = when (timestamps?.state) {
                VideoTimestampEvidence.State.LOCAL_PROGRESS -> "Local video codec timestamps advancing"
                VideoTimestampEvidence.State.NON_MONOTONIC -> "Non-monotonic local video timestamps observed; may be codec reordering"
                VideoTimestampEvidence.State.OBSERVING -> "Observing local video timestamps"
                else -> "Unknown or stale"
            }
            workload += Row("Video timestamps · ${group.id}", "$timestampText; not audio/video sync or receiver evidence")
            val captured = group.captureCadence?.takeIf { now >= it.atMs && now - it.atMs <= 5_000 }
            workload += Row("Capture acquired · ${group.id}", if (captured == null) "Unknown or stale" else
                "${"%.1f".format(java.util.Locale.US, captured.fps)} fps over ${captured.windowMs} ms; distinct acquired producer frames, coalescing may reduce count; not game FPS")
            val cadence = group.encodedCadence
            if (cadence != null && now >= cadence.atMs && now - cadence.atMs <= 5_000) {
                workload += Row("Codec cadence · ${group.id}",
                    "${"%.1f".format(java.util.Locale.US, cadence.fps)} fps over ${cadence.windowMs} ms; output events, not unique capture frames or receiver playback")
            }
        }
        if (groupsFresh) plan.observedCodecOutput.forEach { (id, window) ->
            if (groupInputs.any { it.id == id } && now >= window.endMs && now - window.endMs <= 5_000) {
                val rate = "%.0f".format(java.util.Locale.US, window.bitrateBps / 1000)
                workload += Row("Codec output · $id", "$rate kbps over ${window.endMs - window.startMs} ms; local encoded bytes, not target or receiver throughput")
            }
        }
        if (combinedFresh) {
            plan.workloadAssessment.diagnoses.values.forEach { diag ->
                workload += Row(
                    "Causal diagnosis · ${diag.groupId}",
                    "${diag.primaryCause.name.lowercase().replace('_', ' ')} (${diag.degradation.name.lowercase().replace('_', ' ')}): ${diag.explanation}"
                )
            }
        }
        val commands = mutableListOf<Row>()
        plan.uncertainBitrateGroups.sorted().forEach { group ->
            val detail = if (group in plan.groups)
                "Unknown after failed command; automatic changes held for this group. A safe manual resubmission is required; codec readback remains unavailable."
            else "Retired group's last codec target was unknown; active groups are assessed separately."
            commands += Row("Bitrate target · $group", detail)
        }
        for (evidence in plan.executedBitrates.values.sortedByDescending { it.submittedAtMs }) {
            val proof = when {
                evidence.output == null -> "Setter returned; awaiting post-command codec window"
                evidence.output.frames > 0 && evidence.output.bytes > 0 -> "Post-command codec output observed; target effect unverified"
                else -> "No codec output in post-command window; target effect unverified"
            }
            commands += Row("${evidence.source.lowercase().replaceFirstChar { it.uppercase() }} target · ${evidence.targetBps / 1000} kbps", proof)
        }
        plan.bitrateOutputEffects.forEach { (id, effect) ->
            val fresh = effect.endMs?.let { now >= it && now - it <= 5_000 } == true
            val rate = effect.observedBps?.let { "%.0f".format(java.util.Locale.US, it / 1000) }
            val detail = when {
                effect.state == BitrateOutputEffect.State.AWAITING_OUTPUT -> "Awaiting codec output; recovery held"
                !fresh -> "Codec observation stale or unavailable; recovery held"
                effect.state == BitrateOutputEffect.State.INCONCLUSIVE -> "Insufficient continuous codec output; recovery held"
                effect.state == BitrateOutputEffect.State.OUTPUT_ABOVE_TARGET -> "Local average $rate kbps exceeds the target band; recovery held; VBR and scene changes can confound this observation"
                else -> "Local average $rate kbps is consistent with the target band; causality, codec target and receiver remain unverified"
            }
            commands += Row("Bitrate output · $id", detail)
        }
        if (commands.isEmpty()) commands += Row("Bitrate commands", "No successful setter recorded in this session")
        plan.fpsOutputEffects.forEach { (id, effect) ->
            val fresh = effect.outputAtMs?.let { now >= it && now - it <= 5_000 } == true
            val observed = effect.outputFps?.let { "%.1f".format(java.util.Locale.US, it) }
            val description = when {
                effect.state == FpsOutputEffect.State.APPLICATION_FAILED -> "Owner callback failed; actual pacing is unknown"
                effect.state == FpsOutputEffect.State.AWAITING_OUTPUT -> "Pacing callback returned; awaiting post-command codec output"
                !fresh -> "Post-command codec observation stale or unavailable; recovery held"
                effect.state == FpsOutputEffect.State.INCONCLUSIVE -> "Insufficient or quiet codec output; recovery held"
                effect.state == FpsOutputEffect.State.OUTPUT_ABOVE_BAND -> "Codec output $observed fps exceeds the local target band; recovery held"
                else -> "Owner callback returned; codec output $observed fps within the local target band; causal effect and receiver unverified"
            }
            commands += Row("Pacing · $id · ${effect.targetFps} fps", description)
        }
        plan.interventionOutcomes.values.forEach { outcome ->
            commands += Row(
                "Intervention · ${outcome.groupId} · ${outcome.kind.name.lowercase().replace('_', ' ')}",
                "${outcome.state.name.lowercase().replace('_', ' ')}: ${outcome.detail}"
            )
        }
        plan.mediaTransactions.values.forEach { tx ->
            commands += Row(
                "Media transaction · ${tx.groupId}",
                "${tx.state.lowercase().replace('_', ' ')}${if (tx.detail.isNotBlank()) ": ${tx.detail}" else ""}"
            )
        }
        val recovery = when {
            plan.audioProtectionLimited -> "Observed audio interruption: optional preview cap requested and workload increases held until local audio progress is stable. Cause and receiver playback are unverified."
            plan.uncertainBitrateGroups.isNotEmpty() -> "A codec target is unknown after a failed command; automatic bitrate changes are held until a safely gated manual resubmission."
            plan.rejected.isNotEmpty() -> "A recent recovery or command was held by safety evidence or cooldown."
            plan.recoveryEligible -> "Local recovery inputs currently clear across observed groups; changes still require per-group policy cooldown and execution checks."
            else -> "Local recovery inputs are not all clear or not measured; each group has separate execution gates."
        }
        return View(plan.state.name.lowercase().replace('_', ' '), detail, signals, workload, commands, recovery, snapshot.history.reversed())
    }
}
