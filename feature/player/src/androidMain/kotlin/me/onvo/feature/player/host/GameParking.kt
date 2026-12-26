package me.onvo.feature.player.host

import android.app.Activity
import android.view.ViewGroup
import java.lang.ref.WeakReference

/**
 * The place behind the app's own views. A web view without a window does not draw and hardly
 * runs. A page that others in a room depend on waits here, where nothing of it shows.
 *
 * The activity on screen offers the place, see `PlayerWindow`.
 */
internal object GameParking {
    private var content = WeakReference<ViewGroup>(null)
    private val hosts = mutableSetOf<() -> Unit>()

    /** Null while no activity is there. */
    val place: ViewGroup? get() = content.get()

    fun open(activity: Activity) {
        content = WeakReference(activity.findViewById(android.R.id.content))
        changed()
    }

    fun close(activity: Activity) {
        if (content.get() !== activity.findViewById<ViewGroup>(android.R.id.content)) return
        content = WeakReference(null)
        changed()
    }

    fun observe(onChange: () -> Unit) {
        hosts += onChange
    }

    fun forget(onChange: () -> Unit) {
        hosts -= onChange
    }

    private fun changed() = hosts.toList().forEach { it() }
}
