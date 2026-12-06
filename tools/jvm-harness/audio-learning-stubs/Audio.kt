package android.media
class AudioManager {
    fun getDevices(flags: Int): Array<AudioDeviceInfo> = emptyArray()
    fun registerAudioDeviceCallback(callback: AudioDeviceCallback, handler: android.os.Handler) {}
    fun unregisterAudioDeviceCallback(callback: AudioDeviceCallback) {}
    companion object { const val GET_DEVICES_INPUTS = 1 }
}
open class AudioDeviceCallback {
    open fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {}
    open fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {}
}
class AudioDeviceInfo { val id = 1; val type = 1 }
