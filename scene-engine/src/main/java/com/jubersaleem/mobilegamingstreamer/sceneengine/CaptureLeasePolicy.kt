package com.jubersaleem.mobilegamingstreamer.sceneengine

/** Installed by the host application. Fail closed when not installed. */
object CaptureLeasePolicy {
    interface Lease {
        fun release()
    }
    @Volatile var acquire: () -> Lease? = { null }
}
