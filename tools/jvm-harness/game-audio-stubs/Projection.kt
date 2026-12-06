package android.media.projection
class MediaProjection {
    open class Callback
    val callbacks = mutableSetOf<Callback>()
    fun unregisterCallback(callback: Callback) { callbacks.remove(callback) }
}
