package me.onvo.feature.player.host

import android.content.Context
import java.util.concurrent.ConcurrentHashMap

/** The two scripts that are in place before any code of the game runs, for one page. */
internal class GameScripts(
    context: Context,
    /** What the page calls the bridge until the relay has taken it. */
    name: String,
    profile: GamePerformanceProfile = GamePerformanceProfile.forContext(context),
) {
    /** Runs in every frame, because an empty frame starts with fresh browser objects. */
    val page =
        template(context, "page")
            .replace("__BRIDGE__", name)
            .replace("__MAX_DPR__", profile.maxPixelRatio.toString())
            .replace("__MAX_WEBGL_DPR__", profile.maxWebGlPixelRatio.toString())
            .replace("__DISABLE_WEBGL_AA__", profile.disableWebGlAntialias.toString())
            .replace("__MAX_WEBGL_ANISO__", profile.maxWebGlAnisotropy.toString())
            .replace("__MAX_WEBGL_TEX__", profile.maxWebGlTextureSize.toString())

    /** Runs in the page itself. */
    val relay = template(context, "relay").replace("__BRIDGE__", name)

    companion object {
        private val templates = ConcurrentHashMap<String, String>(2)

        /** Pre-reads both static bridge scripts off the main thread so game launch does zero asset I/O. */
        fun preload(context: Context) {
            val app = context.applicationContext
            template(app, "page")
            template(app, "relay")
        }

        private fun template(
            context: Context,
            file: String,
        ): String = templates.computeIfAbsent(file) {
            context.applicationContext.assets
                .open("onvo/play/$file.js")
                .use { it.readBytes() }
                .decodeToString()
        }
    }
}
