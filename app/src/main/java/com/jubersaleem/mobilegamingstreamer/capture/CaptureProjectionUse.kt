package com.jubersaleem.mobilegamingstreamer.capture

import java.util.IdentityHashMap

/** A projection token is spent when display creation is attempted, including
 * an exception or null result. Android 14+ prohibits a second attempt. */
internal class CaptureProjectionUse<T : Any> {
    private val spent = IdentityHashMap<T, Boolean>()
    @Synchronized fun beginDisplayAttempt(projection: T): Boolean {
        if (spent.containsKey(projection)) return false
        spent[projection] = true
        return true
    }
}
