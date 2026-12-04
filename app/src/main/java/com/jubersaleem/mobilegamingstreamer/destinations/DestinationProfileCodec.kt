package com.jubersaleem.mobilegamingstreamer.destinations

/**
 * Versioned prefs codec for per-destination profiles.
 *
 * Wire shape (`v1`, one record per line, stable destination id first):
 *
 * ```
 * v1
 * youtube	LANDSCAPE	1440p	60	0	avc		 aac	128	48000	stereo	FIT	0	0
 * default	PORTRAIT	1080p	60	0	avc		aac	128	48000	stereo	FILL	0	0
 * ```
 *
 * Rules, matching the existing [CustomDestinationCodec] conventions:
 * - tolerant: blank/garbage lines drop; an invalid full record uses safe
 *   defaults without changing its explicitly stored orientation/scaling;
 * - unknown version → empty (caller falls back to defaults, never
 *   throws, never loses the other prefs keys);
 * - no secrets: a profile never holds a key, so this codec cannot leak
 *   one, and it never reads the vault.
 */
object DestinationProfileCodec {
    private const val VERSION = "v1"
    const val PREFS_KEY = "destination_profiles_v1"

    private const val FIELDS = 14

    fun encode(profiles: Map<String, DestinationProfile>): String {
        val lines = mutableListOf(VERSION)
        // Stable order so the stored blob is diffable/testable.
        for (id in profiles.keys.sorted()) {
            if (id.isBlank()) continue
            val p = profiles.getValue(id)
            lines.add(
                listOf(
                    enc(id),
                    p.orientation.name,
                    enc(p.quality),
                    p.fps.toString(),
                    p.videoBitrateKbps.toString(),
                    enc(p.videoCodec),
                    enc(p.encoderName),
                    enc(p.audioCodec),
                    p.audioBitrateKbps.toString(),
                    p.audioSampleRate.toString(),
                    if (p.audioStereo) "stereo" else "mono",
                    p.scaling.name,
                    p.cropPanPercent.toString(),
                    p.cropTiltPercent.toString()
                ).let { fields -> if (p.sceneId.isBlank()) fields else fields + enc(p.sceneId) }.joinToString("\t")
            )
        }
        return lines.joinToString("\n")
    }

