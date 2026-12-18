package com.jubersaleem.mobilegamingstreamer.destinations

import com.jubersaleem.mobilegamingstreamer.StreamUrlValidator

/**
 * Sensitive in-memory destination handoff. v3 carries every selected media
 * field, an output count, and strict record lengths. A malformed or truncated
 * v3 plan is rejected as a whole rather than silently dropping a destination.
 * v2 can still be decoded for legacy inspection, but is marked incomplete;
 * reviewed production startup must not execute it. Never log encoded plans.
 */
object DestinationPlanCodec {

    const val MAX_OUTPUTS = CustomDestinationPolicy.MAX_DESTINATIONS + 2
    const val MAX_ENCODED_CHARS = 64_000
    const val MAX_ENDPOINT_CHARS = 8_200
    const val MAX_LABEL_CHARS = 96
    private const val MAX_ID_CHARS = 128
    private const val MAX_SCENE_ID_CHARS = 256
    private const val MAX_ENCODER_NAME_CHARS = 256
    private const val VERSION = "v3"
    private const val LEGACY_VERSION = "v2"
    private const val FIELDS = 11
    private const val COMPLETE_FIELDS = 18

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
        val sceneId: String = "",
        val videoCodec: String = VideoCodecs.AVC,
        val encoderName: String = "",
        val audioCodec: String = AudioCodecs.AAC,
        val audioBitrateKbps: Int = DestinationProfileRules.DEFAULT_AUDIO_KBPS,
        val audioSampleRate: Int = DestinationProfileRules.DEFAULT_SAMPLE_RATE,
        val audioStereo: Boolean = true
    ) {
        override fun toString(): String = describeSafe()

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
            videoCodec = videoCodec,
            encoderName = encoderName,
            audioCodec = audioCodec,
            audioBitrateKbps = audioBitrateKbps,
            audioSampleRate = audioSampleRate,
            audioStereo = audioStereo,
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
    data class Decoded(val entries: List<Entry>, val completeConfiguration: Boolean = true) {
        override fun toString(): String = describeSafe()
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
        require(decoded.completeConfiguration && decoded.entries.isNotEmpty())
        require(decoded.entries.size <= MAX_OUTPUTS)
        require(decoded.entries.map { it.destinationId }.distinct().size == decoded.entries.size)
        require(decoded.entries.all(::isSafeEntry)) {
            "Destination plan contains an invalid or over-limit field"
        }
        val lines = mutableListOf("$VERSION\t${decoded.entries.size}")
        for (entry in decoded.entries) {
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
                    enc(entry.url), enc(entry.sceneId), enc(entry.videoCodec),
                    enc(entry.encoderName), enc(entry.audioCodec),
                    entry.audioBitrateKbps.toString(), entry.audioSampleRate.toString(),
                    if (entry.audioStereo) "stereo" else "mono", COMPLETE_FIELDS.toString()
                ).joinToString("\t")
            )
        }
        val wire = lines.joinToString("\n")
        require(wire.length <= MAX_ENCODED_CHARS) {
            "Destination plan exceeds the $MAX_ENCODED_CHARS-character handoff limit"
        }
        return wire
    }

    fun decode(raw: String?): Decoded? {
        if (raw.isNullOrBlank() || raw.length > MAX_ENCODED_CHARS) return null
        return try {
            val lines = raw.lines()
            val header = lines.firstOrNull()?.split("\t") ?: return null
            val complete = header.firstOrNull() == VERSION
            val expected = if (complete) {
                if (header.size != 2) return null
                header[1].toIntOrNull()?.takeIf { it in 1..MAX_OUTPUTS } ?: return null
            } else {
                if (header.size != 1 || header[0] != LEGACY_VERSION) return null
                null
            }
            val entries = mutableListOf<Entry>()
            for (line in lines.drop(1)) {
                if (line.isBlank()) continue
                if (entries.size >= MAX_OUTPUTS) return null
                val parts = line.split("\t")
                // Trailing field count is a corruption guard: a record
                // truncated by an OS intent limit is dropped rather than
                // half-read as a different, smaller profile.
                val count = parts.lastOrNull()?.toIntOrNull() ?: continue
                if ((if (complete) count != COMPLETE_FIELDS else count !in FIELDS..FIELDS + 1) || parts.size != count + 1) continue
                val id = dec(parts[0]).trim()
                if (id.isEmpty()) continue
                val label = dec(parts[1]).ifBlank { id }
                val quality = dec(parts[2])
                val fps = parts[3].toIntOrNull() ?: continue
                val orientation = dec(parts[4]).trim().uppercase()
                if (orientation != "PORTRAIT" && orientation != "LANDSCAPE") continue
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
                val channels = if (complete) parts[17] else "stereo"
                if (channels != "stereo" && channels != "mono") continue
                val audioBitrate = if (complete) parts[15].toIntOrNull() ?: continue else DestinationProfileRules.DEFAULT_AUDIO_KBPS
                val audioRate = if (complete) parts[16].toIntOrNull() ?: continue else DestinationProfileRules.DEFAULT_SAMPLE_RATE
                val entry = Entry(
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
                    sceneId = if (count > FIELDS) dec(parts[11]) else "",
                    videoCodec = if (complete) dec(parts[12]) else VideoCodecs.AVC,
                    encoderName = if (complete) dec(parts[13]) else "",
                    audioCodec = if (complete) dec(parts[14]) else AudioCodecs.AAC,
                    audioBitrateKbps = audioBitrate,
                    audioSampleRate = audioRate,
                    audioStereo = channels == "stereo"
                )
                if (!isSafeEntry(entry)) return null
                entries.add(entry)
            }
            if (entries.isEmpty() || (complete && (entries.size != expected || entries.map { it.destinationId }.distinct().size != entries.size))) null
            else Decoded(entries, complete)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Check that the plan's ordered endpoint rows are exactly the endpoints
     * the service will receive through legacy scalar extras. Extras represent
     * outputs #3+, so they cannot exist without a secondary output.
     */
    fun matchesScalarEndpoints(
        plan: Decoded,
        primaryUrl: String?,
        secondaryUrl: String?,
        extraUrls: List<String>
    ): Boolean {
        if (!plan.completeConfiguration || extraUrls.size > MAX_OUTPUTS - 2 ||
            primaryUrl == null || primaryUrl.length > MAX_ENDPOINT_CHARS ||
            (secondaryUrl?.length ?: 0) > MAX_ENDPOINT_CHARS ||
            extraUrls.any { it.length > MAX_ENDPOINT_CHARS }) return false
        val primary = primaryUrl.trim()
        if (!isValidEndpoint(primary)) return false
        val secondary = secondaryUrl?.trim().orEmpty()
        if (secondary.isBlank() && extraUrls.isNotEmpty()) return false
        if (secondary.isNotBlank() && !isValidEndpoint(secondary)) return false
        val extras = extraUrls.map { it.trim() }
        if (extras.any { !isValidEndpoint(it) }) return false
        val ordered = buildList {
            add(primary)
            if (secondary.isNotBlank()) add(secondary)
            addAll(extras)
        }
        return ordered.size <= MAX_OUTPUTS && plan.entries.map { it.url } == ordered
    }

    /**
     * Build the wire plan from already-routed destinations.
     *
     * @param urls destination id → endpoint. A missing endpoint drops the
     *   destination is refused, never silently omitted.
     */
    fun build(
        bound: List<BoundOutput>,
        labels: Map<String, String> = emptyMap()
    ): Decoded {
        require(bound.isNotEmpty() && bound.size <= MAX_OUTPUTS)
        require(bound.all {
            it.destinationId.isNotBlank() && it.url.length <= MAX_ENDPOINT_CHARS &&
                isValidEndpoint(it.url.trim())
        })
        require(bound.map { it.destinationId }.distinct().size == bound.size)
        val entries = bound.map { output ->
            val url = output.url
            val profile = output.profile
            require(profile.fps == 30 || profile.fps == 60)
            Entry(
                destinationId = output.destinationId,
                label = labels[output.destinationId] ?: output.destinationId,
                quality = profile.quality,
                fps = profile.fps,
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
                url = url.trim(),
                sceneId = profile.sceneId,
                videoCodec = profile.videoCodec,
                encoderName = profile.encoderName,
                audioCodec = profile.audioCodec,
                audioBitrateKbps = profile.audioBitrateKbps,
                audioSampleRate = profile.audioSampleRate,
                audioStereo = profile.audioStereo
            )
        }
        require(entries.all(::isSafeEntry)) {
            "Destination plan contains an invalid or over-limit field"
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

    private fun isValidEndpoint(raw: String): Boolean =
        raw.isNotEmpty() && raw.length <= MAX_ENDPOINT_CHARS &&
            raw == raw.trim() && StreamUrlValidator.isValidRtmpServerUrl(raw)

    private fun isSafeEntry(entry: Entry): Boolean {
        val profile = entry.toProfile()
        return entry.destinationId.isNotBlank() && safeText(entry.destinationId, MAX_ID_CHARS) &&
            safeText(entry.label, MAX_LABEL_CHARS) &&
            entry.quality in DestinationProfileRules.QUALITIES &&
            entry.fps in setOf(30, 60) &&
            entry.orientation in setOf("PORTRAIT", "LANDSCAPE") &&
            entry.videoBitrateKbps in DestinationProfileRules.MIN_VIDEO_KBPS..DestinationProfileRules.MAX_VIDEO_KBPS &&
            entry.cropPanPercent in -100..100 && entry.cropTiltPercent in -100..100 &&
            entry.sceneId.length <= MAX_SCENE_ID_CHARS && safeText(entry.sceneId, MAX_SCENE_ID_CHARS) &&
            entry.encoderName.length <= MAX_ENCODER_NAME_CHARS && safeText(entry.encoderName, MAX_ENCODER_NAME_CHARS) &&
            safeText(entry.videoCodec, 32) && safeText(entry.audioCodec, 32) &&
            DestinationProfileRules.validate(profile) == null &&
            isValidEndpoint(entry.url)
    }

    private fun safeText(value: String, maxChars: Int): Boolean =
        value.length <= maxChars && value.none { it.isISOControl() }

    private fun enc(value: String): String = try {
        java.net.URLEncoder.encode(value, "UTF-8")
    } catch (_: Exception) {
        ""
    }

    private fun dec(value: String): String = java.net.URLDecoder.decode(value, "UTF-8")
}
