package me.onvo.shared.cards.game

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import me.onvo.core.format.GameFormat
import me.onvo.core.format.OnvoFormat
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.LocalLanguage
import me.onvo.domain.games.Game

/** The words of a game card, in the language of the app where the creator wrote one. */
object GameWords {
    @Composable
    @ReadOnlyComposable
    fun title(game: Game): String = title(game, LocalLanguage.current)

    fun title(
        game: Game,
        language: String,
    ): String = game.text(language).title

    fun creatorName(game: Game): String = game.creatorProfile.displayName?.takeIf { it.isNotBlank() } ?: game.creator

    /** "1–8", or "2" when the range is a single number. */
    fun range(game: Game): String = GameFormat.players(game.minPlayers, game.capacity)

    /** "1–8 players", "2 players" or "Solo". */
    @Composable
    @ReadOnlyComposable
    fun players(game: Game): String = when {
        !game.isMultiplayer -> tr("games.card.solo")
        game.minPlayers == game.capacity -> trPlural("games.card.players", game.capacity, "range" to range(game))
        else -> tr("games.card.players.other", "range" to range(game))
    }

    /** Everything a card shows, for TalkBack. */
    @Composable
    @ReadOnlyComposable
    fun spoken(
        game: Game,
        prefix: String? = null,
    ): String {
        val average = game.ratingAverage
        val score = if (average == null) tr("games.card.new") else tr("games.card.rating", "average" to OnvoFormat.average(average))
        val live = game.playersOnline?.takeIf { it > 0 }?.let { tr("games.card.playing", "count" to it) }
        return listOfNotNull(prefix, title(game), tr("games.card.by", "name" to creatorName(game)), score, players(game), live)
            .joinToString(", ")
    }

    /** "@name", in this order inside Arabic text. */
    fun handle(username: String): String = OnvoFormat.leftToRight("@$username")

    /** Texts next to each other, without the empty ones. */
    fun line(vararg parts: String?): String = parts.filterNot { it.isNullOrEmpty() }.joinToString(" · ")
}
