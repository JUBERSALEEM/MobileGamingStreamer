package com.jubersaleem.mobilegamingstreamer.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.jubersaleem.mobilegamingstreamer.MainActivity

/**
 * User-approved MediaProjection capture feeding a hardware H.264 surface encoder.
 * Encoded frames are currently measured and discarded; no recording or broadcast occurs.
 */
class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null

    /** This test's claim on the screen capture; released with its resources. */
    private var diagnosticCaptureTicket: Long? = null
    private var videoEncoder: H264SurfaceEncoder? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopCapture()
            ACTION_START -> startCapture(intent)
        }
        return START_NOT_STICKY
    }

    private fun startCapture(intent: Intent) {
        try {
            // Fulfil startForegroundService promptly, before old encoder cleanup or parsing.
            startForeground(
                NOTIFICATION_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
            releaseCaptureResources()
            val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
            val resultData = getResultData(intent) ?: run {
                Log.e(TAG, "Capture start aborted: missing MediaProjection permission result")
                stopCapture()
                return
            }
            val ticket = CaptureOwnership.gate.acquire(CaptureOwner.DIAGNOSTIC)
            if (ticket == null) {
                Log.w(TAG, "capture test refused: another screen capture is running")
                stopCapture()
                return
            }
            diagnosticCaptureTicket = ticket

            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val activeProjection = manager.getMediaProjection(resultCode, resultData)
                ?: throw IllegalStateException("Android did not provide a capture projection")
            projection = activeProjection
            activeProjection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    // An old projection's queued callback must not tear down its replacement.
                    if (projection !== activeProjection) return
                    Log.i(TAG, "MediaProjection stopped or revoked by the system/user")
                    releaseCaptureResources()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }, mainHandler)

            val (sourceWidth, sourceHeight, density) = displaySize()
            val (width, height) = H264SurfaceEncoder.scaledSize(sourceWidth, sourceHeight)
            val encoder = H264SurfaceEncoder(width, height)
            val encoderSurface = encoder.start()
            videoEncoder = encoder

            virtualDisplay = projection?.createVirtualDisplay(
                "MobileGamingStreamer-H264",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                encoderSurface,
                null,
                mainHandler
            )

            if (virtualDisplay == null) {
                throw IllegalStateException("Android did not create the capture virtual display")
            }
            Log.i(TAG, "Capture started: ${width}x${height}, densityDpi=$density")
        } catch (error: RuntimeException) {
            Log.e(TAG, "Unable to start screen capture: ${error.javaClass.simpleName}")
            stopCapture()
        }
    }

    @Suppress("DEPRECATION")
    private fun getResultData(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }

    @Suppress("DEPRECATION")
    private fun displaySize(): Triple<Int, Int, Int> {
        val metrics = DisplayMetrics()
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            metrics.widthPixels = bounds.width()
            metrics.heightPixels = bounds.height()
            metrics.densityDpi = resources.displayMetrics.densityDpi
        } else {
            wm.defaultDisplay.getRealMetrics(metrics)
        }
        return Triple(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
    }

    private fun buildNotification(): Notification {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Screen capture",
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Mobile Gaming Streamer")
            .setContentText("Screen capture is active. Nothing is being broadcast.")
            .setSmallIcon(com.jubersaleem.mobilegamingstreamer.R.drawable.ic_stat_mgs)
            .setContentIntent(openApp)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop capture", stopIntent).build())
            .build()
    }

    private fun stopCapture() {
        releaseCaptureResources()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseCaptureResources() {
        val oldProjection = projection
        projection = null // fence a queued onStop callback before stopping/replacing it
        try { virtualDisplay?.release() } catch (_: RuntimeException) { }
        virtualDisplay = null
        try { videoEncoder?.stop() } catch (_: RuntimeException) { }
        videoEncoder = null
        try { oldProjection?.stop() } catch (_: RuntimeException) { }
        // Keep ownership until all resources have actually been released.
        diagnosticCaptureTicket?.let { CaptureOwnership.gate.release(it) }
        diagnosticCaptureTicket = null
    }

    override fun onDestroy() {
        releaseCaptureResources()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.jubersaleem.mobilegamingstreamer.action.START_CAPTURE"
        const val ACTION_STOP = "com.jubersaleem.mobilegamingstreamer.action.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val TAG = "MGS-Capture"
        private const val REPORT_INTERVAL_MS = 5_000L
        private const val CHANNEL_ID = "screen_capture"
        private const val NOTIFICATION_ID = 1001
    }
}
