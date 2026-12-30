package me.onvo.platform.system

import android.app.Activity
import java.lang.ref.WeakReference

/**
 * Public mutable holder for the foreground Activity. MainActivity calls
 * [setCurrent] from `onResume` and `setCurrent(null)` from `onPause`.
 */
object AndroidActivityHolder {
    @Volatile
    private var ref: WeakReference<Activity>? = null

    fun setCurrent(activity: Activity?) {
        ref = activity?.let { WeakReference(it) }
    }

    fun clearIfCurrent(activity: Activity) {
        if (ref?.get() === activity) ref = null
    }

    fun current(): Activity? = ref?.get()
}

actual class ActivityProvider {
    actual fun current(): Any? = AndroidActivityHolder.current()
}
