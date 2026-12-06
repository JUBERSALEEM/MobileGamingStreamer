package com.jubersaleem.mobilegamingstreamer.capture

/** Apply privacy controls before a swap that may synchronously start recording.
 * Dispose the unused candidate if preparation or the library swap throws.
 * A throwing swap can have partially stopped the old input, so its continued
 * operation cannot be inferred from this helper. */
internal object AudioInputReplacement {
    fun <T> replace(candidate: T, prepare: (T) -> Unit, swap: (T) -> Unit, cleanup: (T) -> Unit) {
        try {
            prepare(candidate)
            swap(candidate)
        } catch (error: Throwable) {
            try { cleanup(candidate) } catch (cleanupError: Throwable) {
                if (cleanupError !== error) error.addSuppressed(cleanupError)
            }
            throw error
        }
    }
}
