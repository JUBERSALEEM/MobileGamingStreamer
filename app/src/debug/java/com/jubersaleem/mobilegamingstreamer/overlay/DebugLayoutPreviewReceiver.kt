package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo

/**
 * DEBUG BUILDS ONLY (this file lives in src/debug and is absent from release).
 *
 * Starts the floating bar in layout-preview mode so the UI QA workflow can
 * screenshot it with no broadcast running. The preview is explicitly not
 * LIVE and shows no stream metrics. The receiver also refuses to act in a
 * build that is not debuggable.
 *
 * Usage (adb):
 *   am broadcast -n com.jubersaleem.mobilegamingstreamer.debug/
 *     com.jubersaleem.mobilegamingstreamer.overlay.DebugLayoutPreviewReceiver \
 *     -a com.jubersaleem.mobilegamingstreamer.debug.LAYOUT_PREVIEW \
 *     --es preview_theme dark [--ez preview_hide true]
 */
class DebugLayoutPreviewReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION) return
        if ((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0) return
        val service = Intent(context, FloatingControlService::class.java)
            .setAction(FloatingControlService.ACTION_DEBUG_LAYOUT_PREVIEW)
            .putExtra(
                FloatingControlService.EXTRA_PREVIEW_THEME,
                intent.getStringExtra(FloatingControlService.EXTRA_PREVIEW_THEME)
            )
            .putExtra(
                FloatingControlService.EXTRA_PREVIEW_HIDE,
                intent.getBooleanExtra(FloatingControlService.EXTRA_PREVIEW_HIDE, false)
            )
        context.startService(service)
    }

    companion object {
        const val ACTION = "com.jubersaleem.mobilegamingstreamer.debug.LAYOUT_PREVIEW"
    }
}
