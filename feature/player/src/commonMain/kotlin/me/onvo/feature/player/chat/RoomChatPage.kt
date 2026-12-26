package me.onvo.feature.player.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import me.onvo.design.components.Chip
import me.onvo.design.components.ChipRow
import me.onvo.design.components.EmptyState
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.controls.UnreadDot
import me.onvo.feature.player.notices.LocalNow
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.sheet.PanelPrompts
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.play.contract.RoomSnapshot

/** The room's chat: one log per conversation, and the field to write in. */
@Composable
internal fun RoomChatPage(
    state: PlayerState,
    prompts: PanelPrompts,
    onIntent: (PlayerIntent) -> Unit,
) {
    val room = state.room
    if (room == null) {
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            EmptyState(
                tr("player.chat.title"),
                icon = OnvoIcon.Chat,
                message = tr("player.chat.joinHint"),
            ) { OnvoButton(tr("player.chat.find"), { onIntent(PlayerIntent.Show(PlayerPanel.Room)) }) }
        }
        return
    }
    val send by rememberUpdatedState(onIntent)
    DisposableEffect(Unit) {
        send(PlayerIntent.ChatVisible(true))
        onDispose { send(PlayerIntent.ChatVisible(false)) }
    }
    Column(Modifier.fillMaxSize()) {
        ConversationBar(state, room, onIntent)
        // Every conversation keeps its own place in the log.
        key(state.chat.target) { ChatLog(state, prompts, Modifier.weight(1f), onIntent) }
        ChatComposer(state, onIntent)
    }
}

/** Room, group, and everybody this player can write to alone. */
@Composable
private fun ConversationBar(
    state: PlayerState,
    room: RoomSnapshot,
    onIntent: (PlayerIntent) -> Unit,
) {
    val chat = state.chat
    // With the room alone there is nothing to choose.
    if (chat.conversations.size <= 1) return
    val label = tr("player.chat.conversation")
    val unread = tr("player.a11y.unread")
    ChipRow(Modifier.padding(vertical = OnvoSpacing.xs).semantics { contentDescription = label }) {
        for (target in chat.conversations) {
            key(target) {
                val isUnread = target in chat.unreadTargets
                Box {
                    Chip(
                        PlayerText.conversation(target, room, state::name),
                        { onIntent(PlayerIntent.Conversation(target)) },
                        if (isUnread) Modifier.semantics { stateDescription = unread } else Modifier,
                        isOn = target == chat.target,
                    )
                    if (isUnread) UnreadDot(Modifier.align(Alignment.TopEnd))
                }
            }
        }
    }
}

@Composable
private fun ChatLog(
    state: PlayerState,
    prompts: PanelPrompts,
    modifier: Modifier,
    onIntent: (PlayerIntent) -> Unit,
) {
    val clock = LocalNow.current
    val messages = state.chat.messages()
    // The newest message is the first item, so the log starts and stays at its end by itself.
    val rows = remember(messages) { ChatRuns.rows(messages, clock()).asReversed() }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val isAtEnd by remember { derivedStateOf { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset < NEAR_END } }
    var hasNew by remember { mutableStateOf(false) }
    val newest = rows.firstOrNull()?.entry
    var last by remember { mutableStateOf(newest?.id) }
    LaunchedEffect(newest?.id) {
        if (newest == null || newest.id == last) return@LaunchedEffect
        last = newest.id
        // The list keeps what is being read in place. Only somebody at the end moves on with the log.
        if (newest.isMine || list.firstVisibleItemIndex <= 1) list.animateScrollToItem(0) else hasNew = true
    }
    LaunchedEffect(isAtEnd) { if (isAtEnd) hasNew = false }
    Box(modifier.fillMaxWidth()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            list,
            PaddingValues(horizontal = OnvoSpacing.page, vertical = OnvoSpacing.sm),
            reverseLayout = true,
        ) {
            items(rows, key = { it.id }) { row -> ChatBubble(state, row, prompts, onIntent, Modifier.animateItem()) }
        }
        if (rows.isEmpty()) {
            Column(
                Modifier.align(Alignment.Center).padding(OnvoSpacing.xl),
                Arrangement.spacedBy(4.dp),
                Alignment.CenterHorizontally,
            ) {
                Text(
                    tr("player.chat.empty"),
                    color = OnvoTheme.colors.textSecondary,
                    style = OnvoTheme.type.callout,
                    textAlign = TextAlign.Center,
                )
                Text(
                    tr("player.chat.notSaved"),
                    color = OnvoTheme.colors.textTertiary,
                    style = OnvoTheme.type.meta,
                    textAlign = TextAlign.Center,
                )
            }
        }
        AnimatedVisibility(
            hasNew,
            Modifier.align(Alignment.BottomCenter).padding(bottom = OnvoSpacing.sm),
            enter = OnvoTheme.motion.rise,
            exit = OnvoTheme.motion.sink,
        ) {
            OnvoButton(
                tr("player.chat.newMessages"),
                { scope.launch { list.animateScrollToItem(0) } },
                icon = OnvoIcon.ArrowDown,
                size = ButtonSize.Small,
            )
        }
    }
}

/** A finger rarely stops exactly at the end. In pixels. */
private const val NEAR_END = 24
