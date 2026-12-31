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

    @Test fun ownerFenceAcceptsMatchingAndRejectsMissingMismatchedAndStaleBroadcasts() {
        val controller = Robolectric.buildService(FloatingControlService::class.java).create()
        val service = controller.get()
        var monitorSessionStarted = false
        try {
            val label = TextView(service)
            service.javaClass.getDeclaredField("statusLabel").apply { isAccessible = true }.set(service, label)
            val receiver = get(service, "broadcastReceiver") as BroadcastReceiver
            val owner1 = com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.statusOwnerId

            // 1. Matching owner snapshot is accepted and records the active owner.
            receiver.onReceive(service, Intent(Capture.ACTION_STATUS)
                .putExtra(Capture.EXTRA_STATUS_OWNER, owner1)
                .putExtra(Capture.EXTRA_STATUS_SESSION_WALL_START, 2_000L)
                .putExtra(Capture.EXTRA_STATUS_ACTIVE, true)
                .putExtra(Capture.EXTRA_STATUS_MESSAGE, "LIVE")
                .putExtra(Capture.EXTRA_STATUS_DIRECT_PHASE, "LIVE")
                .putExtra(Capture.EXTRA_STATUS_DIRECT_LIVE_CONFIRMED, true)
                .putExtra(Capture.EXTRA_STATUS_STATS_CONCURRENT, 42L)
                .putExtra(Capture.EXTRA_STATUS_MEASURED_BITRATE, 4_500_000L))
            assertEquals(true, get(service, "broadcastActive"))
            assertEquals(true, get(service, "directLiveConfirmed"))
            assertEquals(42L, get(service, "statsConcurrent"))
            assertEquals(4_500_000L, get(service, "measuredBitrate"))
            assertEquals(owner1, get(service, "lastAcceptedStatusOwner"))

            // 2. Missing owner after an owned snapshot is strictly rejected.
            receiver.onReceive(service, Intent(Capture.ACTION_STATUS)
                .putExtra(Capture.EXTRA_STATUS_SESSION_WALL_START, 3_000L)
                .putExtra(Capture.EXTRA_STATUS_ACTIVE, false)
                .putExtra(Capture.EXTRA_STATUS_MESSAGE, "Stopped")
                .putExtra(Capture.EXTRA_STATUS_DIRECT_LIVE_CONFIRMED, false)
                .putExtra(Capture.EXTRA_STATUS_STATS_CONCURRENT, 0L)
                .putExtra(Capture.EXTRA_STATUS_MEASURED_BITRATE, 0L))
            assertEquals(true, get(service, "broadcastActive"))
            assertEquals(true, get(service, "directLiveConfirmed"))
            assertEquals(42L, get(service, "statsConcurrent"))
            assertEquals(4_500_000L, get(service, "measuredBitrate"))

            // 3. Mismatched owner from a different session is strictly rejected.
            receiver.onReceive(service, Intent(Capture.ACTION_STATUS)
                .putExtra(Capture.EXTRA_STATUS_OWNER, "different-session-owner")
                .putExtra(Capture.EXTRA_STATUS_SESSION_WALL_START, 3_500L)
                .putExtra(Capture.EXTRA_STATUS_ACTIVE, true)
                .putExtra(Capture.EXTRA_STATUS_STATS_CONCURRENT, 999L)
                .putExtra(Capture.EXTRA_STATUS_MEASURED_BITRATE, 9_000_000L))
            assertEquals(42L, get(service, "statsConcurrent"))
            assertEquals(4_500_000L, get(service, "measuredBitrate"))

            // 4. Stale wall-start within the same owner is strictly rejected.
            receiver.onReceive(service, Intent(Capture.ACTION_STATUS)
                .putExtra(Capture.EXTRA_STATUS_OWNER, owner1)
                .putExtra(Capture.EXTRA_STATUS_SESSION_WALL_START, 1_500L)
                .putExtra(Capture.EXTRA_STATUS_ACTIVE, false)
                .putExtra(Capture.EXTRA_STATUS_STATS_CONCURRENT, 5L))
            assertEquals(true, get(service, "broadcastActive"))
            assertEquals(42L, get(service, "statsConcurrent"))

            // 5. A real session transition rotates statusOwnerId; late broadcasts
            // carrying the old owner are rejected while the new owner succeeds.
            val monitor = com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor
            monitor.beginSession()
            monitorSessionStarted = true
            val owner2 = monitor.statusOwnerId
            receiver.onReceive(service, Intent(Capture.ACTION_STATUS)
                .putExtra(Capture.EXTRA_STATUS_OWNER, owner1)
                .putExtra(Capture.EXTRA_STATUS_SESSION_WALL_START, 4_000L)
                .putExtra(Capture.EXTRA_STATUS_ACTIVE, false)
                .putExtra(Capture.EXTRA_STATUS_STATS_CONCURRENT, 1L))
            assertEquals(42L, get(service, "statsConcurrent"))

            receiver.onReceive(service, Intent(Capture.ACTION_STATUS)
                .putExtra(Capture.EXTRA_STATUS_OWNER, owner2)
                .putExtra(Capture.EXTRA_STATUS_SESSION_WALL_START, 5_000L)
                .putExtra(Capture.EXTRA_STATUS_ACTIVE, true)
                .putExtra(Capture.EXTRA_STATUS_DIRECT_PHASE, "LIVE")
                .putExtra(Capture.EXTRA_STATUS_DIRECT_LIVE_CONFIRMED, true)
                .putExtra(Capture.EXTRA_STATUS_STATS_CONCURRENT, 64L))
            assertEquals(64L, get(service, "statsConcurrent"))
            assertEquals(owner2, get(service, "lastAcceptedStatusOwner"))
        } finally {
            if (monitorSessionStarted) {
                com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.retireSession()
            }
            controller.destroy()
        }
    }

    @Test fun persistedSharedPreferencesRequireMatchingCurrentOwner() {
        val controller = Robolectric.buildService(FloatingControlService::class.java).create()
        val service = controller.get()
        try {
            val prefs = service.getSharedPreferences(Capture.STATE_PREFS, android.content.Context.MODE_PRIVATE)
            val refresh = service.javaClass.getDeclaredMethod("refreshBroadcastState").apply { isAccessible = true }
            val nowMs = System.currentTimeMillis()
            val currentOwner = com.jubersaleem.mobilegamingstreamer.capture.ThermalWorkloadMonitor.statusOwnerId

            // Stale owner in SharedPreferences must not restore active/live or viewer metrics.
            prefs.edit()
                .putString(Capture.KEY_STATUS_OWNER, "stale-owner")
                .putBoolean(Capture.KEY_ACTIVE, true)
                .putLong(Capture.KEY_HEARTBEAT, nowMs)
                .putBoolean(Capture.KEY_DIRECT_LIVE_CONFIRMED, true)
                .putLong(Capture.KEY_STATS_CONCURRENT, 88L)
                .putLong(Capture.KEY_MEASURED_BITRATE, 6_000_000L)
                .putLong(Capture.KEY_SESSION_WALL_START, 2_500L)
                .commit()
            refresh.invoke(service)
            assertEquals(false, get(service, "broadcastActive"))
            assertEquals(false, get(service, "directLiveConfirmed"))
            assertEquals(-1L, get(service, "statsConcurrent"))
            assertEquals(0L, get(service, "measuredBitrate"))
            assertEquals(0L, get(service, "sessionWallStart"))

            // Matching current owner restores persisted active/live and viewer metrics.
            prefs.edit()
                .putString(Capture.KEY_STATUS_OWNER, currentOwner)
                .putLong(Capture.KEY_HEARTBEAT, System.currentTimeMillis())
                .commit()
            refresh.invoke(service)
            assertEquals(true, get(service, "broadcastActive"))
            assertEquals(true, get(service, "directLiveConfirmed"))
            assertEquals(88L, get(service, "statsConcurrent"))
            assertEquals(6_000_000L, get(service, "measuredBitrate"))
            assertEquals(2_500L, get(service, "sessionWallStart"))
        } finally { controller.destroy() }
    }
}
