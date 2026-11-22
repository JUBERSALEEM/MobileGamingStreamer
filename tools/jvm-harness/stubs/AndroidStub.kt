package android.media

/**
 * Minimal android.media surface for the local JVM harness. Values
 * are the REAL Android constants (tests pin the app's mirrors
 * against these), so they must never drift.
 */
class MediaRecorder {
    object AudioSource {
        const val DEFAULT = 0
        const val MIC = 1
        const val VOICE_UPLINK = 2
        const val VOICE_DOWNLINK = 3
        const val VOICE_CALL = 4
        const val CAMCORDER = 5
        const val VOICE_RECOGNITION = 6
        const val VOICE_COMMUNICATION = 7
    }
}
