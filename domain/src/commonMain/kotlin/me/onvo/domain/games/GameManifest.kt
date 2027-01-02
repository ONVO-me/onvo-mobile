package me.onvo.domain.games

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf

/** Store genres, in the order the chips show them. The topics of posts are something else. */
enum class GameCategory(
    val wire: String,
) {
    Adventure("adventure"),
    Sandbox("sandbox"),
    Action("action"),
    Racing("racing"),
    Party("party"),
    Simulation("simulation"),
    Puzzle("puzzle"),
    Strategy("strategy"),
    Sports("sports"),

    /** Also stands for a genre that this version of the app does not know. */
    Other("other"),
    ;

    val titleKey: String get() = "games.genre.$wire"

    companion object {
        fun of(wire: String?): GameCategory? = entries.firstOrNull { it.wire == wire }
    }
}

data class GameText(
    val title: String,
    val description: String,
)

/** How the player presents a game. Missing and unknown values mean the player's default. */
data class GamePlayerOptions(
    val layout: Layout = Layout.Immersive,
    val orientation: Orientation = Orientation.Any,
    val roomStart: RoomStart = RoomStart.Fresh,
    val roomData: ImmutableList<Collection> = persistentListOf(),
) {
    enum class Layout(
        val wire: String,
    ) {
        Immersive("immersive"),
        Standard("standard"),
        Portrait("portrait"),
        Minimal("minimal"),
        ;

        companion object {
            fun of(wire: String?): Layout = entries.firstOrNull { it.wire == wire } ?: Immersive
        }
    }

    enum class Orientation(
        val wire: String,
    ) {
        Any("any"),
        Portrait("portrait"),
        Landscape("landscape"),
        ;

        companion object {
            fun of(wire: String?): Orientation = entries.firstOrNull { it.wire == wire } ?: Any
        }
    }

    /** What a new room starts with: nothing, or a copy of the host's solo save. */
    enum class RoomStart(
        val wire: String,
    ) {
        Fresh("fresh"),
        Solo("solo"),
        ;

        companion object {
            fun of(wire: String?): RoomStart = entries.firstOrNull { it.wire == wire } ?: Fresh
        }
    }

    /** Documents that everybody in a room shares. */
    data class Collection(
        val name: String,
        /** owner, all, host, player or group. */
        val write: String,
    )
}

/** How a game is played: alone, in rooms, or through personal links. */
enum class GameMode(
    val wire: String,
) {
    Offline("offline"),
    Online("online"),
    Interactive("interactive"),
    ;

    companion object {
        fun of(wire: String?): GameMode = entries.firstOrNull { it.wire == wire } ?: Offline
    }
}

/** The button word of an interactive game. */
enum class LinkAction(
    val wire: String,
) {
    Create("create"),
    Tree("tree"),
    Quiz("quiz"),
    Event("event"),
    Challenge("challenge"),
    ;

    companion object {
        fun of(wire: String?): LinkAction = entries.firstOrNull { it.wire == wire } ?: Create
    }
}

/** What a creator says about a game. Store cards, drafts and builds all carry one. */
data class GameManifest(
    val title: String = "",
    val description: String = "",
    val category: GameCategory = GameCategory.Other,
    /** Has rooms. */
    val online: Boolean = true,
    val mode: GameMode = if (online) GameMode.Online else GameMode.Offline,
    val linkAction: LinkAction = LinkAction.Create,
    val capacity: Int = 8,
    val minPlayers: Int = 1,
    /** What the creator chose. [Game.allowsGuests] says what it means for a visitor. */
    val guests: Boolean = true,
    /** Wants a captured mouse. Many of these games work with touch too. */
    val pointerLock: Boolean = false,
    val player: GamePlayerOptions = GamePlayerOptions(),
    /** The first one is the cover. Can be empty. */
    val images: ImmutableList<String> = persistentListOf(),
    /** The language of [title] and [description]. */
    val defaultLocale: String = "en",
    /** Other languages only. */
    val translations: ImmutableMap<String, GameText> = persistentMapOf(),
    /** Languages the game itself can be played in. Empty means not stated. */
    val languages: ImmutableList<String> = persistentListOf(),
) {
    val cover: String? get() = images.firstOrNull()
    val isInteractive: Boolean get() = mode == GameMode.Interactive
    val isMultiplayer: Boolean get() = online && capacity > 1

    /** Can not be played alone, so nothing may offer that. */
    val needsOthers: Boolean get() = minPlayers > 1

    /** The words in the language of the app. Without a translation the main text is all there is. */
    fun text(language: String): GameText = translations[language] ?: GameText(title, description)
}
