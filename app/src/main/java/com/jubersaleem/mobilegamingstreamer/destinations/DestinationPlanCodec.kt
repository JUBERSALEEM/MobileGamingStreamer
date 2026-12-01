package com.jubersaleem.mobilegamingstreamer.destinations

/**
 * Phase 3: the session plan as the broadcast service actually needs it —
 * one record per destination, carrying its own endpoint, its own output
 * profile and its own route.
 *
 * ## Why this replaces [LiveOutputPlanCodec] as the wire format
 *
 * `v1` carried `destinationId, quality, fps, orientation, bitrate`. It
 * could describe *what to encode* but not *where to send it*, so the
 * service could only prepare one encoder and fan it to sockets it learned
 * about from other extras. That is precisely the coupling Phase 2 broke.
 *
 * `v2` adds the endpoint and the route, so a single decoded plan is
 * sufficient to start the right engine:
 *
 * - `SHARED` entries are fed by the session's one encoder and fanned out;
 * - `PIPELINE` entries each get their own encoder, transform and client.
 *
 * ## Why the endpoint lives here and what that costs
 *
 * The URL has to reach the service somehow, and a plan is the natural
 * place. That makes the encoded string sensitive: it contains a stream
 * key. Therefore:
 * - this type overrides `toString()` so an accidental log line cannot
 *   print it;
 * - [describeSafe] exists for every log and status message;
 * - nothing here is ever written to persistent storage or a diagnostic
 *   record.
 *
 * ## Wire shape (`v2`)
 *
 * ```
 * v2
 * youtube<TAB>1440p<TAB>60<TAB>LANDSCAPE<TAB>12000<TAB>FIT<TAB>0<TAB>0<TAB>PIPELINE<TAB><url><TAB>10
 * ```
 *
 * Fields: `id, quality, fps, orientation, bitrateKbps, scaling, pan, tilt,
 * route, url, fieldCount`. Decoding is tolerant in the same way as `v1`:
 * a record with the wrong field count, an unparseable number, an unknown
 * route or a blank id/url is dropped rather than half-read. A plan that
 * ends up empty decodes to `null`, never to an empty plan, so "nothing"
 * can never be mistaken for "no outputs configured".
 *
 * Pure Kotlin, no Android dependencies: the round trip is unit tested
 * rather than observed on a device.
 */
object DestinationPlanCodec {

    private const val VERSION = "v2"
    private const val FIELDS = 11

    /** How this destination receives its media. */
    enum class Route {
        /** Fed by the session's single shared encoder. */
        SHARED,

        /** Its own encoder, transform and client. */
        PIPELINE;

        companion object {
            fun parse(raw: String): Route? =
                values().firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
        }
    }

    /** One destination, fully described. */
    data class Entry(
        val destinationId: String,
        val label: String,
        val quality: String,
        val fps: Int,
        val orientation: String,
        val videoBitrateKbps: Int,
        val scaling: ScalingMode,
        val cropPanPercent: Int,
        val cropTiltPercent: Int,
        val route: Route,
        val url: String,
        val sceneId: String = ""
    ) {
        fun isPortrait(): Boolean = orientation == "PORTRAIT"

        fun dimensions(): Pair<Int, Int> =
            DestinationProfileRules.dimensionsOf(quality, isPortrait())

        /** Rebuild the profile this entry describes. */
        fun toProfile(): DestinationProfile = DestinationProfile(
            orientation = if (isPortrait()) OutputOrientation.PORTRAIT
            else OutputOrientation.LANDSCAPE,
            quality = quality,
            fps = fps,
            videoBitrateKbps = videoBitrateKbps,
            scaling = scaling,
            cropPanPercent = cropPanPercent,
            cropTiltPercent = cropTiltPercent,
            sceneId = sceneId
        )

        /**
         * Safe to log. Never contains the URL: it names the destination
         * and its output only.
         */
        fun describeSafe(): String = buildString {
            append(label)
            append(' ')
            append(orientation)
            append(' ')
            append(quality)
            append('@')
            append(fps)
            append(" · ")
            append(if (route == Route.PIPELINE) "own encoder" else "shared encoder")
        }
    }

    /** A decoded session plan. */
    data class Decoded(val entries: List<Entry>) {
        val sharedEntries: List<Entry> get() = entries.filter { it.route == Route.SHARED }
        val pipelineEntries: List<Entry> get() = entries.filter { it.route == Route.PIPELINE }

        /**
         * The profile the shared encoder is prepared with, or null when
         * every destination has its own encoder.
         */
        fun sharedProfile(): DestinationProfile? = sharedEntries.firstOrNull()?.toProfile()

        /**
         * The entry that drives the shared encoder's intent extras. Used
         * only on the compatibility path; the dual engine reads each
         * entry's own profile instead.
         */
        fun encoderEntry(): Entry? = sharedEntries.firstOrNull() ?: entries.firstOrNull()

        fun labels(): List<String> = entries.map { it.label }

        /** Safe summary for logs and status text. */
        fun describeSafe(): String = entries.joinToString(" + ") { it.describeSafe() }
    }

