package com.jubersaleem.mobilegamingstreamer.capture

/** Joint allocation, not a sustainable-performance certification. No model-name allowlist.
 * A per-codec instance hint can reject oversubscription; it cannot guarantee concurrency.
 * Queries are injected so the exact allocation algorithm is tested without Android stubs.
 */
object EncoderWorkloadAdmission {
    data class Request(val id: String, val width: Int, val height: Int, val fps: Int,
        val bitrateBps: Int, val preferredEncoder: String = "")
    fun interface Query { fun supports(request: Request): Boolean? }
    data class Encoder(val name: String, val maxInstances: Int?, val configuration: Query,
        val performancePoint: Query = Query { null }, val capacityKey: String = name)
    enum class Verdict { ADVERTISED_ASSIGNMENT, UNSUPPORTED, UNKNOWN, INVALID, SAFETY_BLOCKED }
    data class Result(val assignments: Map<String, String>, val admitted: Boolean,
        val reason: String, val performancePointsCovered: Boolean?, val verdict: Verdict)

    fun evaluate(requests: List<Request>, encoders: List<Encoder>, thermalStatus: Int?,
        enumerationComplete: Boolean = true): Result {
        ThermalWorkloadPolicy.startRefusal(thermalStatus)?.let { return Result(emptyMap(), false, it, null, Verdict.SAFETY_BLOCKED) }
        if (requests.isEmpty() || requests.size > 8 || requests.map { it.id }.distinct().size != requests.size ||
            requests.any { it.width <= 0 || it.height <= 0 || it.fps <= 0 || it.bitrateBps <= 0 })
            return Result(emptyMap(), false, "Invalid or unbounded encoder workload. Nothing was lowered.", null, Verdict.INVALID)
        val responses = requests.map { request -> encoders.filter { encoder ->
            request.preferredEncoder.isBlank() || encoder.name == request.preferredEncoder
        }.map { encoder -> encoder to try { encoder.configuration.supports(request) } catch (_: RuntimeException) { null } } }
        val candidates = responses.map { row -> row.filter { it.second == true }.map { it.first } }
        val uncertain = !enumerationComplete || responses.any { row -> row.any { it.second == null } }
        if (candidates.any { it.isEmpty() }) {
            val missingCouldBeUnknown = !enumerationComplete || responses.indices.any { i ->
                candidates[i].isEmpty() && responses[i].any { it.second == null }
            }
            return Result(emptyMap(), false,
                if (missingCouldBeUnknown) "Encoder capability evidence is incomplete or unreadable. Cannot safely assign the requested independent workload; nothing was lowered."
                else "No hardware surface AVC encoder advertises every requested size/rate/bitrate or named encoder. Nothing was lowered.",
                null, if (missingCouldBeUnknown) Verdict.UNKNOWN else Verdict.UNSUPPORTED)
        }
        val limits = encoders.groupBy { it.capacityKey }.mapValues { (_, aliases) ->
            aliases.mapNotNull { it.maxInstances?.takeIf { value -> value > 0 } }.minOrNull()
        }
        val counts = HashMap<String, Int>()
        val selected = arrayOfNulls<Encoder>(requests.size)
        // Most constrained request first. At most eight requests; codec lists are small.
        val order = requests.indices.sortedBy { candidates[it].size }
        var visited = 0
        var searchBoundReached = false
        fun assign(depth: Int): Boolean {
            if (++visited > 4_096) { searchBoundReached = true; return false }
            if (depth == order.size) return true
            val slot = order[depth]
            for (encoder in candidates[slot]) {
                val used = counts[encoder.capacityKey] ?: 0
                val limit = limits[encoder.capacityKey]
                if (limit != null && used >= limit) continue
                counts[encoder.capacityKey] = used + 1
                selected[slot] = encoder
                if (assign(depth + 1)) return true
                counts[encoder.capacityKey] = used
                selected[slot] = null
            }
            return false
        }
        if (!assign(0)) return Result(emptyMap(), false,
            if (searchBoundReached) "Could not establish a safe encoder assignment within the bounded startup search. Nothing was lowered."
            else if (uncertain) "No confirmed assignment fits the readable instance hints; other codec evidence is incomplete. Nothing was lowered."
            else "Requested independent encoders exceed compatible per-codec instance hints. Use matching output profiles to share encoding, or explicitly choose a smaller workload. Nothing was lowered.",
            null, if (searchBoundReached || uncertain) Verdict.UNKNOWN else Verdict.UNSUPPORTED)
        val coverage = requests.indices.map {
            try { selected[it]!!.performancePoint.supports(requests[it]) } catch (_: RuntimeException) { null }
        }
        val covered = when { coverage.any { it == false } -> false; coverage.any { it == null } -> null; else -> true }
        return Result(requests.indices.associate { requests[it].id to selected[it]!!.name }, true,
            "Hardware configurations assigned; performance-point coverage ${covered ?: "unknown"}. " +
                "Concurrent game/GPU/encoder sustainability requires an on-device soak; no quality changed.", covered, Verdict.ADVERTISED_ASSIGNMENT)
    }
}
