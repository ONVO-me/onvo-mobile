package me.onvo.feature.rooms.directory

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import me.onvo.core.error.text
import me.onvo.core.text.Strings
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.LocalTopInset
import me.onvo.domain.games.Game
import me.onvo.domain.rooms.RoomItem
import me.onvo.feature.rooms.directory.DirectoryContract.Effect
import me.onvo.feature.rooms.directory.DirectoryContract.Intent
import me.onvo.navigation.AppLink
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Navigator
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.platform.system.Clipboard
import me.onvo.shared.cards.RoomPace
import me.onvo.shared.cards.WhileVisible
import me.onvo.shared.cards.game.GameWords
import me.onvo.shared.cards.rooms.RoomReports
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The rooms of one game, or of all, as a page of its own. */
@Composable
internal fun GameRoomsPage(game: String?) {
    val navigator = LocalNavigator.current
    val model = directoryModel(game)
    val state by model.state.collectAsStateWithLifecycle()
    OnvoPage(
        topBar = {
            OnvoTopBar(
                tr("rooms.title"),
                onBack = navigator::back,
                subtitle = state.games.singleOrNull()?.let { GameWords.title(it) },
                // In the bar, because a button over the list would lie on the Join of a room.
                actions = {
                    if (state.showsHostButton) {
                        IconButton(
                            OnvoIcon.Plus,
                            hostTitle(state),
                            { navigator.host(state.onlyGame) },
                            surface = IconButtonSurface.Action,
                        )
                    }
                },
            )
        },
    ) { insets -> Box(Modifier.padding(top = insets.calculateTopPadding())) { DirectoryRoot(game, model) } }
}

@Composable
private fun directoryModel(game: String?): DirectoryViewModel = koinViewModel(key = "rooms/$game") { parametersOf(game) }

/** @param game null shows the rooms of all games, as a section of the Games tab. */
@Composable
internal fun DirectoryRoot(
    game: String?,
    model: DirectoryViewModel = directoryModel(game),
) {
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val clipboard = koinInject<Clipboard>()
    val grid = rememberLazyGridState()

    WhileVisible(RoomPace) { model.onIntent(Intent.Poll) }
    LaunchedEffect(model, navigator) {
        launch {
            model.effects.collect { effect ->
                when (effect) {
                    Effect.ScrollToTop -> grid.animateScrollToItem(0)
                    is Effect.OpenRoom -> navigator.present(Sheet.RoomPreview(effect.game, effect.room))
                    is Effect.Failed -> toasts.error(effect.error.text())
                }
            }
        }
        if (game != null) return@LaunchedEffect
        launch {
            navigator.retaps(AppTab.Games).collect {
                grid.animateScrollToItem(0)
                model.onIntent(Intent.Refresh)
            }
        }
        // A link can ask for the rooms of some games.
        navigator.roomGames.value.collect { games ->
            if (!games.isNullOrEmpty()) navigator.roomGames.take()?.let { model.onIntent(Intent.SetGameIds(it)) }
        }
    }

    RoomReports(navigator::report) {
        DirectoryScreen(
            state,
            model::onIntent,
            onHost = { navigator.host(it) },
            onIdeas = { navigator.open(AppLink.Build) },
            // Inside the Games tab a header lies above.
            modifier = Modifier.padding(top = LocalTopInset.current),
            grid = grid,
        )
    }
    if (state.isChoosingGames) {
        GameFilterSheet(state.games, { model.onIntent(Intent.SetGames(it)) }, { model.onIntent(Intent.ChooseGames(false)) })
    }
    if (state.isJoiningByLink) {
        LinkSheet(
            state.link,
            { model.onIntent(Intent.TypeLink(it)) },
            { model.onIntent(Intent.RetryLink) },
            {
                model.onIntent(Intent.JoinByLink(false))
                navigator.host(it)
            },
            onPaste = {
                val text = clipboard.paste()
                if (text.isNullOrBlank()) toasts.info(Strings.text("rooms.link.empty")) else model.onIntent(Intent.TypeLink(text))
            },
            hostTitle = hostTitle(state),
            onDismiss = { model.onIntent(Intent.JoinByLink(false)) },
        )
    }
}

/** Only members can report, so a guest signs in on the way. */
internal fun Navigator.report(item: RoomItem) =
    asMember(SignInReason.General) { present(Sheet.ReportRoom(item.game.id, item.id, item.room.name)) }

internal fun Navigator.host(game: Game?) = asMember(SignInReason.Host) { present(Sheet.CreateRoom(game?.id)) }
