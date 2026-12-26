package me.onvo.shared.cards.share

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.map
import me.onvo.core.state.LoadState
import me.onvo.design.components.Hint
import me.onvo.design.components.HintTone
import me.onvo.design.components.InlineErrorState
import me.onvo.design.components.SearchField
import me.onvo.design.components.SkeletonCircle
import me.onvo.design.components.SkeletonLine
import me.onvo.design.components.SkeletonList
import me.onvo.design.components.SkeletonRow
import me.onvo.design.components.isLargeText
import me.onvo.design.components.skeleton
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatID
import me.onvo.domain.chats.OutboxMessage
import me.onvo.domain.session.me
import me.onvo.navigation.LocalNavigator
import me.onvo.navigation.Navigator
import me.onvo.navigation.Route
import me.onvo.shared.cards.cardServices

/**
 * People and groups to send something to, with one tap each. Typing looks for others. It brings
 * the search field with it and has the margins of a page.
 *
 *     RecipientStrip(Parcel(message, card))
 *     RecipientStrip(Parcel(address))          // a post, a story or a profile
 *
 * @param onFailure for a sheet that wants to look again at what it shares.
 */
@Composable
fun RecipientStrip(
    parcel: Parcel,
    modifier: Modifier = Modifier,
    onFailure: (OutboxMessage.Failure) -> Unit = {},
) {
    val services = cardServices() ?: return
    val navigator = LocalNavigator.current
    val haptics = rememberHaptics()
    val model =
        remember(services) {
            val blocked = services.follows.relationships.map { it.blocked }
            RecipientsModel(services.scope, services.chats, services.people, services.session.me?.id, blocked)
        }
    val state by model.state.collectAsStateWithLifecycle(RecipientsState())
    val failed by rememberUpdatedState(onFailure)
    LaunchedEffect(model) { model.load() }
    RecipientStripContent(
        state,
        onSearch = model::search,
        onRetry = { if (state.found == null) model.load() else model.search(state.query) },
        onRecipient = { recipient ->
            if (state.progress[recipient.id] == SendProgress.Sent) {
                navigator.openChat(recipient)
            } else {
                model.send(parcel, recipient) { failure ->
                    if (failure == null) {
                        haptics.success()
                    } else {
                        haptics.failure()
                        failed(failure)
                    }
                }
            }
        },
        modifier,
    )
}

private fun Navigator.openChat(recipient: Recipient) {
    dismiss()
    when (val id = recipient.id) {
        is ChatID.Direct -> open(Route.Direct((recipient.kind as? Recipient.Kind.Person)?.person?.username ?: id.userId))
        is ChatID.Group -> open(Route.Group(id.groupId))
    }
}

@Composable
fun RecipientStripContent(
    state: RecipientsState,
    onSearch: (String) -> Unit,
    onRetry: () -> Unit,
    onRecipient: (Recipient) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.md)) {
        SearchField(
            state.query,
            onSearch,
            tr("invite.find"),
            Modifier.padding(horizontal = OnvoSpacing.page),
            isLoading = state.isSearching,
        )
        val found = state.found
        if (found == null) Suggestions(state, onRetry, onRecipient) else Results(found, state, onRetry, onRecipient)
        AnimatedVisibility(state.problem != null, enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
            Hint(
                tr(if (state.problem == OutboxMessage.Failure.RoomClosed) "rooms.state.gone" else "invite.failed"),
                Modifier.padding(horizontal = OnvoSpacing.page).semantics { liveRegion = LiveRegionMode.Polite },
                OnvoIcon.Alert,
                HintTone.Danger,
            )
        }
    }
}

@Composable
private fun Suggestions(
    state: RecipientsState,
    onRetry: () -> Unit,
    onRecipient: (Recipient) -> Unit,
) {
    when (val suggested = state.suggested) {
        LoadState.Idle, LoadState.Loading ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clipToBounds()
                    .padding(horizontal = OnvoSpacing.page)
                    .skeleton(),
                Arrangement.spacedBy(OnvoSpacing.md),
            ) {
                repeat(5) {
                    Column(Modifier.width(64.dp), Arrangement.spacedBy(OnvoSpacing.sm), Alignment.CenterHorizontally) {
                        SkeletonCircle(size = 60.dp)
                        SkeletonLine(width = 44.dp, height = 10.dp)
                    }
                }
            }
        is LoadState.Failed -> InlineErrorState(suggested.problem, onRetry)
        is LoadState.Loaded ->
            if (isLargeText()) {
                // A name under a face would not fit at these sizes.
                Rows(suggested.content.take(MOST_ROWS), state, onRecipient)
            } else if (suggested.content.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = OnvoSpacing.page - 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.xs),
                ) {
                    items(suggested.content, key = { it.key }) { RecipientFace(it, state.progress[it.id], { onRecipient(it) }) }
                }
            }
    }
}

@Composable
private fun Results(
    found: LoadState<List<Recipient>>,
    state: RecipientsState,
    onRetry: () -> Unit,
    onRecipient: (Recipient) -> Unit,
) {
    when (found) {
        LoadState.Idle, LoadState.Loading -> SkeletonList(3) { SkeletonRow() }
        is LoadState.Failed -> InlineErrorState(found.problem, onRetry)
        is LoadState.Loaded ->
            if (found.content.isNotEmpty()) {
                Rows(found.content, state, onRecipient)
            } else if (!state.isSearching) {
                Hint(tr("invite.nobody"), Modifier.padding(horizontal = OnvoSpacing.page))
            }
    }
}

@Composable
private fun Rows(
    list: List<Recipient>,
    state: RecipientsState,
    onRecipient: (Recipient) -> Unit,
) {
    // The sheet around it scrolls, and the lists are short.
    Column { list.forEach { RecipientRow(it, state.progress[it.id], { onRecipient(it) }) } }
}

private const val MOST_ROWS = 8
