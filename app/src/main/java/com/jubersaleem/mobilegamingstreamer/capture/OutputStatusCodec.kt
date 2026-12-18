package com.jubersaleem.mobilegamingstreamer.capture

import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderIdentity

/**
 * Bounded, versioned transport for output-status rows. It contains only a
 * provider enum and presentation telemetry; endpoint URLs, stream keys and
 * exception messages are sanitized before either encoding or decoding.
 *
 * With ten maximum rows the exact worst-case payload is 42,098 characters,
 * below the 64,000-character SharedPreferences/Broadcast guard.
 */
object OutputStatusCodec {
    const val MAX_ENCODED_CHARS = 64_000
    const val MAX_ROWS = 10
    const val MAX_LABEL_CHARS = 96
    const val MAX_DETAIL_CHARS = 4_043
    const val MAX_DISPLAY_LINE_CHARS = 8_192
    private const val MAX_LEGACY_SCAN_CHARS = 8_192
    private const val MAX_SCAN_CHARS = 8_192
    private const val VERSION = "os1"
    private const val HEADER = "$VERSION\t"

    /** Sanitize and cap one row before presentation or serialization. */
    fun bounded(status: OutputAggregate.OutputStatus): OutputAggregate.OutputStatus = status.copy(
        label = boundedText(status.label, MAX_LABEL_CHARS).ifBlank { "RTMP output" },
        detail = boundedText(status.detail, MAX_DETAIL_CHARS),
        bitrateBps = status.bitrateBps.coerceAtLeast(0L),
        reconnects = status.reconnects.coerceIn(0, 99)
    )

    /** Safe diagnostic summary for generated data-class representations. */
    fun safeSummary(status: OutputAggregate.OutputStatus): String {
        val safe = bounded(status)
        return "${safe.label} ${safe.state.name} provider=${safe.providerIdentity.name}"
    }

    /** Return null rather than emitting an oversized or over-row-limit wire value. */
    fun encode(rows: List<OutputAggregate.OutputStatus>): String? {
        if (rows.size > MAX_ROWS) return null
        val builder = StringBuilder(HEADER.length + 4 + rows.size * 128)
        builder.append(HEADER).append(rows.size).append('\n')
        for (raw in rows) {
            val row = bounded(raw)
            builder.append(row.providerIdentity.name).append('\t')
                .append(row.state.name).append('\t')
                .append(row.bitrateBps).append('\t')
                .append(row.health.name).append('\t')
                .append(row.reconnects).append('\t')
                .append(row.label.length).append(':').append(row.label).append('\t')
                .append(row.detail.length).append(':').append(row.detail).append('\n')
            if (builder.length > MAX_ENCODED_CHARS) return null
        }
        // Marks a complete last row; truncated payloads cannot parse as success.
        builder.append('\n')
        if (builder.length > MAX_ENCODED_CHARS) return null
        return builder.toString()
    }

    /** Validate the whole wire format before materializing any output rows. */
    fun decode(raw: String?): List<OutputAggregate.OutputStatus>? {
        if (raw == null || raw.length !in (HEADER.length + 3)..MAX_ENCODED_CHARS ||
            !raw.startsWith(HEADER)) return null
        return try {
            val headerEnd = raw.indexOf('\n', HEADER.length)
            if (headerEnd < 0 || headerEnd - HEADER.length > 2) return null
            val count = raw.substring(HEADER.length, headerEnd).toIntOrNull()
                ?.takeIf { it in 0..MAX_ROWS } ?: return null
            val cursor = Cursor(raw, headerEnd + 1)
            val result = ArrayList<OutputAggregate.OutputStatus>(count)
            repeat(count) {
                val provider = cursor.token()?.let { token ->
                    RtmpProviderIdentity.values().firstOrNull { it.name == token }
                } ?: return null
                val state = cursor.token()?.let { token ->
                    OutputAggregate.OutputState.values().firstOrNull { it.name == token }
                } ?: return null
                val bitrate = cursor.token()?.toLongOrNull()?.takeIf { it >= 0L } ?: return null
                val health = cursor.token()?.let { token ->
                    StreamHealth.values().firstOrNull { it.name == token }
                } ?: return null
                val reconnects = cursor.token()?.toIntOrNull()?.takeIf { it in 0..99 } ?: return null
                val label = cursor.field(MAX_LABEL_CHARS) ?: return null
                if (!cursor.consume('\t')) return null
                val detail = cursor.field(MAX_DETAIL_CHARS) ?: return null
                if (!cursor.consume('\n')) return null
                result += bounded(OutputAggregate.OutputStatus(
                    label = label,
                    state = state,
                    bitrateBps = bitrate,
                    health = health,
                    reconnects = reconnects,
                    detail = detail,
                    providerIdentity = provider
                ))
            }
            if (!cursor.consume('\n') || !cursor.isAtEnd()) return null
            result
        } catch (_: RuntimeException) {
            null
        }
    }

    /** Prefer the validated row codec; sanitize a legacy line only if no codec was supplied. */
    fun displayLine(wire: String?, legacyLine: String? = null): String {
        if (wire != null) {
            val rows = decode(wire) ?: return ""
            return rows.joinToString("  •  ") { OutputAggregate.describe(it) }
                .take(MAX_DISPLAY_LINE_CHARS)
        }
        val redacted = sanitizeDiagnosticText(legacyLine.orEmpty().take(MAX_LEGACY_SCAN_CHARS))
        return buildString(minOf(redacted.length, MAX_DISPLAY_LINE_CHARS)) {
            for (char in redacted) {
                if (length >= MAX_DISPLAY_LINE_CHARS) break
                append(if (char.isISOControl()) ' ' else char)
            }
        }.trim()
    }

    private fun boundedText(raw: String, maxChars: Int): String {
        val redacted = sanitizeDiagnosticText(raw.take(MAX_SCAN_CHARS))
        return buildString(minOf(redacted.length, maxChars)) {
            for (char in redacted) {
                if (length >= maxChars) break
                append(if (char.isISOControl()) ' ' else char)
            }
        }.trim()
    }

    private class Cursor(private val raw: String, private var index: Int) {
        fun token(): String? {
            if (index >= raw.length) return null
            val end = raw.indexOf('\t', index)
            if (end < index || end - index > 32) return null
            val token = raw.substring(index, end)
            index = end + 1
            return token
        }

        fun field(maxChars: Int): String? {
            if (index >= raw.length) return null
            val colon = raw.indexOf(':', index)
            if (colon < index || colon - index > 5) return null
            val length = raw.substring(index, colon).toIntOrNull()?.takeIf { it in 0..maxChars } ?: return null
            val start = colon + 1
            val end = start + length
            if (end < start || end > raw.length) return null
            index = end
            return raw.substring(start, end)
        }

        fun consume(expected: Char): Boolean {
            if (index >= raw.length || raw[index] != expected) return false
            index++
            return true
        }

        fun isAtEnd(): Boolean = index == raw.length
    }
}
