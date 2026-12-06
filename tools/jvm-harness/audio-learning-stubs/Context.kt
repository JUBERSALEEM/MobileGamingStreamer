package android.content
open class Context {
    val applicationContext: Context get() = this
    val packageName = "test"
    val packageManager = android.content.pm.PackageManager()
    val resources = android.content.res.Resources()
    private val preferences = mutableMapOf<String, SharedPreferences>()
    fun <T> getSystemService(type: Class<T>): T = type.cast(android.view.WindowManager())
    fun getSystemService(name: String): Any? = android.media.AudioManager()
    @Synchronized fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
        preferences.getOrPut(name) { SharedPreferences() }
    companion object { const val MODE_PRIVATE = 0; const val AUDIO_SERVICE = "audio" }
}
class SharedPreferences {
    @Volatile var beforeStringRead: (() -> Unit)? = null
    @Volatile var afterApply: (() -> Unit)? = null
    private val values = mutableMapOf<String, Any>()
    @Synchronized fun getBoolean(key: String, default: Boolean): Boolean = values[key] as? Boolean ?: default
    @Synchronized fun getFloat(key: String, default: Float): Float = values[key] as? Float ?: default
    @Synchronized fun getString(key: String, default: String?): String? {
        beforeStringRead?.invoke()
        return values[key] as? String ?: default
    }
    fun edit() = Editor(this)
    class Editor(private val owner: SharedPreferences) {
        private val updates = mutableMapOf<String, Any>()
        fun putString(key: String, value: String): Editor = apply { updates[key] = value }
        fun putBoolean(key: String, value: Boolean): Editor = apply { updates[key] = value }
        fun putFloat(key: String, value: Float): Editor = apply { updates[key] = value }
        fun apply() { synchronized(owner) { owner.values.putAll(updates) }; owner.afterApply?.invoke() }
    }
}
