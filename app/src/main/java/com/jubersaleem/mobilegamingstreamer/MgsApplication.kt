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
        com.jubersaleem.mobilegamingstreamer.sceneengine.CaptureLeasePolicy.acquire = {
            val ticket = com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnership.gate.acquire(
                com.jubersaleem.mobilegamingstreamer.capture.CaptureOwner.DESIGNER)
            ticket?.let { acquired -> object : com.jubersaleem.mobilegamingstreamer.sceneengine.CaptureLeasePolicy.Lease {
                override fun release() { com.jubersaleem.mobilegamingstreamer.capture.CaptureOwnership.gate.release(acquired) }
            } }
        }
        try {
            CrashCapture.install(this)
        } catch (_: Exception) {
            // Diagnostics must never break startup.
        }
    }
}
