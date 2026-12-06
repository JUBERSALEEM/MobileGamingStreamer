package android.os
object Build { const val FINGERPRINT = "stub"; object VERSION { const val SDK_INT = 34 } }
class Handler(val looper: Looper)
class Looper { companion object { fun getMainLooper(): Looper = Looper() } }
object SystemClock { fun elapsedRealtime(): Long = 1 }
class PowerManager {
    fun interface OnThermalStatusChangedListener { fun onThermalStatusChanged(status: Int) }
    val currentThermalStatus = 0
    fun addThermalStatusListener(executor: java.util.concurrent.Executor, listener: OnThermalStatusChangedListener) {}
    fun removeThermalStatusListener(listener: OnThermalStatusChangedListener) {}
    fun getThermalHeadroom(seconds: Int): Float = 0f
}
