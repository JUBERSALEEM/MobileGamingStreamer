package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules

/**
 * Bind each destination to its endpoint and its output profile, and decide
 * which engine it needs. Every destination keeps its own profile.
 *
 * ## Routing rules
 *
 * - One output profile for the whole selection: the proven shared encoder
 *   (one capture, one encoder, N sockets). This keeps single-destination and
 *   matching-destination sessions on the path that already runs.
 * - Two or more DIFFERENT output profiles: every distinct profile gets its
 *   own independent pipeline (its own transform, encoder and transport) fed
 *   by one shared capture owner. Orientation does not decide this. Two
 *   landscape outputs of different size or frame rate are independent too.
 * - A distinct profile the device cannot encode is REFUSED, naming that
 *   destination. Nothing is silently lowered and nothing is quietly moved
 *   onto another destination's encoder.
 *
 * Pure Kotlin, no Android types, no secrets. Exhaustively unit tested.
 */
object DestinationRouting {

    /** Where one destination's media comes from. */
    enum class Route {
        /** Its own encoder, its own transform, its own transport. */
        INDEPENDENT_PIPELINE,

        /** The session's single shared encoder, fanned to this socket. */
        SHARED_ENCODER
    }

    /**
     * One destination ready to start.
     *
     * Deliberately does NOT hold the URL: keeping keys out of a value class
     * that gets logged is one less way to leak them.
     */
    data class Bound(
        val destinationId: String,
        val label: String,
        val profile: DestinationProfile,
        val route: Route,
        val encoderGroupId: String? = null
    ) {
        val orientationWord: String
            get() = if (profile.orientation.name == "PORTRAIT") "PORTRAIT" else "LANDSCAPE"

        fun dimensions(): Pair<Int, Int> = profile.dimensions()

        /** Honest one-liner. Never contains a URL or key. */
        fun describe(): String {
            val (w, h) = dimensions()
            val how = if (route == Route.SHARED_ENCODER) "shared encoder"
                else encoderGroupId?.let { "shared subgroup $it" } ?: "own encoder"
            return "$label $orientationWord ${w}x$h · $how"
        }
    }

    /** Why a session cannot start as requested. Each names what must change. */
    sealed interface Refusal {
        fun describe(): String

        /** Nothing usable was selected. */
        data object NoDestinations : Refusal {
            override fun describe(): String = "Select at least one destination."
        }

        /** A destination has no usable endpoint. */
        data class MissingEndpoint(val label: String) : Refusal {
            override fun describe(): String =
                "$label is selected but has no stream URL configured."
        }

        /** A nonblank endpoint failed strict RTMP(S) validation. */
        data class InvalidEndpoint(val label: String) : Refusal {
            override fun describe(): String =
                "$label has an invalid RTMP endpoint. Review its server URL and stream key."
        }

        /** A repeated id would make a complete plan ambiguous. */
        data object DuplicateDestination : Refusal {
            override fun describe(): String =
                "A destination was selected more than once. Review the output list and try again."
        }

        /** The bounded service handoff could not be represented safely. */
        data object InvalidPlan : Refusal {
            override fun describe(): String =
                "The selected outputs exceed a handoff safety limit or contain invalid fields. Review the destinations and try again."
        }

        /** A profile the encoder gate would reject. */
        data class InvalidProfile(val label: String, val reason: String) : Refusal {
            override fun describe(): String = "$label: $reason"
        }

        /**
         * A destination needs its own encoder at a size or rate this device
         * cannot encode. Refused, never lowered or merged.
         */
        data class UnsupportedOutput(
            val label: String,
            val width: Int,
            val height: Int,
            val fps: Int
        ) : Refusal {
            override fun describe(): String =
                "$label: this device cannot encode ${width}x$height at $fps fps alongside the " +
                    "other destination. Nothing was lowered for you. Choose a smaller resolution " +
                    "or lower frame rate for $label."
        }

        /** Codec evidence is missing, not a finding that the profile is unsupported. */
        data class UnverifiedOutput(val label: String, val width: Int, val height: Int, val fps: Int) : Refusal {
            override fun describe(): String =
                "$label: encoder support for ${width}x$height at $fps fps could not be verified. " +
                    "Independent outputs need a confirmed hardware assignment; nothing was lowered."
        }

        /**
         * Two targets would publish to the same YouTube ingest or stream key,
         * or a destination is set up in a way YouTube rejects. The reason
         * names the destinations and never includes a URL or key.
         */
        data class IngestConflict(val reason: String) : Refusal {
            override fun describe(): String = reason
        }

        /** More distinct output profiles than the engine runs at once. */
        data class TooManyOutputs(
            val count: Int,
            val max: Int,
            val extraLabels: List<String>
        ) : Refusal {
            override fun describe(): String =
                "$count destinations need their own encoder, but this build runs at most " +
                    "$max at once (" + extraLabels.joinToString(", ") + " over the limit). " +
                    "Stream the extra destinations in a separate session."
        }
    }

    /**
     * A requested destination before routing is decided.
     *
     * @param endpointConfigured whether the caller actually has a URL for
     *   this destination. A boolean, not the URL, so this type is safe to
     *   log or show in a diagnostic.
     */
    data class Requested(
        val destinationId: String,
        val label: String,
        val profile: DestinationProfile,
        val endpointConfigured: Boolean
    )

    /** Result of routing: what will run, or why it cannot. */
    data class Routed(
        val bound: List<Bound>,
        /** Non-null only when the session must not start at all. */
        val refusal: Refusal?
    ) {
        val isStartable: Boolean get() = refusal == null && bound.isNotEmpty()

        val usesIndependentPipelines: Boolean
            get() = bound.any { it.route == Route.INDEPENDENT_PIPELINE }

        /** The profile the shared encoder is prepared with, or null when nothing shares. */
        val sharedProfile: DestinationProfile?
            get() = bound.firstOrNull { it.route == Route.SHARED_ENCODER }?.profile

        /** Dashboard line, honest about who shares. */
        fun describe(): String = bound.joinToString(" + ") { it.describe() }
    }

