package me.onvo.feature.stories.row

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalToasts
import me.onvo.domain.people.Author
import me.onvo.domain.stories.Story
import me.onvo.feature.stories.sheets.CaptionRoot
import me.onvo.feature.stories.sheets.DeleteStoryDialog
import me.onvo.feature.stories.sheets.toShareItem
import me.onvo.feature.stories.viewer.muted
import me.onvo.feature.stories.viewer.ownAudience
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.ReportKind
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.navigation.StoryDraft
import me.onvo.shared.people.BlockDialog
import me.onvo.shared.people.handle
import me.onvo.shared.people.rememberPeopleActions
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** The stories at the top of Home, for [me.onvo.navigation.Slot.HomeStories]. */
@Composable
internal fun StoryRowRoot() {
    val viewModel = koinViewModel<StoryRowViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val address = koinInject<PublicAddress>()
    val audience by rememberUpdatedState(ownAudience(hasStory = state.own != null))
    val people = rememberPeopleActions()
    val toasts = LocalToasts.current
    val now by rememberUpdatedState(state)
    var editing by remember { mutableStateOf<Story?>(null) }
    var blocking by remember { mutableStateOf<Author?>(null) }

    LifecycleStartEffect(viewModel) {
        viewModel.onIntent(StoryRowIntent.Appear)
        onStopOrDispose {}
    }
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                StoryRowEffect.DeleteFailed -> toasts.error(Strings.text("stories.deleteError"))
                is StoryRowEffect.Muted ->
                    toasts.muted(
                        effect.person.start,
                    ) { viewModel.onIntent(StoryRowIntent.Mute(effect.person, false)) }
            }
        }
    }
    val exits =
        remember(navigator, address) {
            StoryRowExits(
                onOpen = { person ->
                    val isOwn = person.id == now.own?.id
                    val first = if (isOwn) person.stories.first() else person.start
                    navigator.present(Sheet.Story(first.id, now.order(person), person.user.username))
                },
                onAdd = { navigator.present(Sheet.ComposeStory(StoryDraft())) },
                onRing = { navigator.present(Sheet.StoryRing()) },
                onProfile = { navigator.open(Route.Profile(it.handle)) },
                onShare = { navigator.present(Sheet.Share(it.toShareItem(address, it.game?.image, audience))) },
                onEdit = { editing = it },
                onReport = { story ->
                    navigator.asMember(SignInReason.React) { navigator.present(Sheet.Report(ReportKind.Story, story.id)) }
                },
                onBlock = { person -> navigator.asMember(SignInReason.React) { blocking = person } },
            )
        }
    StoryRowScreen(state, viewModel::onIntent, exits)
    editing?.let { CaptionRoot(it) { editing = null } }
    blocking?.let { person -> BlockDialog(person, { blocking = null }) { people.setBlocked(person, true) } }
    if (state.deleting != null) {
        DeleteStoryDialog({ viewModel.onIntent(StoryRowIntent.Delete) }, { viewModel.onIntent(StoryRowIntent.AskToDelete(null)) })
    }
}
