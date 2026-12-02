package com.jubersaleem.mobilegamingstreamer.diagnostics

/**
 * Pure breadcrumb seam for the Android-free layers (chat providers,
 * direct plane).
 *
 * [ChatCapture] persists breadcrumbs with `SharedPreferences` and is
 * therefore Android-only, so a pure-Kotlin worker cannot import it
 * (the JVM harness compiles the chat stack without `android.*`).
 * The app installs a sink at startup
 * ([CrashCapture.install]); tests and previews simply have none and
 * every call is a no-op.
 *
 * Discipline: events are SHORT tags. Callers must never pass tokens,
 * URLs, stream keys or chat content — [CrashReportFormat] re-scrubs
 * before persistence and at report time as defense in depth.
 */
object RuntimeBreadcrumbs {
    @Volatile
    private var sink: ((String) -> Unit)? = null

    /** Install (or replace) the process-wide sink. Never throws. */
    fun install(sink: ((String) -> Unit)?) {
        this.sink = sink
    }

    /** Record one short event. Never throws. */
    fun crumb(event: String) {
        try {
            sink?.invoke(event)
        } catch (_: Exception) {
        }
    }
}
