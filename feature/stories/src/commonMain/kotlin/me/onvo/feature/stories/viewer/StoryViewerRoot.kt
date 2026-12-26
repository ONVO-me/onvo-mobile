package me.onvo.feature.stories.viewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import me.onvo.core.text.Strings
import me.onvo.design.controls.LocalStage
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.Toast
import me.onvo.design.controls.ToastCenter
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.theme.LocalLanguage
import me.onvo.design.theme.LocalReduceMotion
import me.onvo.design.theme.OnvoTheme
import me.onvo.design.theme.SystemBars
import me.onvo.design.theme.rememberSystemAppearance
import me.onvo.domain.account.PreferencesRepository
import me.onvo.domain.account.SafetyPreference
import me.onvo.domain.play.PlayCenter
import me.onvo.domain.play.PlayStage
import me.onvo.domain.stories.Story
import me.onvo.domain.stories.StoryMutes
import me.onvo.feature.stories.platform.KeepScreenOn
import me.onvo.feature.stories.platform.isReadAloud
import me.onvo.feature.stories.sheets.ActivityRoot
import me.onvo.feature.stories.sheets.CaptionRoot
import me.onvo.feature.stories.sheets.CommentsRoot
import me.onvo.feature.stories.sheets.DeleteStoryDialog
import me.onvo.feature.stories.sheets.StoryMenuAction
import me.onvo.feature.stories.sheets.StoryMenuFacts
import me.onvo.feature.stories.sheets.StoryMenuSheet
import me.onvo.feature.stories.sheets.toShareItem
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Navigator
import me.onvo.navigation.PublicAddress
import me.onvo.navigation.ReportKind
import me.onvo.navigation.Route
import me.onvo.navigation.ShareItem
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.navigation.StoryDraft
import me.onvo.shared.people.BlockDialog
import me.onvo.shared.people.handle
import me.onvo.shared.people.rememberPeopleActions
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** The viewer as the content of a [me.onvo.navigation.SheetStyle.Stage]. */
@Composable
internal fun StoryViewerRoot(target: Sheet.Story) {
    val viewModel = koinViewModel<StoryViewerViewModel>(key = "story-${target.hashCode()}") { parametersOf(target) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val door = LocalStoryDoor.current
    val stage = LocalStage.current
    val scope = rememberCoroutineScope()
    val isReduced = LocalReduceMotion.current
    val motion = remember(door, isReduced) { StoryMotion(scope, isReduced, door) }
    val isReading = isReadAloud()
    val onIntent = viewModel::onIntent

    // The card is there when the viewer opens, so that the picture grows out of the ring.
    val person = state.playback?.person
    LaunchedEffect(motion, person != null || state.absence != null) { motion.enter(person) }
    val last by rememberUpdatedState(person)
    val isClosing = stage?.isClosing == true
    LaunchedEffect(isClosing) {
        if (!isClosing) return@LaunchedEffect
        motion.leave(last)
        stage?.gone()
    }

    LifecycleResumeEffect(viewModel) {
        onIntent(StoryViewerIntent.Pause(StoryPause.Inactive, false))
        onPauseOrDispose { onIntent(StoryViewerIntent.Pause(StoryPause.Inactive, true)) }
    }
    val isCovered = stage?.isCovered == true || isClosing
    LaunchedEffect(isCovered) { onIntent(StoryViewerIntent.Pause(StoryPause.Covered, isCovered)) }
    KeepScreenOn(state.playback?.isRunning == true)
    StoryNewsToasts(viewModel, navigator)
    CloseForGame(navigator::dismiss)

    val share = rememberStorySharing(navigator, state)
    val exits =
        remember(navigator, share) {
            StoryExits(
                onClose = navigator::dismiss,
                onProfile = { navigator.open(Route.Profile(it)) },
                onLink = navigator::openUrl,
                onShare = share,
                onSignIn = { navigator.asMember(SignInReason.React) {} },
            )
        }
    SystemBars(isDark = true)
    OnvoTheme(
        isDark = true,
        language = LocalLanguage.current,
        highContrast = rememberSystemAppearance().highContrast,
        reduceMotion = isReduced,
    ) {
        StoryScreen(state, motion, viewModel.clock, onIntent, exits, isReading = isReading, backProgress = {
            stage?.backProgress ?: 0f
        }) { story, ref ->
            StoryGame(story, ref)
        }
    }
    // In the colors of the app: they are pages of their own.
    val story = state.story
    if (story != null) StoryPanels(story, state, navigator, onIntent, exits)
}

/** A game that starts from a story lies in the app, under this viewer. One that waits as a capsule changes nothing. */
@Composable
private fun CloseForGame(onClose: () -> Unit) {
    val play = koinInject<PlayCenter>()
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(play) {
        play.stage
            .drop(1)
            .filter { it == PlayStage.FullScreen }
            .collect { close() }
    }
}

/** How to tell the share sheet about a story. Only the author hears that a link does not open for everybody. */
@Composable
internal fun rememberStorySharing(
    navigator: Navigator,
    state: StoryViewerState,
): (Story) -> Unit {
    val address = koinInject<PublicAddress>()
    val audience = ownAudience(hasStory = state.story?.let(state::isOwn) == true)
    val now by rememberUpdatedState(state)
    val reach by rememberUpdatedState(audience)
    return remember(navigator, address) {
        { story ->
            navigator.present(Sheet.Share(story.toShareItem(address, now.art[story.id], if (now.isOwn(story)) reach else null)))
        }
    }
}

/**
 * Who can open the own stories, or null when everybody can.
 *
 * @param hasStory there is an own story to share, so the answer is needed soon.
 */
@Composable
internal fun ownAudience(hasStory: Boolean): ShareItem.Audience? {
    val repository = koinInject<PreferencesRepository>()
    val preferences by repository.preferences.collectAsStateWithLifecycle()
    LaunchedEffect(repository, hasStory) { if (hasStory) repository.loadPreferences() }
    val shown = preferences.shown ?: return null
    return when {
        shown.isPrivate -> ShareItem.Audience.Followers
        !shown[SafetyPreference.StoriesForGuests] -> ShareItem.Audience.Members
        else -> null
    }
}

@Composable
private fun StoryPanels(
    story: Story,
    state: StoryViewerState,
    navigator: Navigator,
    onIntent: (StoryViewerIntent) -> Unit,
    exits: StoryExits,
) {
    val close = { onIntent(StoryViewerIntent.Show(null)) }
    val isOver = state.isOver(story.id)
    when (val panel = state.panel) {
        StoryPanel.Menu -> StoryMenu(story, state, navigator, onIntent, exits, close)
        StoryPanel.Comments -> CommentsRoot(story, isOver, close)
        is StoryPanel.Activity -> ActivityRoot(story, panel.showsLikes, { exits.onShare(story) }, close)
        StoryPanel.Caption -> CaptionRoot(story, close)
        StoryPanel.Manage -> StoryInviteManager(story, close)
        null -> Unit
    }
    val dismiss = { onIntent(StoryViewerIntent.Ask(null)) }
    val people = rememberPeopleActions()
    when (state.question) {
        StoryQuestion.Delete -> DeleteStoryDialog({ onIntent(StoryViewerIntent.Delete) }, dismiss)
        // The viewer goes on to the next person by itself as soon as the block shows.
        StoryQuestion.Block -> BlockDialog(story.user, dismiss) { people.setBlocked(story.user, true) }
        null -> Unit
    }
}

@Composable
private fun StoryMenu(
    story: Story,
    state: StoryViewerState,
    navigator: Navigator,
    onIntent: (StoryViewerIntent) -> Unit,
    exits: StoryExits,
    close: () -> Unit,
) {
    val mutes = koinInject<StoryMutes>()
    val muted by mutes.people.collectAsStateWithLifecycle()
    val isMuted = story.user.id in muted
    val toasts = LocalToasts.current
    val facts =
        StoryMenuFacts(
            isOwn = state.isOwn(story),
            isOver = state.isOver(story.id),
            isMember = state.isMember,
            canAdd = state.canAdd,
            canManage = story.canBeManaged,
            hasPicture = story.imageUrl != null && !state.isSaving,
            isMuted = isMuted,
        )
    OnvoSheet(close) {
        StoryMenuSheet(story, facts) { action ->
            close()
            when (action) {
                StoryMenuAction.Add -> navigator.present(Sheet.ComposeStory(StoryDraft()))
                StoryMenuAction.Share -> exits.onShare(story)
                StoryMenuAction.Caption -> onIntent(StoryViewerIntent.Show(StoryPanel.Caption))
                StoryMenuAction.Manage -> onIntent(StoryViewerIntent.Show(StoryPanel.Manage))
                StoryMenuAction.Save -> onIntent(StoryViewerIntent.SavePicture)
                StoryMenuAction.Profile -> exits.onProfile(story.user.handle)
                StoryMenuAction.Mute -> {
                    mutes.set(story.user.id, !isMuted)
                    if (!isMuted) toasts.muted(story) { mutes.set(story.user.id, false) }
                }
                StoryMenuAction.Delete -> onIntent(StoryViewerIntent.Ask(StoryQuestion.Delete))
                StoryMenuAction.Report ->
                    navigator.asMember(SignInReason.React) { navigator.present(Sheet.Report(ReportKind.Story, story.id)) }
                StoryMenuAction.Block -> onIntent(StoryViewerIntent.Ask(StoryQuestion.Block))
                StoryMenuAction.Close -> exits.onClose()
            }
        }
    }
}

internal fun ToastCenter.muted(
    story: Story,
    onUndo: () -> Unit,
) = success(
    Strings.text("stories.mute.done", "username" to story.user.username),
    Toast.Action(Strings.text("stories.mute.back"), onUndo),
)

@Composable
private fun StoryNewsToasts(
    viewModel: StoryViewerViewModel,
    navigator: Navigator,
) {
    val toasts = LocalToasts.current
    val haptics = rememberHaptics()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                StoryViewerEffect.Close -> navigator.dismiss()
                is StoryViewerEffect.ReplySent -> {
                    haptics.success()
                    val chat = Toast.Action(Strings.text("invite.openChat")) { navigator.open(Route.Direct(effect.person.handle)) }
                    toasts.success(Strings.text("stories.private.sent"), chat)
                }
                is StoryViewerEffect.Tell -> {
                    if (effect.news.isGood) haptics.success() else haptics.failure()
                    val words = Strings.text(effect.news.key)
                    if (effect.news.isGood) toasts.success(words) else toasts.error(words)
                }
            }
        }
    }
}

private val StoryNews.key: String
    get() =
        when (this) {
            StoryNews.EndedBeforeReply -> "stories.private.ended"
            StoryNews.LikeFailed -> "stories.like.error"
            StoryNews.TooFast -> "toast.rateLimited"
            StoryNews.Offline -> "stories.viewer.offlineAction"
            StoryNews.DeleteFailed -> "stories.deleteError"
            StoryNews.PictureSaved -> "stories.save.done"
            StoryNews.PictureNotSaved -> "stories.save.failed"
            StoryNews.PictureNotAllowed -> "stories.save.denied"
        }
