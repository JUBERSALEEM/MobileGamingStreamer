package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfile
import com.jubersaleem.mobilegamingstreamer.destinations.DestinationProfileRules

/**
 * Phase 3: bind a destination to its endpoint and its output profile, and
 * decide which engine each destination needs.
 *
 * ## Why this exists separately from [DualOutputPlan]
 *
 * [DualOutputPlan] answers "how many encoders does this session need and
 * what may they do". It deliberately knows nothing about URLs, because a
 * pure plan test must never need a stream key. This class adds the two
 * things the service actually needs to act:
 *
 *  1. **which endpoint goes with which profile** — without this the
 *     service can only prepare ONE encoder and fan it to every socket,
 *     which is exactly the non-independent behaviour Phase 2 replaced;
 *  2. **the refusal reasons in user terms**, naming the destination and
 *     the field that disagrees.
 *
 * ## The honesty rule this class enforces
 *
 * A destination is only put on the independent path when BOTH:
 *  - its profile genuinely differs from the others in what gets encoded
 *    (size / rate / framing), and
 *  - the device reported that its size+rate is encodable.
 *
 * If either is false the destination still streams — it must never be
 * silently dropped — but it is routed to the shared encoder and the
 * session reports that honestly instead of claiming independence.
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
     * Deliberately does NOT hold the URL: the caller passes endpoints to
     * the service, and keeping keys out of a value class that gets logged
     * is one less way to leak them.
     */
    data class Bound(
        val destinationId: String,
        val label: String,
        val profile: DestinationProfile,
        val route: Route,
        /**
         * Non-null when this destination ASKED for its own encoder but the
         * device could not provide one, so the session's shared encoder
         * is used instead. Carries the profile actually being encoded so
         * the UI can say what the viewer will really get.
         */
        val degradedTo: DestinationProfile? = null
    ) {
        val orientationWord: String
            get() = if (profile.orientation.name == "PORTRAIT") "PORTRAIT" else "LANDSCAPE"

        fun dimensions(): Pair<Int, Int> = profile.dimensions()

        /** Honest one-liner. Never contains a URL or key. */
        fun describe(): String {
            val (w, h) = dimensions()
            val degraded = degradedTo
            if (degraded != null) {
                val (dw, dh) = degraded.dimensions()
                return "$label asked for ${orientationWord} ${w}x$h · using the shared " +
                    "encoder at $dw" + "x" + dh
            }
            val how = if (route == Route.INDEPENDENT_PIPELINE) "own encoder" else "shared encoder"
            return "$label $orientationWord ${w}x$h · $how"
        }
    }

    /** Why a session cannot start as requested. */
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

        /** A profile the encoder gate would reject. */
        data class InvalidProfile(val label: String, val reason: String) : Refusal {
            override fun describe(): String = "$label: $reason"
        }

        /**
         * Two destinations need the same layout but different encodings.
         * One layout owns one encoder, so this cannot be honoured.
         */
        data class SameLayoutConflict(
            val aLabel: String,
            val bLabel: String,
            val orientation: String
        ) : Refusal {
            override fun describe(): String =
                "\"$aLabel\" and \"$bLabel\" are both on the $orientation layout but need " +
                    "different output settings. A layout drives one encoder — give them the " +
                    "same settings, or move one to the other layout."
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

    /** A session that runs, but not exactly as asked. */
    enum class Degradation {
        /**
         * The destinations wanted different outputs but the device could
         * not encode all of them, so one shared encode serves everyone.
         */
        CapabilityFallback;

        /** One short line for the dashboard. Never a silent downgrade. */
        fun describe(): String = when (this) {
            CapabilityFallback ->
                "This device can't run two independent encoders for these settings. " +
                    "Streaming them from one encoder instead."
        }
    }

    /**
     * Result of routing: what will actually run, and what was refused.
     */
    data class Routed(
        val bound: List<Bound>,
        /** Non-null only when the session must not start at all. */
        val refusal: Refusal?,
        /** Non-null when the session starts but not as requested. */
        val degradation: Degradation? = null
    ) {
        val isStartable: Boolean get() = refusal == null && bound.isNotEmpty()
        val usesIndependentPipelines: Boolean
            get() = bound.any { it.route == Route.INDEPENDENT_PIPELINE }
        /**
         * The profile the shared encoder is really prepared with.
         *
         * When degraded this is the profile the device CAN encode — the
         * first destination's — not the one each destination asked for.
         * Reporting the requested profile here would make the session lie
         * about the resolution it is sending.
         */
        val sharedProfile: DestinationProfile?
            get() = bound.firstOrNull { it.route == Route.SHARED_ENCODER }
                ?.let { it.degradedTo ?: it.profile }

        /** Dashboard line, honest about who shares. */
        fun describe(): String = bound.joinToString(" + ") { it.describe() }
    }

    /**
     * Route a session.
     *
     * @param capabilityProbe given a profile, true when the device reports
     *   that size+rate is encodable. Injected so the decision is testable
     *   without a device, and so the real caller can pass
     *   `EncoderCapabilityProbe.isComboSupported(...)`.
     */
    fun route(
        requested: List<Requested>,
        capabilityProbe: (DestinationProfile) -> Boolean = { true }
    ): Routed {
        if (requested.isEmpty()) {
            return Routed(emptyList(), Refusal.NoDestinations)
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

        // Group by the profile that would actually be encoded.
        //
        // There are exactly two orientations, and the same-layout check
        // below refuses two different encodings inside one orientation.
        // So this can produce at most two groups -- precisely the two
        // pipeline slots DualOutputPlan defines. No separate "too many
        // outputs" refusal is needed, and one would be unreachable code.
        val groups = mutableListOf<MutableList<Requested>>()
        for (item in requested) {
            val match = groups.firstOrNull { group ->
                DualOutputPlan.sameRendering(group.first().profile, item.profile)
            }
            if (match != null) match.add(item) else groups.add(mutableListOf(item))
        }

        // One layout owns one encoder: two different encodings cannot sit
        // on the same orientation.
        for ((orientation, inLayout) in requested.groupBy { it.profile.orientation }) {
            if (inLayout.size < 2) continue
            val first = inLayout.first()
            for (other in inLayout.drop(1)) {
                if (!DualOutputPlan.sameRendering(first.profile, other.profile)) {
                    return Routed(
                        emptyList(),
                        Refusal.SameLayoutConflict(first.label, other.label, orientation.name)
                    )
                }
            }
        }

        val bound = mutableListOf<Bound>()
        if (groups.size == 1) {
            // Everything agrees: the proven shared path. This is the
            // compatibility guarantee — a single destination, or several
            // that want the same output, never enter the new engine.
            for (item in groups.single()) {
                bound.add(Bound(item.destinationId, item.label, item.profile, Route.SHARED_ENCODER))
            }
            return Routed(bound, null)
        }

        // Several distinct outputs. Independence is ALL-OR-NOTHING.
        //
        // This is not a convenience: the two paths have different capture
        // owners. The independent engine owns the single VirtualDisplay;
        // the shared path hands capture to RootEncoder's ScreenSource.
        // Running some destinations on each would mean two owners of one
        // capture session, which is exactly what must never happen. So if
        // the device cannot encode EVERY distinct output, the whole
        // session uses the shared encoder and the degradation is reported
        // honestly rather than half-delivered.
        val supported = groups.all { group -> capabilityProbe(group.first().profile) }
        if (!supported) {
            val encoderProfile = groups.first().first().profile
            for (group in groups) {
                for (item in group) {
                    bound.add(
                        Bound(
                            item.destinationId,
                            item.label,
                            item.profile,
                            Route.SHARED_ENCODER,
                            degradedTo = encoderProfile
                        )
                    )
                }
            }
            return Routed(bound, null, degradation = Degradation.CapabilityFallback)
        }

        for (group in groups) {
            for (item in group) {
                bound.add(
                    Bound(item.destinationId, item.label, item.profile, Route.INDEPENDENT_PIPELINE)
                )
            }
        }
        return Routed(bound, null)
    }

    /**
     * The destinations that the independent engine must be given, one per
     * distinct independent output. Empty when the session runs shared.
     */
    fun independentOutputs(routed: Routed): List<Bound> {
        val out = mutableListOf<Bound>()
        for (item in routed.bound) {
            if (item.route != Route.INDEPENDENT_PIPELINE) continue
            if (out.none { DualOutputPlan.sameRendering(it.profile, item.profile) }) out.add(item)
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
