package com.jubersaleem.mobilegamingstreamer.direct

/** Only the constants needed to compile the overlay source-structure test in
 * the local JVM harness; this is not an Android or Direct integration test. */
object DirectLifecycle {
    object DirectPhase {
        const val IDLE = "IDLE"
        const val PROVISIONING = "PROVISIONING"
        const val RECONNECTING = "RECONNECTING"
        const val FAILED = "FAILED"
    }
}
