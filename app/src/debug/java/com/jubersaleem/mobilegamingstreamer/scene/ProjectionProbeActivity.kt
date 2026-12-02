package com.jubersaleem.mobilegamingstreamer.scene

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.view.View
import java.util.concurrent.CountDownLatch

/** Debug-only, non-exported deterministic source; no game/audio/network capture. */
class ProjectionProbeActivity : Activity() {
    private var consentLaunched = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consentLaunched = savedInstanceState?.getBoolean("consentLaunched") ?: false
        requestedOrientation = if (intent.getBooleanExtra("landscape", true))
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        setContentView(object : View(this) {
            private val paint = Paint()
            override fun onDraw(canvas: Canvas) {
                val w = width.toFloat(); val h = height.toFloat()
                paint.color = Color.RED; canvas.drawRect(0f, 0f, w/2, h/2, paint)
                paint.color = Color.GREEN; canvas.drawRect(w/2, 0f, w, h/2, paint)
                paint.color = Color.BLUE; canvas.drawRect(0f, h/2, w/2, h, paint)
                paint.color = Color.CYAN; canvas.drawRect(w/2, h/2, w, h, paint)
                postInvalidateDelayed(100)
            }
        })
    }

    override fun onPostResume() {
        super.onPostResume()
        // onCreate can belong to the instance replaced by requestedOrientation. Do not
        // leave its delayed request on a detached decor view and strand the next test.
        window.decorView.post {
            if (consentLaunched || isFinishing || isDestroyed) return@post
            consentLaunched = true
            val manager = getSystemService(MediaProjectionManager::class.java)
            val request = if (Build.VERSION.SDK_INT >= 34)
                manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            else manager.createScreenCaptureIntent()
            @Suppress("DEPRECATION")
            startActivityForResult(request, 701)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("consentLaunched", consentLaunched)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Debug fixture uses the platform projection result contract")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 701 && resultCode == RESULT_OK && data != null) {
            grant = resultCode to data
            startForegroundService(Intent(this, ProjectionProbeService::class.java))
        }
    }

    companion object {
        @Volatile var grant: Pair<Int, Intent>? = null
        @Volatile var serviceReady = CountDownLatch(1)
    }
}

class ProjectionProbeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("pixel-probe", "Synthetic render test", NotificationManager.IMPORTANCE_LOW))
        startForeground(701, Notification.Builder(this, "pixel-probe")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Synthetic capture test").build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        ProjectionProbeActivity.serviceReady.countDown()
        return START_NOT_STICKY
    }
}