    fun decode(raw: String?): Map<String, DestinationProfile> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val lines = raw.lines()
            if (lines.firstOrNull()?.trim() != VERSION) return emptyMap()
            val out = linkedMapOf<String, DestinationProfile>()
            for (line in lines.drop(1)) {
                if (line.isBlank()) continue
                val parts = line.split("\t")
                if (parts.size !in FIELDS..FIELDS + 1) continue
                val id = dec(parts[0]).trim()
                if (id.isEmpty()) continue
                val profile = DestinationProfile(
                    orientation = enumOr(parts[1], OutputOrientation.LANDSCAPE),
                    quality = dec(parts[2]),
                    fps = parts[3].toIntOrNull() ?: DestinationProfileRules.DEFAULT_FPS,
                    videoBitrateKbps = parts[4].toIntOrNull() ?: 0,
                    videoCodec = dec(parts[5]),
                    encoderName = dec(parts[6]),
                    audioCodec = dec(parts[7]),
                    audioBitrateKbps = parts[8].toIntOrNull()
                        ?: DestinationProfileRules.DEFAULT_AUDIO_KBPS,
                    audioSampleRate = parts[9].toIntOrNull()
                        ?: DestinationProfileRules.DEFAULT_SAMPLE_RATE,
                    audioStereo = parts[10] != "mono",
                    scaling = enumOr(parts[11], ScalingMode.FIT),
                    cropPanPercent = parts[12].toIntOrNull() ?: 0,
                    cropTiltPercent = parts[13].toIntOrNull() ?: 0,
                    sceneId = parts.getOrNull(14)?.let(::dec).orEmpty()
                )
                // Repair unsupported legacy settings without converting a real
                // portrait selection to the constructor's LANDSCAPE default.
                // Orientation/scaling are independent of codec/audio validity.
                out[id] = if (profile.valid) profile else DestinationProfile(
                    orientation = profile.orientation,
                    scaling = profile.scaling,
                    cropPanPercent = profile.cropPanPercent.coerceIn(-100, 100),
                    cropTiltPercent = profile.cropTiltPercent.coerceIn(-100, 100),
                    sceneId = profile.sceneId
                )
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /**
     * Seed a destination's profile from the legacy single session
     * settings, so an existing user keeps the output they had before
     * per-destination profiles existed. Never overwrites a stored
     * profile (an id that is already present is returned unchanged).
     */
    fun migrateLegacySession(
        stored: Map<String, DestinationProfile>,
        id: String,
        quality: String,
        fps: Int,
        landscape: Boolean
    ): Map<String, DestinationProfile> {
        if (id.isBlank() || stored.containsKey(id)) return stored
        val seeded = DestinationProfile(
            orientation = if (landscape) OutputOrientation.LANDSCAPE else OutputOrientation.PORTRAIT,
            quality = if (quality in DestinationProfileRules.QUALITIES) {
                quality
            } else {
                DestinationProfileRules.DEFAULT_QUALITY
            },
            fps = DestinationProfileRules.snapFps(fps)
        )
        return stored + (id to seeded)
    }

    /**
     * Save (or replace) exactly one destination's profile.
     *
     * This is what the per-destination editor writes: one destination,
     * one profile, every other destination untouched. It is the
     * counterpart to [decode] + [encode] that the UI previously lacked
     * entirely (nothing in `app/src/main` ever called `encode`).
     *
     * An invalid profile is REFUSED here rather than stored: a profile
     * that the encoder gate would later reject must not survive a
     * restart looking saved.
     */
    fun put(
        stored: Map<String, DestinationProfile>,
        id: String,
        profile: DestinationProfile
    ): Map<String, DestinationProfile> {
        if (id.isBlank()) return stored
        if (!profile.valid) return stored
        return stored + (id to profile)
    }

    /**
     * Remove one destination's saved profile (used when a custom
     * destination is deleted, so a recycled id cannot inherit a stale
     * profile). Unknown ids leave the map alone.
     */
    fun remove(stored: Map<String, DestinationProfile>, id: String): Map<String, DestinationProfile> {
        if (!stored.containsKey(id)) return stored
        return stored - id
    }

    /**
     * Drop saved profiles whose destination no longer exists, keeping
     * YouTube's always. Prevents unbounded growth and stale inheritance.
     */
    fun retainOnly(
        stored: Map<String, DestinationProfile>,
        liveIds: Set<String>
    ): Map<String, DestinationProfile> =
        stored.filterKeys { it in liveIds || it == CustomDestinationPolicy.YOUTUBE_ID }

    /**
     * The profile a destination will really be edited from: the stored
     * one when present, else the current global session settings posed
     * as a starting point. Never mutates `stored`.
     */
    fun profileOrDefault(
        stored: Map<String, DestinationProfile>,
        id: String,
        quality: String,
        fps: Int,
        landscape: Boolean
    ): DestinationProfile =
        stored[id] ?: DestinationProfile(
            orientation = if (landscape) OutputOrientation.LANDSCAPE else OutputOrientation.PORTRAIT,
            quality = if (quality in DestinationProfileRules.QUALITIES) {
                quality
            } else {
                DestinationProfileRules.DEFAULT_QUALITY
            },
            fps = DestinationProfileRules.snapFps(fps)
        )

    private inline fun <reified T : Enum<T>> enumOr(raw: String, fallback: T): T =
        try {
            enumValueOf<T>(raw.trim())
        } catch (_: Exception) {
            fallback
        }

    private fun enc(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8")

    private fun dec(value: String): String =
        try {
            java.net.URLDecoder.decode(value, "UTF-8")
        } catch (_: Exception) {
            ""
        }
}
