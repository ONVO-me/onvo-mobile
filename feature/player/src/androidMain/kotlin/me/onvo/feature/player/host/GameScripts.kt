package me.onvo.feature.player.host

import android.content.Context

/** The two scripts that are in place before any code of the game runs, for one page. */
internal class GameScripts(
    context: Context,
    /** What the page calls the bridge until the relay has taken it. */
    name: String,
) {
    /** Runs in every frame, because an empty frame starts with fresh browser objects. */
    val page = source(context, "page", name)

    /** Runs in the page itself. */
    val relay = source(context, "relay", name)

    private companion object {
        fun source(
            context: Context,
            file: String,
            name: String,
        ): String = context.assets
            .open("onvo/play/$file.js")
            .use { it.readBytes() }
            .decodeToString()
            .replace("__BRIDGE__", name)
    }
}
