package me.onvo.feature.games.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.ToastCenter
import me.onvo.design.haptics.Haptics
import me.onvo.design.haptics.rememberHaptics
import me.onvo.domain.build.BuildSessionsLookup
import me.onvo.feature.games.replies.tell
import me.onvo.navigation.GameFocus
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Navigator
import me.onvo.platform.system.Clipboard
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun GamePageRoot(
    id: String,
    focus: GameFocus?,
) {
    val model = koinViewModel<GamePageViewModel>(key = "game/$id") { parametersOf(id) }
    val state by model.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val clipboard = koinInject<Clipboard>()
    val buildSessions = koinInject<BuildSessionsLookup>()
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    LaunchedEffect(model) { model.effects.collect { it.tell(model::onIntent, navigator, toasts, haptics) } }
    LifecycleResumeEffect(model) {
        model.onIntent(GamePageIntent.Watch(true, directPlay = focus == GameFocus.Play))
        onPauseOrDispose { model.onIntent(GamePageIntent.Watch(false)) }
    }
    // Coming back to the page must not start the game or scroll again.
    var hasArrived by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(model) {
        if (focus != null && !hasArrived) model.onIntent(GamePageIntent.Arrive(focus))
        hasArrived = true
    }
    val copy = remember(clipboard) { { text: String -> clipboard.copy(text) } }
    GamePageScreen(state, model::onIntent, navigator::back, copy, buildSessions = buildSessions)
}

private fun GamePageEffect.tell(
    onIntent: (GamePageIntent) -> Unit,
    navigator: Navigator,
    toasts: ToastCenter,
    haptics: Haptics,
) {
    when (this) {
        is GamePageEffect.SignIn -> navigator.asMember(reason) { onIntent(then) }
        GamePageEffect.Updated -> toasts.info(Strings.text("games.page.updated"))
        is GamePageEffect.Saved -> {
            haptics.tap()
            toasts.success(Strings.text(if (isOn) "games.save.done" else "games.unsave.done"))
        }
        is GamePageEffect.SaveFailed -> toasts.error(PageWords.failure(error, "games.save.failed"))
        is GamePageEffect.RateFailed -> toasts.error(PageWords.failure(error, "games.rating.failed"))
        is GamePageEffect.Pinned -> toasts.success(Strings.text(if (isOn) "games.owner.pin.done" else "games.owner.unpin.done"))
        is GamePageEffect.PinFailed -> toasts.error(PageWords.failure(error, "games.owner.pin.failed"))
        is GamePageEffect.DownloadRemoved -> if (isGone) haptics.success() else haptics.failure()
        is GamePageEffect.Replies -> notice.tell(toasts, haptics)
    }
}
