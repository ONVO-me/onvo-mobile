package me.onvo.feature.player.session

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import me.onvo.play.contract.GraphicsValue

/** Keeps the player's choices for each game on this device. */
class PlaySettingsStore(
    private val preferences: PlayPreferences,
    private val defaultGraphics: Map<String, GraphicsValue> = emptyMap(),
) {
    fun load(game: String): PlaySettings {
        val text = preferences[key(game)]
        val saved =
            if (text == null) {
                PlaySettings()
            } else {
                try {
                    json.decodeFromString(PlaySettings.serializer(), text)
                } catch (_: SerializationException) {
                    PlaySettings()
                } catch (_: IllegalArgumentException) {
                    PlaySettings()
                }
            }
        return if (defaultGraphics.isEmpty()) saved else saved.copy(graphics = defaultGraphics + saved.graphics)
    }

    fun save(
        settings: PlaySettings,
        game: String,
    ) {
        preferences[key(game)] = json.encodeToString(PlaySettings.serializer(), settings)
    }

    private fun key(game: String) = "settings.$game"

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}

/**
 * The quality switches a game can offer. The game only picks from them; names, legal values and
 * defaults belong to ONVO, so they are the same in every game.
 */
enum class GraphicsOption(
    val wire: String,
    /** The first one is the default. */
    val values: List<GraphicsValue>,
) {
    Resolution("resolution", choices("auto", "low", "balanced", "high")),
    Reflections("reflections", choices("auto", "on", "off")),
    Rain("rain", listOf(GraphicsValue.Flag(true), GraphicsValue.Flag(false))),
    Fps("fps", listOf(GraphicsValue.Flag(false), GraphicsValue.Flag(true))),
    ;

    fun value(settings: PlaySettings): GraphicsValue = settings.graphics[wire]?.takeIf { it in values } ?: values.first()

    companion object {
        /** The known options among the names a game sent, in the order they are shown. */
        fun offered(names: List<String>): List<GraphicsOption> = entries.filter { it.wire in names }
    }
}

private fun choices(vararg names: String): List<GraphicsValue> = names.map { GraphicsValue.Choice(it) }
