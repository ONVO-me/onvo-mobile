package me.onvo.feature.player

import android.content.Context
import me.onvo.feature.player.session.PlayPreferences

/** In a file of its own, so that it is loaded by whoever plays and nobody else. */
internal class SharedPlayPreferences(
    context: Context,
) : PlayPreferences {
    private val file by lazy { context.getSharedPreferences("onvo.play", Context.MODE_PRIVATE) }

    override fun get(key: String): String? = file.getString(key, null)

    override fun set(
        key: String,
        value: String?,
    ) {
        val edit = file.edit()
        if (value == null) edit.remove(key) else edit.putString(key, value)
        edit.apply()
    }
}
