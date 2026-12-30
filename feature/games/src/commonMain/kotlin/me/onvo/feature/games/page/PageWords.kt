package me.onvo.feature.games.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import me.onvo.core.error.AppError
import me.onvo.core.text.AppLocale
import me.onvo.core.text.Strings
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalLanguage
import me.onvo.domain.games.Game
import me.onvo.domain.games.GamePlayerOptions.Orientation
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.cards.game.gameFailureKey

/** Words of the game page that need more than a key. */
internal object PageWords {
    /** Each language by its own name. Codes the app has no name for stay out. */
    @Composable
    @ReadOnlyComposable
    fun languages(game: Game): String? {
        val names =
            game.manifest.languages.mapNotNull { code ->
                when (code) {
                    "en" -> tr("games.language.en")
                    "ar" -> tr("games.language.ar")
                    else -> null
                }
            }
        // Each name keeps its own direction beside the others.
        val separator = if (AppLocale.usesArabicFont(LocalLanguage.current)) "، " else ", "
        return names.takeIf { it.isNotEmpty() }?.joinToString(separator) { "\u2068$it\u2069" }
    }

    fun orientationKey(orientation: Orientation): String = when (orientation) {
        Orientation.Any -> "games.info.orientation.any"
        Orientation.Portrait -> "games.info.orientation.portrait"
        Orientation.Landscape -> "games.info.orientation.landscape"
    }

    @Composable
    @ReadOnlyComposable
    fun screenshot(
        index: Int,
        game: Game,
    ): String = GameWords.title(game) + " · " + tr("games.page.screenshot", "n" to index + 1)

    /** Who may play behind a private link. */
    fun linkAccessKey(
        game: Game,
        isMember: Boolean,
    ): String = when {
        !game.allowsGuests -> "games.link.signIn"
        isMember -> "games.link.anyone"
        else -> "games.link.noAccount"
    }

    /** Why something did not work, in one line. */
    fun failure(
        error: AppError,
        otherwise: String,
    ): String = Strings.text(gameFailureKey(error, otherwise))
}
