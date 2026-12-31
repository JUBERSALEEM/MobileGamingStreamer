package com.jubersaleem.mobilegamingstreamer.diagnostics

/**
 * Pure core of the no-PC crash reporter: breadcrumb ring, report
 * formatting, and secret redaction. No Android imports — the
 * harness pins every rule below; the Android shell
 * ([CrashCapture]) only gathers device truth and calls in.
 *
 * Redaction contract: a crash report may name WHAT failed and
 * WHERE, but must never carry publish URLs, stream keys, OAuth
 * tokens, or chat content. Every line passes through [redact].
 */
object CrashBreadcrumbs {
    /** Ring size: enough to see the road to the crash, small to store. */
    const val MAX_EVENTS = 30

    /** One event is a short tag line, never a payload. */
    const val MAX_EVENT_CHARS = 160

    /** Append [event] to the ring (pure; oldest drops past the cap). */
    fun append(stored: List<String>, event: String): List<String> {
        val clean = CrashReportFormat.redact(event.trim()).take(MAX_EVENT_CHARS)
        if (clean.isEmpty()) return stored.takeLast(MAX_EVENTS)
        return (stored.map { CrashReportFormat.redact(it).take(MAX_EVENT_CHARS) } + clean).takeLast(MAX_EVENTS)
    }

    /** One redacted event per line. */
    fun encode(events: List<String>): String {
        return events.map { CrashReportFormat.redact(it.trim()).take(MAX_EVENT_CHARS) }.filter { it.isNotEmpty() }.takeLast(MAX_EVENTS)
            .joinToString("\n")
    }

    /** Tolerant decode (blank/garbage in, clean ring out, never throws). */
    fun decode(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            raw.lines().map { CrashReportFormat.redact(it.trim()).take(MAX_EVENT_CHARS) }.filter { it.isNotEmpty() }.takeLast(MAX_EVENTS)
        } catch (_: Exception) {
            emptyList()
        }
    }
}

/** Pure crash-report formatting + redaction (never throws). */
object CrashReportFormat {
    /** Stack cap: the app frames that matter fit; system spam doesn't. */
    const val MAX_STACK_FRAMES = 60

    /** Cause-chain cap (deep wrapper chains truncate). */
    const val MAX_CAUSES = 5

    /** One line never exceeds this (paste-friendly, storage-safe). */
    const val MAX_LINE_CHARS = 300

    private val rtmpUrl = Regex("(?i)rtmp(?:s|ts|t)?://[^\\s\"']+")
    private val bearer = Regex("(?i)Bearer\\s+[A-Za-z0-9\\-._~+/=]+")
    private val credentialHeader = Regex(
        "(?i)(^|[ \\t,;])((?:proxy-)?authorization|cookie|set-cookie|x-[\\w-]*(?:key|token|secret|auth|credential))\\s*:\\s*[^\\r\\n]*"
    )
    private val streamNameJson = Regex("(?i)\"streamName\"\\s*:\\s*\"[^\"]*\"")
    private val keyEquals = Regex(
        """(?i)\b(streamKey|stream_key|secret|password|passwd|access_token|refresh_token|id_token|token|client_secret|[\w-]*key|signature|sig|auth|credentials?|session(?:[-_]?id|[-_]?token))["']?\s*[:=]\s*(?!<redacted>)("[^"]*"|'[^']*'|[^\s,;)\]]+)"""
    )
    private val httpUrl = Regex("""(?i)https?://[^\s"']+""")

    /**
     * Strip secret-shaped content from one line: publish URLs
     * (including tunneled RTMP schemes), bearer tokens, credential
     * headers, and key/signature/session assignments. Ordinary text
     * (class names, messages, file lines) passes through unchanged.
     * Never throws.
     */
    fun redact(line: String): String {
        return try {
            var clean = line
            clean = rtmpUrl.replace(clean) { match ->
                match.value.substringBefore("://") + "://<redacted>"
            }
            clean = httpUrl.replace(clean, "https://<redacted>")
            clean = credentialHeader.replace(clean) { match ->
                match.groupValues[1] + match.groupValues[2] + ": <redacted>"
            }
            clean = bearer.replace(clean, "Bearer <redacted>")
            clean = streamNameJson.replace(clean, "\"streamName\":\"<redacted>\"")
            clean = keyEquals.replace(clean) { match ->
                match.groupValues[1] + "=<redacted>"
            }
            if (clean.length > MAX_LINE_CHARS) clean.take(MAX_LINE_CHARS) + "…" else clean
        } catch (_: Exception) {
            "<unprintable line>"
        }
    }

    /** Blank-safe label for report header fields. */
    private fun orUnknown(value: String): String =
        if (value.isBlank()) "?" else value

    /**
     * Assemble the full report. Every section redacts. [stackTrace]
     * are `at ...` lines (top frame first), [causes] `Caused by: ...`
     * lines (outermost first). Never throws.
     */
    fun formatCrashReport(
        appVersion: String,
        threadName: String,
        timeIso: String,
        throwableClass: String,
        throwableMessage: String?,
        stackTrace: List<String>,
        causes: List<String>,
        breadcrumbs: List<String>
    ): String {
        return try {
            val out = StringBuilder()
            out.appendLine("Mobile Gaming Streamer crash report")
            out.appendLine("version: " + redact(orUnknown(appVersion)))
            out.appendLine("time: " + redact(orUnknown(timeIso)))
            out.appendLine("thread: " + redact(orUnknown(threadName)))
            out.appendLine()
            out.appendLine("What the app was doing (last ${breadcrumbs.size}):")
            if (breadcrumbs.isEmpty()) {
                out.appendLine("- (no breadcrumbs)")
            } else {
                for (crumb in breadcrumbs.takeLast(CrashBreadcrumbs.MAX_EVENTS)) {
                    out.appendLine("- " + redact(crumb))
                }
            }
            out.appendLine()
            out.appendLine("Problem:")
            val rawMessage = throwableMessage ?: "(no message)"
            val message = if (rawMessage.isBlank()) "(no message)" else rawMessage
            out.appendLine(redact(orUnknown(throwableClass) + ": " + message))
            out.appendLine()
            out.appendLine("Where:")
            val frames = stackTrace.take(MAX_STACK_FRAMES)
            if (frames.isEmpty()) {
                out.appendLine("(no stack frames)")
            } else {
                for (frame in frames) out.appendLine(redact(frame))
                if (stackTrace.size > frames.size) {
                    out.appendLine("… (${stackTrace.size - frames.size} more frames)")
                }
            }
            for (cause in causes.take(MAX_CAUSES)) {
                out.appendLine(redact(cause))
            }
            out.toString().trimEnd() + "\n"
        } catch (_: Exception) {
            "Mobile Gaming Streamer crash report\n(unformattable — report builder failed)\n"
        }
    }
}
