package com.jubersaleem.mobilegamingstreamer.capture

/**
 * Display-refresh ceiling for the LOCAL MONITOR / preview only.
 *
 * The app previously hardcoded a 60 FPS preview ceiling in five layers even on
 * 90/120/144 Hz panels. This pure policy derives one honest cap from the panel's
 * active and supported modes and intersects it with every existing safety cap
 * (thermal, CPU, memory, audio protection). It NEVER raises a safety cap, NEVER
 * claims the panel actually presented that many frames, and NEVER changes encoded
 * broadcast profiles (which stay on their qualified 30/60 FPS rungs).
 *
 * Pure Kotlin (no Android types) so every branch is JVM-testable; the Android
 * mode query lives in [DisplayRefreshProvider].
 */
object RefreshRatePolicy {
    const val MIN_DISPLAY_FPS = 30
    const val MAX_DISPLAY_FPS = 144
    const val DEFAULT_DISPLAY_MAX_FPS = 60

    /** Round a reported Hz value into the supported preview ceiling range; null when unusable. */
    fun normalizeHz(refreshHz: Float?): Int? {
        if (refreshHz == null || !refreshHz.isFinite() || refreshHz <= 0f) return null
        return kotlin.math.round(refreshHz).toInt().coerceIn(MIN_DISPLAY_FPS, MAX_DISPLAY_FPS)
    }

    /**
     * Highest supported display refresh mode, else the active refresh rate, else
     * the conservative 60 FPS default. Android reports modes as floats such as
     * 59.94, 90.0, 120.0 or 144.0;quantization is explicit and bounded.
     */
    fun displayMaxFps(activeHz: Float?, supportedHz: List<Float>): Int =
        supportedHz.mapNotNull(::normalizeHz).maxOrNull()
            ?: normalizeHz(activeHz)
            ?: DEFAULT_DISPLAY_MAX_FPS

    /**
     * Effective preview cap: never above the panel's maximum refresh, never above
     * any safety cap, always at least 1 FPS. Callers pass the already-arbitrated
     * safety cap; this function only tightens it with the display ceiling.
     */
    fun effectivePreviewCap(displayMaxFps: Int, safetyCapFps: Int): Int {
        val ceiling = displayMaxFps.coerceIn(MIN_DISPLAY_FPS, MAX_DISPLAY_FPS)
        return minOf(ceiling, safetyCapFps.coerceIn(1, MAX_DISPLAY_FPS)).coerceAtLeast(1)
    }
}
