package com.jubersaleem.mobilegamingstreamer.scene

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.content.Context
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
    private var consentRequested = false
    private val systemEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // Fixed platform action only: no intent extras, names or captured content.
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> event("system_screen_off")
                Intent.ACTION_CLOSE_SYSTEM_DIALOGS -> event("system_close_dialogs")
                Intent.ACTION_CONFIGURATION_CHANGED -> event("system_configuration_changed")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val systemFilter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
        }
        // System broadcasts can originate outside our UID. The compat API applies
        // the appropriate platform registration on every supported Android version.
        androidx.core.content.ContextCompat.registerReceiver(
            this, systemEvents, systemFilter, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        consentRequested = savedInstanceState?.getBoolean("consentRequested") ?: false
        event("create restored=$consentRequested requestedLandscape=${intent.getBooleanExtra("landscape", true)}")
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Set the initial orientation only. Reapplying the launch intent on
        // recreation reverses a test-requested rotation and can leave the next
        // phase waiting for a resize that has already happened.
        if (savedInstanceState == null) {
            requestedOrientation = if (intent.getBooleanExtra("landscape", true))
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        setContentView(object : View(this) {
            private val paint = Paint()
            private var tick = 0
            private var firstDraw = true
            override fun onDraw(canvas: Canvas) {
                if (firstDraw) { firstDraw = false; event("firstDraw ${width}x$height") }
                probeColor?.let { color -> canvas.drawColor(color); postInvalidateDelayed(100); return }
                val w = width.toFloat(); val h = height.toFloat()
                paint.color = Color.RED; canvas.drawRect(0f, 0f, w/2, h/2, paint)
                paint.color = Color.GREEN; canvas.drawRect(w/2, 0f, w, h/2, paint)
                paint.color = Color.BLUE; canvas.drawRect(0f, h/2, w/2, h, paint)
                paint.color = Color.CYAN; canvas.drawRect(w/2, h/2, w, h, paint)
                if (intent.getBooleanExtra("moving", false)) {
                    paint.color = Color.WHITE
                    val x = ((tick++ % 20) / 20f) * (w - 30f).coerceAtLeast(0f)
                    canvas.drawRect(x, 20f, x + 30f, 50f, paint)
                }
                postInvalidateDelayed(100)
            }
        })
    }

    override fun onResume() { super.onResume(); event("resume") }
    override fun onPause() { event("pause"); super.onPause() }
    override fun onDestroy() {
        event("destroy finishing=$isFinishing")
        unregisterReceiver(systemEvents)
        super.onDestroy()
    }
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        event("configuration orientation=${newConfig.orientation}")
    }

    // Launch only from the focused, live activity. An orientation change can destroy
    // the original instance before a delayed decorView callback runs; a recreated
    // instance must still be able to request consent, without reusing a token.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        event("focus=$hasFocus requested=$consentRequested finishing=$isFinishing destroyed=$isDestroyed orientation=${resources.configuration.orientation}")
        if (!hasFocus || consentRequested || isFinishing || isDestroyed) return
        consentRequested = true
        event("launchConsent")
        val manager = getSystemService(MediaProjectionManager::class.java)
        val request = if (Build.VERSION.SDK_INT >= 34)
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        else manager.createScreenCaptureIntent()
        @Suppress("DEPRECATION")
        startActivityForResult(request, 701)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("consentRequested", consentRequested)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Debug fixture uses the platform projection result contract")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        event("result request=$requestCode result=$resultCode dataPresent=${data != null}")
        if (requestCode == 701 && resultCode == RESULT_OK && data != null) {
            grant = resultCode to data
            startForegroundService(Intent(this, ProjectionProbeService::class.java))
        }
    }

    companion object {
        @Volatile var probeColor: Int? = null
        @Volatile var grant: Pair<Int, Intent>? = null
        @Volatile var serviceReady = CountDownLatch(1)
        private val events = java.util.ArrayDeque<String>()
        @Synchronized fun clearEvents() { events.clear() }
        @Synchronized fun event(message: String) {
            if (events.size == 32) events.removeFirst()
            events.addLast("${android.os.SystemClock.elapsedRealtime()}:$message")
        }
        @Synchronized fun eventSummary(): String = events.joinToString(";")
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
