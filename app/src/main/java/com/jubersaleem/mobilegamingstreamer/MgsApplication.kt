package com.jubersaleem.mobilegamingstreamer

import android.app.Application
import com.jubersaleem.mobilegamingstreamer.diagnostics.CrashCapture

/**
 * App entry: installs the no-PC crash capture before anything else
 * runs. The capture never changes crash behavior (system dialog +
 * process death proceed); it only leaves a redacted report behind.
 */
class MgsApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            CrashCapture.install(this)
        } catch (_: Exception) {
            // Diagnostics must never break startup.
        }
    }
}
