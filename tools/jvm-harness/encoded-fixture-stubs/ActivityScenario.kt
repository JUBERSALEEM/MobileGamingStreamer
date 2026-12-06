package androidx.test.core.app
import android.app.Activity
import android.content.Intent
class ActivityScenario<T: Activity> { companion object { inline fun <reified T: Activity> launch(intent: Intent): ActivityScenario<T> = TODO() }; fun onActivity(action:(T)->Unit) {}; fun close() {} }
