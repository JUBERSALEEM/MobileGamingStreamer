package android.util
object Log {
    fun i(tag: String, msg: String): Int = 0
    fun e(tag: String, msg: String, error: Throwable? = null): Int = 0
}
