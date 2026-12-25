package com.jubersaleem.mobilegamingstreamer.capture

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock

/**
 * N6 device-vitals readers (Android; wording in [VitalFormats]).
 *
 * What the platform genuinely exposes, read defensively (every
 * getter try/catches to null — a missing sensor reads UNAVAILABLE,
 * never zero):
 *
 * - App memory (PSS) + device available/total RAM — measured.
 * - Battery level + battery temperature — measured (note: battery
 *   temperature, NOT SoC temperature; labeled as such).
 * - Thermal status (API 29+) — measured OS verdict.
 * - App CPU share — ESTIMATED from /proc/self/stat deltas over the
 *   caller's window, tagged ≈ (see [cpuPercentSince]).
 *
 * Honestly absent, documented here so no UI invents them:
 * - GPU load/clock: no public API (OEM-only).
 * - End-to-end A/V sync offset: unmeasurable client-side (needs the
 *   ingest/viewer clock). The dashboard shows the honest proxies
 *   instead — encoder fps, audio capture running, per-output queue
 *   depths — labeled as proxies, never as sync.
 * - SoC temperature: no public API (battery temp is the proxy).
 */
object DeviceVitals {
    /** One vitals reading; null fields render UNAVAILABLE. */
    data class Snapshot(
        val appPssBytes: Long? = null,
        val deviceAvailBytes: Long? = null,
        val deviceTotalBytes: Long? = null,
        val batteryPercent: Int? = null,
        val batteryTempDeciC: Int? = null,
        /** PowerManager.THERMAL_STATUS_* (null = API < 29 / unreadable). */
        val thermalStatus: Int? = null,
        val cpuPercent: Double? = null
    )

    /** Opaque CPU baseline for [cpuPercentSince] (null = unreadable). */
    data class CpuBaseline(val jiffies: Long, val elapsedMs: Long)

    /** Lightweight startup snapshot. Each field may independently be unavailable. */
    fun readStartupConditions(context: Context): StartupPreflightConditions {
        val manager = try { context.getSystemService(ActivityManager::class.java) } catch (_: RuntimeException) { null }
        val lowRam = try { manager?.isLowRamDevice } catch (_: RuntimeException) { null }
        val memInfo = try {
            manager?.let { service ->
                ActivityManager.MemoryInfo().also { service.getMemoryInfo(it) }
            }
        } catch (_: RuntimeException) { null }
        val battery = readBattery(context)
        val powerSave = try {
            val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            power?.isPowerSaveMode
        } catch (_: Exception) { null }
        return StartupPreflightConditions(
            lowRamDevice = lowRam,
            lowMemory = memInfo?.lowMemory,
            thermalStatus = readThermal(context),
            availMemoryBytes = memInfo?.availMem,
            totalMemoryBytes = memInfo?.totalMem,
            batteryPercent = battery.first,
            batteryTempDeciC = battery.second,
            powerSaveMode = powerSave,
            // No OS link-speed field is trusted as capacity. MainActivity may merge a
            // fresh bounded probe result; absent one, AUTO uses the disclosed UNKNOWN fallback.
            conservativeWhenUploadUnknown = true
        )
    }

    fun readMemory(context: Context): Triple<Long?, Long?, Long?> {
        return try {
            val activity = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            activity.getMemoryInfo(info)
            val pss = try {
                val mem = Debug.MemoryInfo()
                Debug.getMemoryInfo(mem)
                mem.totalPss * 1024L
            } catch (_: Exception) {
                null
            }
            Triple(pss, info.availMem, info.totalMem)
        } catch (_: Exception) {
            Triple(null, null, null)
        }
    }

    fun readBattery(context: Context): Pair<Int?, Int?> {
        return try {
            val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val level = try {
                manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    .takeIf { it in 0..100 }
            } catch (_: Exception) {
                null
            }
            val temp = try {
                @Suppress("DEPRECATION")
                val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
                    ?.takeIf { it > 0 }
            } catch (_: Exception) {
                null
            }
            level to temp
        } catch (_: Exception) {
            null to null
        }
    }

    fun readThermal(context: Context): Int? {
        return try {
            if (Build.VERSION.SDK_INT < 29) return null
            val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            power.currentThermalStatus
        } catch (_: Exception) {
            null
        }
    }

    /**
     * One bounded pre-start thermal safety snapshot (no device or destination identity).
     * Adds the 10-second thermal forecast, fresh battery temperature (proxy, not SoC),
     * power-save mode and low-memory flag to [readThermal] so admission can refuse a
     * heavy multi-stream batch before the OS reports a severe status.
     */
    internal fun readThermalConstraints(context: Context): SessionAdmission.ThermalEvidence {
        val conditions = readStartupConditions(context)
        val headroom = try {
            if (Build.VERSION.SDK_INT >= 30) {
                val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                power?.getThermalHeadroom(10)?.takeIf { it.isFinite() && it >= 0f }
            } else null
        } catch (_: Exception) {
            null
        }
        return SessionAdmission.ThermalEvidence(
            thermalStatus = conditions.thermalStatus,
            thermalHeadroom = headroom,
            batteryTempDeciC = conditions.batteryTempDeciC,
            powerSaveMode = conditions.powerSaveMode,
            lowMemory = conditions.lowMemory
        )
    }

    /** Capture a CPU baseline (null when /proc is unreadable). */
    fun cpuBaseline(): CpuBaseline? {
        return try {
            val jiffies = selfJiffies() ?: return null
            CpuBaseline(jiffies, SystemClock.elapsedRealtime())
        } catch (_: Exception) {
            null
        }
    }

    /**
     * App CPU share since [baseline] (null when unreadable or the
     * window is too short). Percent of ONE core-seconds over wall
     * time × 100 — can exceed 100% on multithreaded load; callers
     * label it ≈ via [VitalFormats.cpuLabel].
     */
    fun cpuPercentSince(baseline: CpuBaseline?): Double? {
        if (baseline == null) return null
        return try {
            val now = selfJiffies() ?: return null
            val dtMs = SystemClock.elapsedRealtime() - baseline.elapsedMs
            if (dtMs < 500L) return null
            val ticksPerSecond = try {
                android.system.Os.sysconf(android.system.OsConstants._SC_CLK_TCK).toDouble()
            } catch (_: Exception) {
                return null
            }
            if (!ticksPerSecond.isFinite() || ticksPerSecond <= 0.0 || now < baseline.jiffies) return null
            val cpuSeconds = (now - baseline.jiffies).coerceAtLeast(0L) / ticksPerSecond
            cpuSeconds * 1_000.0 / dtMs.toDouble() * 100.0
        } catch (_: Exception) {
            null
        }
    }

    private fun selfJiffies(): Long? {
        return try {
            val stat = java.io.File("/proc/self/stat").readText()
            val afterComm = stat.substringAfterLast(") ")
            val fields = afterComm.split(" ")
            // utime + stime are fields 14–15 overall (index 11–12 past ") ").
            fields[11].toLong() + fields[12].toLong()
        } catch (_: Exception) {
            null
        }
    }
}