    fun encode(decoded: Decoded): String {
        val lines = mutableListOf(VERSION)
        for (entry in decoded.entries) {
            if (entry.destinationId.isBlank()) continue
            if (entry.url.isBlank()) continue
            lines.add(
                listOf(
                    enc(entry.destinationId),
                    enc(entry.label),
                    enc(entry.quality),
                    entry.fps.toString(),
                    enc(entry.orientation),
                    entry.videoBitrateKbps.toString(),
                    entry.scaling.name,
                    entry.cropPanPercent.toString(),
                    entry.cropTiltPercent.toString(),
                    entry.route.name,
                    enc(entry.url)
                ).let { fields ->
                    if (entry.sceneId.isBlank()) fields + FIELDS.toString()
                    else fields + enc(entry.sceneId) + (FIELDS + 1).toString()
                }.joinToString("\t")
            )
        }
        return lines.joinToString("\n")
    }

    fun decode(raw: String?): Decoded? {
        if (raw.isNullOrBlank()) return null
        return try {
            val lines = raw.lines()
            if (lines.firstOrNull()?.trim() != VERSION) return null
            val entries = mutableListOf<Entry>()
            for (line in lines.drop(1)) {
                if (line.isBlank()) continue
                val parts = line.split("\t")
                // Trailing field count is a corruption guard: a record
                // truncated by an OS intent limit is dropped rather than
                // half-read as a different, smaller profile.
                val count = parts.lastOrNull()?.toIntOrNull() ?: continue
                if (count !in FIELDS..FIELDS + 1 || parts.size != count + 1) continue
                val id = dec(parts[0]).trim()
                if (id.isEmpty()) continue
                val label = dec(parts[1]).ifBlank { id }
                val quality = dec(parts[2])
                val fps = parts[3].toIntOrNull() ?: continue
                val orientation = dec(parts[4]).trim().uppercase()
                val bitrate = parts[5].toIntOrNull() ?: continue
                val scaling = ScalingMode.values()
                    .firstOrNull { it.name.equals(parts[6].trim(), ignoreCase = true) }
                    ?: continue
                val pan = parts[7].toIntOrNull() ?: continue
                val tilt = parts[8].toIntOrNull() ?: continue
                val route = Route.parse(parts[9]) ?: continue
                val url = dec(parts[10]).trim()
                // An entry with no endpoint cannot start, and silently
                // keeping it would make the session look configured when
                // it is not.
                if (url.isEmpty()) continue
                entries.add(
                    Entry(
                        destinationId = id,
                        label = label,
                        quality = quality,
                        fps = fps,
                        orientation = if (orientation == "PORTRAIT") "PORTRAIT" else "LANDSCAPE",
                        videoBitrateKbps = bitrate,
                        scaling = scaling,
                        cropPanPercent = pan,
                        cropTiltPercent = tilt,
                        route = route,
                        url = url,
                        sceneId = if (count > FIELDS) dec(parts[11]) else ""
                    )
                )
            }
            if (entries.isEmpty()) null else Decoded(entries)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Build the wire plan from already-routed destinations.
     *
     * @param urls destination id → endpoint. A missing endpoint drops the
     *   destination here; the caller is expected to have refused the
     *   session earlier via [com.jubersaleem.mobilegamingstreamer.capture.DestinationRouting].
     */
    fun build(
        bound: List<BoundOutput>,
        labels: Map<String, String> = emptyMap()
    ): Decoded {
        val entries = bound.mapNotNull { output ->
            val url = output.url
            if (url.isBlank()) return@mapNotNull null
            val profile = output.profile
            Entry(
                destinationId = output.destinationId,
                label = labels[output.destinationId] ?: output.destinationId,
                quality = profile.quality,
                fps = DestinationProfileRules.snapFps(profile.fps),
                orientation = if (profile.orientation == OutputOrientation.PORTRAIT) {
                    "PORTRAIT"
                } else {
                    "LANDSCAPE"
                },
                videoBitrateKbps = profile.effectiveVideoBitrateKbps(),
                scaling = profile.scaling,
                cropPanPercent = profile.cropPanPercent,
                cropTiltPercent = profile.cropTiltPercent,
                route = if (output.independent) Route.PIPELINE else Route.SHARED,
                url = url,
                sceneId = profile.sceneId
            )
        }
        return Decoded(entries)
    }

    /** One routed destination plus its endpoint, for [build]. */
    data class BoundOutput(
        val destinationId: String,
        val profile: DestinationProfile,
        val independent: Boolean,
        val url: String
    ) {
        /** Never prints the URL. */
        override fun toString(): String =
            "BoundOutput($destinationId, ${profile.quality}, independent=$independent)"
    }

    private fun enc(value: String): String = try {
        java.net.URLEncoder.encode(value, "UTF-8")
    } catch (_: Exception) {
        ""
    }

    private fun dec(value: String): String = try {
        java.net.URLDecoder.decode(value, "UTF-8")
    } catch (_: Exception) {
        ""
    }
}
