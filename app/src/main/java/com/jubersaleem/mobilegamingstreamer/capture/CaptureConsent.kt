package com.jubersaleem.mobilegamingstreamer.capture

import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build

/**
 * P0-C single home for capture-consent configuration.
 *
 * API 34+: explicit user choice — the system picker offers Share One
 * App and Share Entire Screen (`createConfigForUserChoice()` is the
 * documented explicit form of the default user-choice dialog). The app
 * never restricts the choice and never reads back which scope the user
 * picked (Android exposes no mode-query API). Whether an audio-sharing
 * toggle is offered is platform-controlled; `MediaProjectionConfig.Builder
 * .setAudioRequested(boolean)` is API 37+ only, so this app cannot force
 * audio consent on API 34–36 and must never pretend it did.
 *
 * Pre-34: the legacy plain intent — entire-display capture is the only
 * mode the platform offers there.
 *
 * The system consent dialog always shows; nothing here bypasses, caches,
 * or re-mints consent. Device-gated like the service (Intent/Manager are
 * Android types): verified by Android compilation, lint, CI, and
 * structural pins — never by JVM execution.
 */
object CaptureConsent {
    fun consentIntent(manager: MediaProjectionManager): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            manager.createScreenCaptureIntent(
                MediaProjectionConfig.createConfigForUserChoice()
            )
        } else {
            manager.createScreenCaptureIntent()
        }
}
