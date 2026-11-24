package com.jubersaleem.mobilegamingstreamer.destinations

/**
 * The session's decided output plan, encoded for the broadcast service.
 *
 * ## Why this is a codec and not a `putExtra(plan.describe())`
 *
 * Stage 0 finding: the previous build wrote `EXTRA_OUTPUT_PLAN` as a
 * human-readable sentence and the service never read it. It was a dead
 * extra — the service derived everything from three separate scalar
 * extras (`EXTRA_QUALITY`, `EXTRA_FPS`, `EXTRA_ORIENTATION`), so two
 * sources of truth existed and one of them was ignored.
 *
 * The service now consumes THIS payload and derives the encoder input
 * from it. The scalars remain as a fallback for callers that legitimately
 * do not have a plan (the capture-test path, adb launches, and any older
 * caller), but they are no longer authoritative when a plan is present.
 *
 * ## Wire shape (`v1`)
 *
 * Tab-separated, one record per line, first line is the version:
 *
 * ```
 * v1
 * youtube<TAB>1440p<TAB>60<TAB>LANDSCAPE<TAB>12000<TAB>3
 * default<TAB>1080p<TAB>60<TAB>PORTRAIT<TAB>6000<TAB>3
 * ```
 *
 * Fields per line, in order:
 * `destinationId, quality, fps, orientation, effectiveVideoBitrateKbps, fieldCount`
 *
 * Rules mirroring [DestinationProfileCodec]:
 * - tolerant decode: blank/garbage lines drop, a record with the wrong
 *   field count drops, an unparseable number drops that record;
 * - an unknown version decodes to `null` (caller falls back to scalars);
 * - a plan that ends up with no records decodes to `null`, never an
 *   empty plan — an empty plan must never be mistaken for "no outputs";
 * - no secrets: ids, resolutions, rates and bitrates only.
 *
 * Pure Kotlin with no Android dependencies, so the round-trip is unit
 * tested rather than observed on a device.
 */
object LiveOutputPlanCodec {
    private const val VERSION = "v1"
    private const val FIELDS = 6

    /** One destination as the service needs to see it. */
    data class Entry(
        val destinationId: String,
        val quality: String,
        val fps: Int,
        val orientation: String,
        val videoBitrateKbps: Int
    )

    /** Decoded plan: the entries plus which one drives the encoder. */
    data class Decoded(
        val entries: List<Entry>,
        /**
         * Index of the entry whose profile the shared encoder is being
         * prepared with. `0` today (one encoder, first destination
         * wins) — and this is exactly the field that becomes per-entry
         * when independent encoding lands.
         */
        val encoderEntryIndex: Int = 0
    ) {
        fun encoderEntry(): Entry = entries[encoderEntryIndex.coerceIn(0, entries.lastIndex)]
    }

    fun encode(plan: LiveOutputPlan): String {
        val lines = mutableListOf(VERSION)
        for ((label, profile) in plan.outputs) {
            // The label doubles as the destination id on the wire; the
            // service only needs it for status text and diagnostics.
            if (label.isBlank()) continue
            lines.add(
                listOf(
                    enc(label),
                    enc(profile.quality),
                    profile.fps.toString(),
                    profile.orientation.name,
                    profile.effectiveVideoBitrateKbps().toString(),
                    FIELDS.toString()
                ).joinToString("\t")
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
                // The trailing field count is a corruption guard: a
                // record truncated by an OS intent limit is dropped
                // instead of being half-read as a smaller profile.
                if (parts.size != FIELDS) continue
                if (parts[5].toIntOrNull() != FIELDS) continue
                val id = dec(parts[0]).trim()
                if (id.isEmpty()) continue
                val quality = dec(parts[1])
                val fps = parts[2].toIntOrNull() ?: continue
                val orientation = parts[3].trim().uppercase()
                val bitrate = parts[4].toIntOrNull() ?: continue
                entries.add(
                    Entry(
                        destinationId = id,
                        quality = quality,
                        fps = fps,
                        orientation = if (orientation == "PORTRAIT") "PORTRAIT" else "LANDSCAPE",
                        videoBitrateKbps = bitrate
                    )
                )
            }
            if (entries.isEmpty()) null else Decoded(entries)
        } catch (_: Exception) {
            null
        }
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
