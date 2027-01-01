package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders actual production Views in idle/unavailable state. Not a live-stream or device test. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w800dp-h480dp-mdpi")
class ArcOverlayRenderTest {
    @Test fun actualPillAndThreeTabsRenderWithoutReplacingStateOwners() = renderMaterial(com.jubersaleem.mobilegamingstreamer.MgsMaterial.CLAY)
    @Test fun actualGlassPillAndThreeTabsRender() = renderMaterial(com.jubersaleem.mobilegamingstreamer.MgsMaterial.GLASS)
    @Test fun actualNeuPillAndThreeTabsRender() = renderMaterial(com.jubersaleem.mobilegamingstreamer.MgsMaterial.NEUMORPHISM)

    private fun renderMaterial(material: com.jubersaleem.mobilegamingstreamer.MgsMaterial) {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("mgs_preferences", Context.MODE_PRIVATE)
        val materialKey = com.jubersaleem.mobilegamingstreamer.ThemePrefs.KEY_THEME_MATERIAL
        val modeKey = com.jubersaleem.mobilegamingstreamer.ThemePrefs.KEY_THEME_MODE
        val oldMaterial = prefs.getString(materialKey, null)
        val oldMode = prefs.getString(modeKey, null)
        prefs.edit().putString(materialKey, material.name).putString(modeKey, "LIGHT").commit()
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        val lifecycle=Robolectric.buildService(FloatingControlService::class.java).create()
        val service=lifecycle.get()
        fun field(name:String)=service.javaClass.getDeclaredField(name).apply{isAccessible=true}
        try {
            field("wm").set(service,service.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
            service.javaClass.getDeclaredMethod("createPanel",Int::class.javaPrimitiveType,Int::class.javaPrimitiveType).apply{isAccessible=true}
                .invoke(service,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            val panel=field("panel").get(service) as View
            @Suppress("UNCHECKED_CAST") val tabs=field("tabButtons").get(service) as Map<String,View>
            @Suppress("UNCHECKED_CAST") val sections=field("tabContainers").get(service) as Map<String,LinearLayout>
            val expectedTabs = listOf("CONTROL", "AUDIO", "CHAT")
            assertEquals(expectedTabs.toSet(), tabs.keys)
            assertEquals(expectedTabs.toSet(), sections.keys)
            val body = field("tabBody").get(service) as android.view.ViewGroup
            for(tab in expectedTabs) {
                tabs.getValue(tab).performClick()
                // One scrolling body swaps its single child to the selected tab.
                assertEquals(sections.getValue(tab), body.getChildAt(0))
                assertEquals(tab, field("activeTab").get(service))
                if (tab == "CONTROL") {
                    val details = field("asiDetails").get(service) as android.widget.TextView
                    val auto = field("asiAutoButton").get(service) as Button
                    org.junit.Assert.assertTrue(details.text.toString().contains("unavailable"))
                    org.junit.Assert.assertTrue(auto.text.toString().contains("unavailable"))
                }
                val params = field("panelParams").get(service) as WindowManager.LayoutParams
                assertEquals(tab != "CHAT", params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
                capture(panel,"arcstream_${material.name.lowercase()}_${tab.lowercase()}",560,420)
            }
            assertNotNull(field("stopButton").get(service))
            val metrics=LiveDashboardMetrics.forDensity(1f,true,DashboardColors.forOverlay(OverlayTheme.palette(prefs, false),material))
            val pill=LiveDashboardView(service,metrics,{},{}).root
            capture(pill,"arcstream_${material.name.lowercase()}_pill",560,48)
        } finally {
            lifecycle.destroy(); org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
            prefs.edit().putString(materialKey, oldMaterial).putString(modeKey, oldMode).commit()
        }
    }
    @Test fun deniedAndRevokedPermissionRemoveOnlyFloatingUi() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        val lifecycle = Robolectric.buildService(FloatingControlService::class.java).create()
        val service = lifecycle.get()
        fun field(name: String) = service.javaClass.getDeclaredField(name).apply { isAccessible = true }
        val prefs = service.getSharedPreferences(
            com.jubersaleem.mobilegamingstreamer.capture.RtmpBroadcastService.STATE_PREFS, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(com.jubersaleem.mobilegamingstreamer.capture.RtmpBroadcastService.KEY_ACTIVE, true).commit()
        try {
            service.onStartCommand(android.content.Intent(), 0, 1)
            org.junit.Assert.assertNull(field("bubble").get(service))
            org.junit.Assert.assertTrue(prefs.getBoolean(
                com.jubersaleem.mobilegamingstreamer.capture.RtmpBroadcastService.KEY_ACTIVE, false))
        } finally { lifecycle.destroy() }

        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        val visible = Robolectric.buildService(FloatingControlService::class.java).create()
        val overlay = visible.get()
        fun overlayField(name: String) = overlay.javaClass.getDeclaredField(name).apply { isAccessible = true }
        try {
            overlayField("wm").set(overlay, overlay.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
            overlay.javaClass.getDeclaredMethod("createCompact", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                .apply { isAccessible = true }.invoke(overlay, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            assertNotNull(overlayField("compact").get(overlay))
            org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
            val callback = overlayField("configCallbacks").get(overlay) as android.content.ComponentCallbacks
            repeat(20) { callback.onConfigurationChanged(android.content.res.Configuration()) }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            org.junit.Assert.assertNull(overlayField("compact").get(overlay))
            org.junit.Assert.assertTrue(prefs.getBoolean(
                com.jubersaleem.mobilegamingstreamer.capture.RtmpBroadcastService.KEY_ACTIVE, false))
        } finally { visible.destroy(); org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false) }
    }

    private fun capture(view:View,name:String,width:Int,height:Int) {
        view.visibility=View.VISIBLE
        view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY))
        view.layout(0,0,width,height)
        val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val dir=File("build/outputs/roborazzi").apply{mkdirs()}
        File(dir,"$name.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        bitmap.recycle()
    }
}
