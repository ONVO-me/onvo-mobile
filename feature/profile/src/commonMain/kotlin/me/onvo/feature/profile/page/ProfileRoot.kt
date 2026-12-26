package me.onvo.feature.profile.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.domain.live.AccountBadges
import me.onvo.domain.play.PlayCenter
import me.onvo.feature.profile.page.ProfileContract.Effect
import me.onvo.feature.profile.page.ProfileContract.Intent
import me.onvo.navigation.AppTab
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.Sheet
import me.onvo.platform.system.Clipboard
import me.onvo.shared.people.ask.AskBox
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The profile of anybody, also the own one on the You tab. */
@Composable
fun ProfileRoot(
    target: ProfileTarget,
    modifier: Modifier = Modifier,
    shortcuts: @Composable (Modifier) -> Unit = {},
) {
    val viewModel = koinViewModel<ProfileViewModel>(key = "profile/${target.handle}") { parametersOf(target) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val presence by viewModel.presence.collectAsStateWithLifecycle()
    val counts by koinInject<AccountBadges>().counts.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val toasts = LocalToasts.current
    val scroll = rememberProfileScroll()
    var asks by rememberSaveable { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.onIntent(Intent.Appeared) }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is Effect.ShowStory -> navigator.present(Sheet.Story(effect.story, effect.order, effect.owner))
                is Effect.Say -> {
                    val text = Strings.text(effect.key, *effect.values.toList().toTypedArray())
                    if (effect.isError) toasts.error(text) else toasts.success(text)
                }
            }
        }
    }
    if (target.isRoot) {
        LaunchedEffect(navigator) {
            navigator.retaps(AppTab.You).collect {
                scroll.list.animateScrollToItem(0)
                viewModel.onIntent(Intent.Refresh)
            }
        }
    }

    // Asking for a list creates it, and an account that opened again has new ones.
    val list = remember(state.tab, state.profile?.id, state.isOpen) { viewModel.feed(state.tab) }
    val posts = list?.state?.collectAsStateWithLifecycle()
    val doors = rememberProfileDoors(koinInject<Clipboard>(), koinInject<PlayCenter>(), koinInject<PublicAddress>()) { asks = true }
    val person = state.profile?.author
    ProfileScreen(
        state = state,
        feed = if (list != null && posts != null) ProfileFeed(posts.value, list.events) else null,
        presence = presence,
        parts =
            ProfileParts(
                scroll = scroll,
                onBack = if (target.isRoot) null else navigator::back,
                doors = doors,
                unread = counts.notificationBadge,
                askBox = { place ->
                    if (person != null) AskBox(person, place, focuses = target.asks, isEditorOpen = asks, onEditor = { asks = it })
                },
                shortcuts = shortcuts,
            ),
        onIntent = viewModel::onIntent,
        modifier = modifier,
    )
}
