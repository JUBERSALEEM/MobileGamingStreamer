package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.BroadcastReceiver
import android.content.Intent
import android.widget.TextView
import com.jubersaleem.mobilegamingstreamer.capture.RtmpBroadcastService as Capture
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FloatingStatusDeliveryTest {
    private fun get(service: FloatingControlService, field: String): Any? =
        service.javaClass.getDeclaredField(field).apply { isAccessible = true }.get(service)

    @Test fun activityPatchCannotEraseServiceLiveSnapshotOrViewerMetrics() {
        val controller = Robolectric.buildService(FloatingControlService::class.java).create()
        val service = controller.get()
        try {
            val label = TextView(service)
            service.javaClass.getDeclaredField("statusLabel").apply { isAccessible = true }.set(service, label)
            val receiver = get(service, "broadcastReceiver") as BroadcastReceiver
            receiver.onReceive(service, Intent(Capture.ACTION_STATUS)
                .putExtra(Capture.EXTRA_STATUS_SESSION_WALL_START, 1000L)
                .putExtra(Capture.EXTRA_STATUS_ACTIVE, true)
                .putExtra(Capture.EXTRA_STATUS_MESSAGE, "LIVE")
                .putExtra(Capture.EXTRA_STATUS_DIRECT_PHASE, "LIVE")
                .putExtra(Capture.EXTRA_STATUS_DIRECT_LIVE_CONFIRMED, true)
                .putExtra(Capture.EXTRA_STATUS_STATS_CONCURRENT, 17L))
            assertTrue(label.text.toString().contains("LIVE"))
            receiver.onReceive(service, Intent(Capture.ACTION_STATUS)
                .putExtra(Capture.EXTRA_STATUS_ACTIVE, false)
                .putExtra(Capture.EXTRA_STATUS_MESSAGE, "Preparing")
                .putExtra(Capture.EXTRA_STATUS_DIRECT_PHASE, "STARTING"))
            assertEquals(true, get(service, "directLiveConfirmed"))
            assertEquals(true, get(service, "broadcastActive"))
            assertEquals(17L, get(service, "statsConcurrent"))
            assertTrue(label.text.toString().contains("LIVE"))
        } finally { controller.destroy() }
    }
}
