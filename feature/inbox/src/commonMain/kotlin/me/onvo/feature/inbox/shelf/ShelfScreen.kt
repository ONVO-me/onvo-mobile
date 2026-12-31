package me.onvo.feature.inbox.shelf

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.components.OfflineBanner
import me.onvo.design.components.PullToRefresh
import me.onvo.design.controls.OnvoPage
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.rememberTopBarState
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.domain.questions.QuestionShelf
import me.onvo.feature.inbox.list.InboxConfirmationDialog
import me.onvo.feature.inbox.list.InboxMenuContext
import me.onvo.feature.inbox.list.InboxRowEffects
import me.onvo.feature.inbox.list.column
import me.onvo.feature.inbox.list.inboxRows
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Route
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Archived questions, or the ones this person asked. */
@Composable
fun ShelfRoot(shelf: QuestionShelf) {
    val model = koinViewModel<ShelfViewModel>(key = shelf.name) { parametersOf(shelf) }
    val state by model.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(model) {
        model.onIntent(ShelfIntent.Visible(true))
        onStopOrDispose { model.onIntent(ShelfIntent.Visible(false)) }
    }
    InboxRowEffects(model.effects) { model.onIntent(ShelfIntent.Row(it)) }
    val navigator = LocalNavigator.current
    val chosen by navigator.chosen.collectAsState()
    ShelfScreen(state, model::onIntent, navigator::back, chosen = chosen)
}

@Composable
internal fun ShelfScreen(
    state: ShelfState,
    onIntent: (ShelfIntent) -> Unit,
    onBack: () -> Unit,
    list: LazyListState = rememberLazyListState(),
    chosen: Route? = null,
) {
    val titleKey =
        when (state.shelf) {
            QuestionShelf.Received -> "inbox.title"
            QuestionShelf.Archive -> "inbox.tab.archive"
            QuestionShelf.Sent -> "inbox.tab.sent"
            QuestionShelf.Answered -> "inbox.tab.answered"
        }
    val emptyArt =
        when (state.shelf) {
            QuestionShelf.Received -> EmptyArt.Inbox
            QuestionShelf.Archive -> EmptyArt.Archive
            QuestionShelf.Sent -> EmptyArt.Sent
            QuestionShelf.Answered -> EmptyArt.Inbox
        }
    val emptyKey =
        when (state.shelf) {
            QuestionShelf.Received -> "inbox.empty"
            QuestionShelf.Archive -> "inbox.archiveEmpty"
            QuestionShelf.Sent -> "inbox.sentEmpty"
            QuestionShelf.Answered -> "inbox.answeredEmpty"
        }
    OnvoPage(
        topBar = {
            OnvoTopBar(
                tr(titleKey),
                onBack = onBack,
                state = rememberTopBarState(list),
            )
        },
    ) { padding ->
        PullToRefresh(state.list.isRefreshing, { onIntent(ShelfIntent.Refresh) }, topInset = padding.calculateTopPadding()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = list,
                contentPadding = padding,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item("offline") { OfflineBanner(Modifier.column(), tr("inbox.list.offline")) }
                inboxRows(
                    list = state.list,
                    context = InboxMenuContext(state.hasPlus, state.blocked),
                    onRetry = { onIntent(ShelfIntent.Retry) },
                    onLoadMore = { onIntent(ShelfIntent.LoadMore) },
                    onIntent = { onIntent(ShelfIntent.Row(it)) },
                    chosen = chosen,
                ) {
                    EmptyState(
                        art = emptyArt,
                        title = tr(emptyKey),
                        modifier = Modifier.padding(top = OnvoSpacing.xxl),
                    )
                }
            }
        }
    }
    InboxConfirmationDialog(state.confirmation) { onIntent(ShelfIntent.Row(it)) }
}
