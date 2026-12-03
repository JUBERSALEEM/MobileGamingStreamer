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
    data class Result(val assignments: Map<String, String>, val admitted: Boolean,
        val reason: String, val performancePointsCovered: Boolean?)

    fun evaluate(requests: List<Request>, encoders: List<Encoder>, thermalStatus: Int?): Result {
        ThermalWorkloadPolicy.startRefusal(thermalStatus)?.let { return Result(emptyMap(), false, it, null) }
        if (requests.isEmpty() || requests.size > 8 || requests.map { it.id }.distinct().size != requests.size ||
            requests.any { it.width <= 0 || it.height <= 0 || it.fps <= 0 || it.bitrateBps <= 0 })
            return Result(emptyMap(), false, "Invalid or unbounded encoder workload. Nothing was lowered.", null)
        val candidates = requests.map { request -> encoders.filter { encoder ->
            (request.preferredEncoder.isBlank() || encoder.name == request.preferredEncoder) &&
                encoder.configuration.supports(request) == true
        } }
        if (candidates.any { it.isEmpty() }) return Result(emptyMap(), false,
            "No readable hardware surface AVC encoder supports every requested size/rate/bitrate or named encoder. Nothing was lowered.", null)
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
            else "Requested independent encoders exceed compatible per-codec instance hints. Use matching output profiles to share encoding, or explicitly choose a smaller workload. Nothing was lowered.", null)
        val coverage = requests.indices.map { selected[it]!!.performancePoint.supports(requests[it]) }
        val covered = when { coverage.any { it == false } -> false; coverage.any { it == null } -> null; else -> true }
        return Result(requests.indices.associate { requests[it].id to selected[it]!!.name }, true,
            "Hardware configurations assigned; performance-point coverage ${covered ?: "unknown"}. " +
                "Concurrent game/GPU/encoder sustainability requires an on-device soak; no quality changed.", covered)
    }
}
