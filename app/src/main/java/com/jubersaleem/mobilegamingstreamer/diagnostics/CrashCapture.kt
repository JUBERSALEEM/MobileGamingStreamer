package com.jubersaleem.mobilegamingstreamer.diagnostics

import android.app.Application
import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * No-PC crash capture: an uncaught-exception handler that persists a
 * REDACTED crash report (see [CrashReportFormat]) and breadcrumb
 * trail, shown on the next launch with a COPY button so the report
 * can leave the phone without adb/logcat.
 *
 * Handler discipline: everything here is synchronous, allocation-
 * light, and wrapped — a failing handler must never swallow the
 * crash (the previous handler ALWAYS runs, so the system dialog
 * and process death behave exactly as without us).
 */
object CrashCapture {
    const val PREFS = "mgs_crash_prefs"
    private const val KEY_REPORT = "pending_crash_report_v1"
    private const val KEY_STREAM = "pending_stream_report_v1"
    private const val KEY_CRUMBS = "crash_breadcrumbs_v1"

    @Volatile
    private var installed = false

    /** Install once (MgsApplication.onCreate). Never throws. */
    fun install(app: Application) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            installed = true
        }
        val previous = try {
            Thread.getDefaultUncaughtExceptionHandler()
        } catch (_: Exception) {
            null
        }
        try {
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                try {
                    persistReport(app.applicationContext, thread, error)
                } catch (_: Exception) {
                } finally {
                    try {
                        if (previous != null) {
                            previous.uncaughtException(thread, error)
                        } else {
                            // No system handler (never on device):
                            // die loudly rather than hang broken.
                            try {
                                android.os.Process.killProcess(android.os.Process.myPid())
                            } catch (_: Exception) {
                            }
                            try {
                                kotlin.system.exitProcess(10)
                            } catch (_: Exception) {
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (_: Exception) {
            return
        }
        crumb(app.applicationContext, "app start")
        // Pure-Kotlin layers (chat worker, direct plane) cannot use
        // SharedPreferences; they route breadcrumbs through this
        // seam so sign-in/connect failures still leave a trail.
        try {
            RuntimeBreadcrumbs.install { event -> crumb(app.applicationContext, event) }
        } catch (_: Exception) {
        }
    }

    /**
     * Record one breadcrumb (short tag line — CALLERS must never
     * pass URLs, keys, tokens, or chat content; [CrashReportFormat]
     * scrubs before storage and again at report time). Never throws.
     */
    @Synchronized
    fun crumb(context: Context, event: String) {
        try {
            val prefs = context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val ring = CrashBreadcrumbs.append(
                CrashBreadcrumbs.decode(prefs.getString(KEY_CRUMBS, null)),
                event
            )
            prefs.edit().putString(KEY_CRUMBS, CrashBreadcrumbs.encode(ring)).apply()
        } catch (_: Exception) {
        }
    }

    /** The pending next-launch report (null = none). Never throws. */
    @Synchronized
    fun pendingReport(context: Context): String? {
        return try {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val stored = prefs.getString(KEY_REPORT, null) ?: prefs.getString(KEY_STREAM, null) ?: return null
            // Migrate reports written by an older, narrower redactor on first read.
            val clean = stored.lines().joinToString("\n") { CrashReportFormat.redact(it) }
            // Redact again when reading older stored reports.
            clean.ifBlank { null }
        } catch (_: Exception) {
            null
        }
    }

    /** Persist one bounded incident, reusing the existing next-launch/copy UI.
     * No external storage or automatic upload; crashes always take priority.
     * apply() avoids synchronous disk I/O on the live service's main thread.
     */
    @Synchronized
    fun streamIncident(context: Context, report: String) {
        try {
            val clean = report.lineSequence().take(180)
                .joinToString("\n") { CrashReportFormat.redact(it) }.take(48_000)
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_STREAM,
                    "Mobile Gaming Streamer critical stream report\nversion: ${appVersion(context)}\n" +
                        "time: ${utcNowIso()}\n$clean").apply()
        } catch (_: Exception) { /* Logging must never stop a stream. */ }
    }

    /** Clear the pending report (after the user dismisses it). Never throws. */
    @Synchronized
    fun clearReport(context: Context) {
        try {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(KEY_REPORT).remove(KEY_STREAM).apply()
        } catch (_: Exception) {
        }
    }

    /** Delete only app-private crash history, never account keys or stream settings. */
    @Synchronized
    fun clearLocalHistory(context: Context): Boolean = try {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_REPORT).remove(KEY_STREAM).remove(KEY_CRUMBS).commit()
    } catch (_: Exception) {
        false
    }

    @Synchronized
    private fun persistReport(context: Context, thread: Thread?, error: Throwable?) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val crumbs = CrashBreadcrumbs.decode(prefs.getString(KEY_CRUMBS, null))
        val frames = try {
            (error?.stackTrace ?: emptyArray()).take(CrashReportFormat.MAX_STACK_FRAMES)
                .map { "at $it" }
        } catch (_: Exception) {
            emptyList()
        }
        val causes = try {
            val out = mutableListOf<String>()
            var cause = error?.cause
            var depth = 0
            while (cause != null && depth < CrashReportFormat.MAX_CAUSES) {
                out.add("Caused by: ${cause.javaClass.name}: ${cause.message ?: "(no message)"}")
                cause = cause.cause
                depth++
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
        val report = CrashReportFormat.formatCrashReport(
            appVersion = appVersion(context),
            threadName = try {
                thread?.name ?: "?"
            } catch (_: Exception) {
                "?"
            },
            timeIso = utcNowIso(),
            throwableClass = try {
                error?.javaClass?.name ?: "?"
            } catch (_: Exception) {
                "?"
            },
            throwableMessage = try {
                error?.message
            } catch (_: Exception) {
                null
            },
            stackTrace = frames,
            causes = causes,
            breadcrumbs = crumbs
        )
        // Synchronous commit: the process dies right after, so the
        // report must be on disk before the handler returns. The
        // consumed crumbs reset so the next session starts fresh
        // (its copy lives inside the report).
        prefs.edit()
            .putString(KEY_REPORT, report)
            .putString(KEY_CRUMBS, "")
            .commit()
    }

    private fun appVersion(context: Context): String {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = try {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            } catch (_: Exception) {
                -1L
            }
            "${info.versionName ?: "?"} ($code)"
        } catch (_: Exception) {
            "?"
        }
    }

    private fun utcNowIso(): String {
        return try {
            val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            format.timeZone = TimeZone.getTimeZone("UTC")
            format.format(Date())
        } catch (_: Exception) {
            try {
                System.currentTimeMillis().toString()
            } catch (_: Exception) {
                "?"
            }
        }
    }
}
