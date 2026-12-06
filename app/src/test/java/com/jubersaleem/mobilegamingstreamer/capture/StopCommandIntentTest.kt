package com.jubersaleem.mobilegamingstreamer.capture

import android.app.PendingIntent
import android.content.Context
import android.content.IntentFilter
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Framework intent matching/identity in Robolectric; not a device lifecycle test. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StopCommandIntentTest {
    @Test fun attemptsHaveDifferentPendingIntentsAndMatchTheServiceFilter() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = StopCommandIntent.notification(context, "first")
        val second = StopCommandIntent.notification(context, "second")
        assertEquals("first", first.getStringExtra(StartupPipeline.EXTRA_ATTEMPT))
        assertTrue(IntentFilter(RtmpBroadcastService.ACTION_STOP)
            .match(context.contentResolver, first, true, "stop-test") >= 0)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val old = PendingIntent.getBroadcast(context, 42, first, flags)
        val current = PendingIntent.getBroadcast(context, 42, second, flags)
        assertNotEquals(old, current)
    }
}
