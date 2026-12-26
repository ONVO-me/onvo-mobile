package me.onvo.shared.cards.game

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import me.onvo.core.error.AppError
import me.onvo.core.error.isOffline
import me.onvo.core.result.AppResult
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.ToastCenter
import me.onvo.design.haptics.Haptics
import me.onvo.design.haptics.rememberHaptics
import me.onvo.domain.games.Game
import me.onvo.domain.games.LibraryRepository
import me.onvo.domain.play.NowPlaying
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayStage
import me.onvo.domain.play.play
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.member
import me.onvo.navigation.GameFocus
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Navigator
import me.onvo.navigation.ReportKind
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.shared.cards.CardServices
import me.onvo.shared.cards.cardServices

/**
 * What a tap on a game does, wherever the game is drawn: open it, play it, save it, share it.
 *
 *     val taps = gameTaps()
 *     GameGridCard(game, place = "store")      // takes them by itself
 */
@Stable
interface GameTaps {
    val isMember: Boolean

    fun isOwn(game: Game): Boolean

    /** @param cover the name of the tapped cover, which grows into the page. */
    fun open(
        game: Game,
        cover: String? = null,
        focus: GameFocus? = null,
    )

    fun openCreator(game: Game)

    /** Key of the text of the play button: play, sign in to play, or back to the game. */
    fun playKey(game: Game): String

    fun play(game: Game)

    fun setSaved(
        game: Game,
        isSaved: Boolean,
    )

    fun share(game: Game)

    fun report(game: Game)
}

/** Pictures and tests can put their own here. */
val LocalGameTaps = staticCompositionLocalOf<GameTaps?> { null }

/** The real ones in the app. In a picture of a screen, where nothing is behind it, a tap does nothing. */
@Composable
fun gameTaps(): GameTaps = LocalGameTaps.current ?: cardServices()?.let { rememberGameTaps(it) } ?: StillGameTaps

@Composable
private fun rememberGameTaps(services: CardServices): GameTaps {
    val play = services.play
    val session = services.session.state.collectAsStateWithLifecycle()
    val stage = play.stage.collectAsStateWithLifecycle()
    val now = play.nowPlaying.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    return remember(services, navigator, toasts) {
        LiveGameTaps(navigator, play, services.library, session, stage, now, toasts, haptics, scope)
    }
}

private class LiveGameTaps(
    private val navigator: Navigator,
    private val play: PlayCenter,
    private val library: LibraryRepository,
    session: State<SessionState>,
    stage: State<PlayStage>,
    now: State<NowPlaying?>,
    private val toasts: ToastCenter,
    private val haptics: Haptics,
    private val scope: CoroutineScope,
) : GameTaps {
    private val session by session
    private val stage by stage
    private val now by now

    override val isMember: Boolean get() = session.member != null

    override fun isOwn(game: Game): Boolean = session.member?.id == game.creatorProfile.id

    override fun open(
        game: Game,
        cover: String?,
        focus: GameFocus?,
    ) = navigator.open(Route.Game(game.id, focus), cover)

    override fun openCreator(game: Game) = navigator.open(Route.Profile(game.creator))

    /** A Store game lets a guest in only through a room, which the player offers. */
    private fun mayPlay(game: Game): Boolean = isMember || game.allowsGuests

    private fun isMinimized(game: Game): Boolean = stage == PlayStage.Minimized && now?.gameId == game.id

    override fun playKey(game: Game): String = when {
        isMinimized(game) -> "player.bar.back"
        mayPlay(game) -> "games.play"
        else -> "games.play.signIn"
    }

    override fun play(game: Game) = when {
        isMinimized(game) -> play.expand()
        mayPlay(game) -> play.play(game.id)
        else -> navigator.asMember(SignInReason.General) { play.play(game.id) }
    }

    override fun setSaved(
        game: Game,
        isSaved: Boolean,
    ) = navigator.asMember(SignInReason.Save) {
        haptics.tap()
        scope.launch {
            val answer = library.setSaved(game, isSaved)
            if (answer is AppResult.Failure) toasts.error(Strings.text(gameFailureKey(answer.error, otherwise = "games.save.failed")))
        }
    }

    override fun share(game: Game) = navigator.present(Sheet.ShareGame(game.id))

    override fun report(game: Game) = navigator.asMember(SignInReason.General) { navigator.present(Sheet.Report(ReportKind.Game, game.id)) }
}

/** Why something could not be changed, in one line. [otherwise] is for everything but the connection and the limit. */
fun gameFailureKey(
    error: AppError,
    otherwise: String,
): String = when {
    error.isOffline -> "games.offline.action"
    error is AppError.Network.RateLimited -> "toast.rateLimited"
    else -> otherwise
}

private object StillGameTaps : GameTaps {
    override val isMember = true

    override fun isOwn(game: Game) = false

    override fun open(
        game: Game,
        cover: String?,
        focus: GameFocus?,
    ) = Unit

    override fun openCreator(game: Game) = Unit

    override fun playKey(game: Game) = "games.play"

    override fun play(game: Game) = Unit

    override fun setSaved(
        game: Game,
        isSaved: Boolean,
    ) = Unit

    override fun share(game: Game) = Unit

    override fun report(game: Game) = Unit
}
