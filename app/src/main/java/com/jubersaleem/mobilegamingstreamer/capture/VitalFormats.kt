package com.jubersaleem.mobilegamingstreamer.capture

/**
 * N6 device-vitals formatting (pure).
 *
 * The dashboard shows a small set of device facts next to the
 * stream numbers. Every label states its provenance: measured
 * values carry units, estimates are tagged "≈", and anything the
 * platform does not expose reads UNAVAILABLE (never zero, never
 * guessed). The Android readers live in [DeviceVitals]; this file
 * only words their answers so the wording is unit-tested.
 *
 * Pure Kotlin with no Android dependencies.
 */
object VitalFormats {
    const val UNAVAILABLE = "Unavailable"

    /** Bytes → "1.2 GB" / "512 MB" / "—" for nonsense input. */
    fun bytesLabel(bytes: Long): String {
        if (bytes < 0L) return "—"
        val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        if (gb >= 1.0) return trim1(gb) + " GB"
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        if (mb >= 1.0) return trim1(mb) + " MB"
        val kb = bytes.toDouble() / 1024.0
        return trim1(kb) + " KB"
    }

    /**
     * Thermal status → label. Values are the documented
     * `PowerManager.THERMAL_STATUS_*` constants (0–6); anything
     * else (including the API-absent sentinel) reads Unknown.
     */
    fun thermalLabel(status: Int): String {
        return when (status) {
            0 -> "Nominal"
            1 -> "Light"
            2 -> "Moderate"
            3 -> "Severe"
            4 -> "Critical"
            5 -> "Emergency"
            6 -> "Shutdown"
            else -> "Unknown"
        }
    }

    /** Battery deci-Celsius → "36.5 °C" (null/0 = sensor absent). */
    fun batteryTempLabel(deciCelsius: Int?): String {
        if (deciCelsius == null || deciCelsius <= 0) return UNAVAILABLE
        return trim1(deciCelsius / 10.0) + " °C"
    }

    /** Battery percent → "82%" (null/out of range = unavailable). */
    fun batteryLevelLabel(percent: Int?): String {
        if (percent == null || percent !in 0..100) return UNAVAILABLE
        return "$percent%"
    }

    /**
     * App CPU share → "≈12%" (null = unreadable). Always an
     * estimate: /proc sampling over a short window, tagged as such.
     */
    fun cpuLabel(percent: Double?): String {
        if (percent == null || percent.isNaN() || percent < 0.0) return UNAVAILABLE
        return "≈" + percent.toInt().coerceIn(0, 100 * Runtime.getRuntime().availableProcessors()) + "%"
    }

    private fun trim1(value: Double): String {
        val rounded = Math.round(value * 10.0) / 10.0
        return if (rounded == Math.floor(rounded)) {
            rounded.toInt().toString()
        } else {
            rounded.toString()
        }
    }
}
