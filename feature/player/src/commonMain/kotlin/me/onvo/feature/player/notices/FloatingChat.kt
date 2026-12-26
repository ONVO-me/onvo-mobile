package me.onvo.feature.player.notices

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import me.onvo.design.controls.pressable
import me.onvo.design.glass.GlassVariant
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.chat.ChatAvailability
import me.onvo.feature.player.chat.ChatEntry
import me.onvo.feature.player.ui.PlayerGeometry
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.play.contract.RoomChatTarget

private val LIFETIME = 6.seconds

/** Short phrases for people who play with both hands. */
internal val quickReplies: ImmutableList<String> =
    persistentListOf("hello", "ready", "wait", "follow", "help", "nice", "again")

/**
 * The newest messages of the room over the game, for people who do not want to open the chat. The
 * lines take no touches, and private messages never appear here. Only the small button below them
 * does something: it offers quick replies.
 */
@Composable
internal fun FloatingChat(
    state: PlayerState,
    geometry: PlayerGeometry,
    onIntent: (PlayerIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lines = state.chat.floating
    val canReply = state.chat.availability == ChatAvailability.Ready && state.chat.quickTarget != null
    // The names of the group are the same for all lines.
    val group =
        state.room
            ?.audience
            ?.group
            ?.label
    Column(modifier.widthIn(max = geometry.floatingWidth.dp), Arrangement.spacedBy(6.dp), Alignment.Start) {
        for (entry in lines) {
            key(entry.id) {
                LaunchedEffect(Unit) {
                    delay(LIFETIME)
                    onIntent(PlayerIntent.DropFloating(entry.id))
                }
                FloatingLine(entry, group, isShort = geometry.isShort)
            }
        }
        if (canReply && (lines.isNotEmpty() || state.chrome.showsQuickReplies)) QuickReplies(state.chrome.showsQuickReplies, onIntent)
    }
}

/** A message rises into place. It needs no words for TalkBack, which hears it from the announcer. */
@Composable
private fun FloatingLine(
    entry: ChatEntry,
    group: String?,
    isShort: Boolean,
) {
    val isShown = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(isShown, enter = OnvoTheme.motion.rise, exit = OnvoTheme.motion.sink) {
        val sender = if (entry.conversation == RoomChatTarget.Group) PlayerText.line(group, entry.senderName) else entry.senderName
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = OnvoTheme.colors.action, fontWeight = FontWeight.Bold)) { append("\u2068$sender\u2069 ") }
                append(entry.message.text)
            },
            Modifier
                .clearAndSetSemantics {}
                .background(Color.Black.copy(alpha = 0.76f), OnvoShape.lg)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            color = OnvoTheme.colors.text,
            style = OnvoTheme.type.meta,
            maxLines = if (isShort) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuickReplies(
    isOpen: Boolean,
    onIntent: (PlayerIntent) -> Unit,
) {
    val title = tr("player.quick.label")
    if (!isOpen) {
        Row(
            Modifier
                .pressable({ onIntent(PlayerIntent.QuickReplies(true)) }, title, shape = OnvoShape.pill)
                .background(Color.Black.copy(alpha = 0.45f), OnvoShape.pill)
                .glass(GlassVariant.Clear, OnvoShape.pill)
                .heightIn(min = 40.dp)
                .padding(horizontal = OnvoSpacing.md),
            Arrangement.spacedBy(6.dp),
            Alignment.CenterVertically,
        ) {
            Icon(OnvoIcon.Chat, null, size = 17.dp, tint = Color.White)
            Label(tr("player.quick.open"), color = Color.White)
        }
        return
    }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).semantics { contentDescription = title },
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        for (reply in quickReplies) {
            val text = tr("player.quick.$reply")
            Label(
                text,
                Modifier
                    .pressable({ onIntent(PlayerIntent.Send(text, isQuick = true)) }, shape = OnvoShape.pill)
                    .background(OnvoTheme.colors.sheet.copy(alpha = 0.92f), OnvoShape.pill)
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                color = OnvoTheme.colors.text,
            )
        }
    }
}