    /**
     * Route a session.
     *
     * @param capabilityProbe true for a positive advertisement, false only for a
     *   complete negative, null for missing evidence. Independent admission
     *   requires a confirmed assignment; shared startup keeps its prepare checks.
     */
    fun route(
        requested: List<Requested>,
        capabilityProbe: (DestinationProfile) -> Boolean? = { true },
        iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS
    ): Routed {
        if (requested.isEmpty()) {
            return Routed(emptyList(), Refusal.NoDestinations)
        }
        if (requested.map { it.destinationId }.distinct().size != requested.size) {
            return Routed(emptyList(), Refusal.DuplicateDestination)
        }

        // A selected destination without an endpoint is a hard refusal: a
        // session must never start having silently dropped an output the
        // user asked for.
        requested.firstOrNull { !it.endpointConfigured }?.let {
            return Routed(emptyList(), Refusal.MissingEndpoint(it.label))
        }

        requested.firstOrNull { DestinationProfileRules.validate(it.profile) != null }?.let {
            val reason = DestinationProfileRules.validate(it.profile) ?: ""
            return Routed(emptyList(), Refusal.InvalidProfile(it.label, reason))
        }

        // A single session-level AAC stream feeds all destinations even when
        // their video is independent. Never silently discard audio differences.
        MediaExecutionConfig.problem(requested.map { MediaExecutionConfig.Output(it.label, it.profile) }, independent = true)?.let {
            return Routed(emptyList(), Refusal.InvalidProfile("Output configuration", it))
        }

        // Group by the exact video-encoder contract the service will apply,
        // including the reviewed keyframe cadence. Linked insertion order is
        // intentional: destination publication order must survive handoff.
        val iframeInterval = EncoderConfig.iframeOrDefault(iframeSeconds)
        val grouped = linkedMapOf<EncoderGroupPlan.Key, MutableList<Requested>>()
        for (item in requested) {
            val key = EncoderGroupPlan.key(
                EncoderGroupPlan.Member(item.destinationId, item.profile, iframeInterval)
            )
            grouped.getOrPut(key) { mutableListOf() }.add(item)
        }
        val groups = grouped.values.toList()

        // Everything agrees: the proven shared path. A single destination, or
        // several that want the same output, never enter the independent engine.
        if (groups.size == 1) {
            MediaExecutionConfig.problem(requested.map { MediaExecutionConfig.Output(it.label, it.profile) }, independent = false)?.let {
                return Routed(emptyList(), Refusal.InvalidProfile("Output configuration", it))
            }
            val bound = groups.single().map {
                Bound(it.destinationId, it.label, it.profile, Route.SHARED_ENCODER)
            }
            return Routed(bound, null)
        }

        // Several distinct outputs: one encoder per compatible subgroup, but
        // one independent transport per destination. The ceiling counts codecs.
        val max = DualOutputPlan.MAX_INDEPENDENT_PIPELINES
        if (groups.size > max) {
            val extras = groups.drop(max).flatten().map { it.label }
            return Routed(
                emptyList(),
                Refusal.TooManyOutputs(groups.size, max, extras)
            )
        }

        // Every distinct profile must be encodable on this device. Refuse the
        // first one that is not, by name. Never fall back to the shared encoder.
        for (group in groups) {
            val profile = group.first().profile
            val answer = try { capabilityProbe(profile) } catch (_: RuntimeException) { null }
            if (answer != true) {
                val (w, h) = profile.dimensions()
                val fps = DestinationProfileRules.snapFps(profile.fps)
                return Routed(emptyList(), if (answer == false)
                    Refusal.UnsupportedOutput(group.first().label, w, h, fps)
                else Refusal.UnverifiedOutput(group.first().label, w, h, fps))
            }
        }

        val groupById = groups.flatMap { group ->
            group.map { member -> member.destinationId to group }
        }.toMap()
        // Preserve the caller's publish order. The plan's endpoint rows must
        // line up with the service's primary/secondary/extra scalar handoff,
        // even when equal profiles are non-adjacent in the selected list.
        val bound = requested.map { item ->
            val group = checkNotNull(groupById[item.destinationId])
            Bound(
                item.destinationId,
                item.label,
                item.profile,
                Route.INDEPENDENT_PIPELINE,
                if (group.size > 1) group.first().destinationId else null
            )
        }
        return Routed(bound, null)
    }

    /**
     * The destinations that the independent engine must be given, one per
     * distinct independent output. Empty when the session runs shared.
     */
    fun independentOutputs(
        routed: Routed,
        iframeSeconds: Int = EncoderConfig.DEFAULT_IFRAME_SECONDS
    ): List<Bound> {
        val out = mutableListOf<Bound>()
        val interval = EncoderConfig.iframeOrDefault(iframeSeconds)
        val seen = mutableSetOf<EncoderGroupPlan.Key>()
        for (item in routed.bound) {
            if (item.route != Route.INDEPENDENT_PIPELINE) continue
            val key = EncoderGroupPlan.key(EncoderGroupPlan.Member(item.destinationId, item.profile, interval))
            if (seen.add(key)) out.add(item)
        }
        return out
    }

    /**
     * Which destinations ride the shared encoder (possibly several
     * sockets on one encode).
     */
    fun sharedOutputs(routed: Routed): List<Bound> =
        routed.bound.filter { it.route == Route.SHARED_ENCODER }
}
