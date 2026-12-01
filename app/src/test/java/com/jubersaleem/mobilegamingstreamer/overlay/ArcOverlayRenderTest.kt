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
    @Test fun actualPillAndThreeTabsRenderWithoutReplacingStateOwners() {
        val lifecycle=Robolectric.buildService(FloatingControlService::class.java).create()
        val service=lifecycle.get()
        fun field(name:String)=service.javaClass.getDeclaredField(name).apply{isAccessible=true}
        try {
            field("wm").set(service,service.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
            service.javaClass.getDeclaredMethod("createPanel",Int::class.javaPrimitiveType,Int::class.javaPrimitiveType).apply{isAccessible=true}
                .invoke(service,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            val panel=field("panel").get(service) as View
            @Suppress("UNCHECKED_CAST") val tabs=field("tabButtons").get(service) as Map<String,Button>
            @Suppress("UNCHECKED_CAST") val sections=field("tabContainers").get(service) as Map<String,LinearLayout>
            for(tab in listOf("STREAM","CHAT","SETUP")) {
                tabs.getValue(tab).performClick()
                assertEquals(View.VISIBLE,sections.getValue(tab).visibility)
                assertEquals(2,sections.values.count{it.visibility==View.GONE})
                capture(panel,"arcstream_${tab.lowercase()}",560,420)
            }
            assertNotNull(field("stopButton").get(service))
            val metrics=LiveDashboardMetrics.forDensity(1f,true,DashboardColors.forOverlay(ArcOverlayStyle.palette,com.jubersaleem.mobilegamingstreamer.MgsMaterial.GLASS))
            val pill=LiveDashboardView(service,metrics,{},{}).root
            capture(pill,"arcstream_pill",560,48)
        } finally { lifecycle.destroy() }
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
