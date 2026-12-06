package com.jubersaleem.mobilegamingstreamer.capture

import android.content.Context
import android.content.Intent

/** Identifier participates in PendingIntent identity, but does not affect
 * IntentFilter data matching. Each attempt's notification remains distinct. */
internal object StopCommandIntent {
    fun notification(context: Context, attempt: String): Intent =
        Intent(RtmpBroadcastService.ACTION_STOP).setPackage(context.packageName).apply {
            if (attempt.isNotBlank()) {
                setIdentifier(attempt)
                putExtra(StartupPipeline.EXTRA_ATTEMPT, attempt)
            }
        }
}
