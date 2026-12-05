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
        val signals = listOf(Row("Thermal risk", status), Row("Memory", memory), Row("Capture", capture),
            Row("Transport", network))
        val indications = mutableListOf<String>()
        if (status == "CAUTION" || status == "CRITICAL") indications += "thermal pressure"
        if (memory.startsWith("OS reports")) indications += "OS memory pressure"
        if (capture.startsWith("Local capture interrupted")) indications += "capture interruption"
        if (groupInputs.any { it.backpressured }) indications += "render/encoder backpressure"
        if (sharedNetwork == "CAUTION" || independent.any { it.queuePressure }) indications += "transport queue pressure"
        val detail = if (indications.isEmpty()) "No specific limiting resource established from available signals."
            else "Observed indications: ${indications.joinToString()}. A root cause is not confirmed."
        val workload = mutableListOf(
            Row("Encoder groups", if (groupsFresh) "${plan.groups.size} observed" else "Unknown or stale"),
            Row("Preview policy cap", "${plan.previewFps} fps planned; pacing unverified"),
            Row("Sustainable envelope", "Not qualified across gameplay, audio, GPU and network"))
        if (groupsFresh && plan.groups.isNotEmpty()) {
            val capped = plan.groups.values.count { it.commandedFps < it.requestedFps || it.commandedSlots < 2 }
            workload += Row("Workload plans", "$capped of ${plan.groups.size} constrained; effect not verified here")
        }
        val commands = mutableListOf<Row>()
        for (evidence in plan.executedBitrates.values.sortedByDescending { it.submittedAtMs }) {
            val proof = when {
                evidence.output == null -> "Setter returned; awaiting post-command codec window"
                evidence.output.frames > 0 && evidence.output.bytes > 0 -> "Post-command codec output observed; target effect unverified"
                else -> "No codec output in post-command window; target effect unverified"
            }
            commands += Row("${evidence.source.lowercase().replaceFirstChar { it.uppercase() }} target · ${evidence.targetBps / 1000} kbps", proof)
        }
        if (commands.isEmpty()) commands += Row("Bitrate commands", "No successful setter recorded in this session")
        val recovery = when {
            plan.rejected.isNotEmpty() -> "A recent recovery or command was held by safety evidence or cooldown."
            plan.recoveryEligible -> "Local recovery inputs currently clear across observed groups; changes still require per-group policy cooldown and execution checks."
            else -> "Local recovery inputs are not all clear or not measured; each group has separate execution gates."
        }
        return View(plan.state.name.lowercase().replace('_', ' '), detail, signals, workload, commands, recovery, snapshot.history.reversed())
    }
}
