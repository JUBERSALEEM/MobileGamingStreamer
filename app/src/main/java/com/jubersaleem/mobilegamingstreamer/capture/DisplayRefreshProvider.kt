package com.jubersaleem.mobilegamingstreamer.capture

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display

/**
 * Android-facing read of the default display's maximum supported refresh rate.
 * Called only at service start (never per frame), holds no Activity or Display
 * reference, and falls back to [RefreshRatePolicy.DEFAULT_DISPLAY_MAX_FPS] when
 * mode enumeration is unavailable. Only feeds the local preview ceiling.
 */
internal object DisplayRefreshProvider {
    fun read(context: Context): Int? {
        val manager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return null
        val display = try { manager.getDisplay(Display.DEFAULT_DISPLAY) } catch (_: Exception) { null } ?: return null
        val modes = try { display.supportedModes?.map { it.refreshRate }.orEmpty() } catch (_: Exception) { emptyList() }
        val active = try { display.refreshRate } catch (_: Exception) { Float.NaN }
        val activeValid = active.takeIf { it.isFinite() && it > 0f }
        return RefreshRatePolicy.displayMaxFps(activeValid, modes)
    }
}
