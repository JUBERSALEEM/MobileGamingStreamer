package com.jubersaleem.mobilegamingstreamer.scene
import android.app.Activity
import android.app.Service
import android.content.Intent
import androidx.test.uiautomator.UiDevice
import java.util.concurrent.CountDownLatch
class ProjectionProbeActivity: Activity() { companion object {
 var grant:Pair<Int,Intent>? = null; var probeColor:Int? = null; var serviceReady = CountDownLatch(1)
 fun clearEvents() {}; fun eventSummary():String = ""
} }
abstract class ProjectionProbeService:Service()
object ProjectionConsentProbe { fun approve(device:UiDevice) {} }
