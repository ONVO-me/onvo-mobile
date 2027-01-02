package me.onvo.feature.stories.sheets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import me.onvo.design.controls.ConfirmDialog
import me.onvo.design.controls.LocalToasts
import me.onvo.design.controls.OnvoSheet
import me.onvo.design.controls.SheetStyle
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.text.tr
import me.onvo.domain.people.Author
import me.onvo.domain.stories.Story
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.ReportKind
import me.onvo.navigation.Route
import me.onvo.navigation.Sheet
import me.onvo.navigation.SignInReason
import me.onvo.platform.system.Clipboard
import me.onvo.shared.people.handle
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun CommentsRoot(
    story: Story,
    isClosed: Boolean,
    onDismiss: () -> Unit,
) = OnvoSheet(onDismiss, SheetStyle.Tall) {
    val viewModel = koinViewModel<CommentsViewModel>(key = "comments-${story.id}-$isClosed") { parametersOf(story.id, isClosed) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    val clipboard = koinInject<Clipboard>()
    val toasts = LocalToasts.current
    val likeError = tr("stories.like.error")
    val deleteError = tr("feed.delete.failed")
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                CommentsEffect.LikeFailed -> toasts.error(likeError)
                CommentsEffect.DeleteFailed -> toasts.error(deleteError)
            }
        }
    }
    // Comments have no live updates.
    WhileOnScreen(viewModel) {
        viewModel.onIntent(CommentsIntent.Load)
        while (true) {
            delay(20_000)
            viewModel.onIntent(CommentsIntent.Look)
        }
    }
    val exits =
        remember(navigator, clipboard) {
            CommentsExits(
                onPerson = { navigator.open(Route.Profile(it.handle)) },
                onReport = { person ->
                    navigator.asMember(SignInReason.React) { navigator.present(Sheet.Report(ReportKind.User, person.id)) }
                },
                onLink = navigator::openUrl,
                onCopy = clipboard::copy,
                asMember = { navigator.asMember(SignInReason.React, it) },
            )
        }
    CommentsSheet(story, state, viewModel::onIntent, exits)
}

@Composable
internal fun ActivityRoot(
    story: Story,
    showsLikes: Boolean,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) = OnvoSheet(onDismiss, SheetStyle.Tall) {
    val viewModel = koinViewModel<ActivityViewModel>(key = "activity-${story.id}") { parametersOf(story.id) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigator = LocalNavigator.current
    LaunchedEffect(viewModel, showsLikes) { viewModel.onIntent(ActivityIntent.Choose(showsLikes)) }
    WhileOnScreen(viewModel) {
        while (true) {
            delay(8_000)
            viewModel.onIntent(ActivityIntent.Load)
        }
    }
    ActivitySheet(state, viewModel::onIntent, onShare, onPerson = { person: Author -> navigator.open(Route.Profile(person.handle)) })
}

@Composable
internal fun CaptionRoot(
    story: Story,
    onDismiss: () -> Unit,
) {
    val viewModel = koinViewModel<CaptionViewModel>(key = "caption-${story.id}-${story.caption.hashCode()}") { parametersOf(story) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val haptics = rememberHaptics()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is CaptionEffect.Close -> {
                    if (effect.isSaved) haptics.success()
                    onDismiss()
                }
                CaptionEffect.Failed -> haptics.failure()
            }
        }
    }
    OnvoSheet({ viewModel.onIntent(CaptionIntent.Close) }, canDismiss = !state.isSaving) { CaptionSheet(state, viewModel::onIntent) }
}

/** Nothing brings a story back, so both the row and the viewer ask first. */
@Composable
internal fun DeleteStoryDialog(
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) = ConfirmDialog(
    tr("stories.deleteConfirmTitle"),
    message = tr("stories.deleteConfirmBody"),
    confirmTitle = tr("stories.delete"),
    onConfirm = onDelete,
    onDismiss = onDismiss,
    isDestructive = true,
)

@Composable
private fun WhileOnScreen(
    key: Any,
    block: suspend () -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(key, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { block() } }
}
