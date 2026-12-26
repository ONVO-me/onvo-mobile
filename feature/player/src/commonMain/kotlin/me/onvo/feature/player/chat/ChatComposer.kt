package me.onvo.feature.player.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import me.onvo.design.components.ChipRow
import me.onvo.design.components.GrowingTextField
import me.onvo.design.components.Hint
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.IconButtonSurface
import me.onvo.design.controls.OnvoButton
import me.onvo.design.controls.pressable
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.feature.player.room.rememberTyped
import me.onvo.feature.player.ui.PlayerIntent
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.feature.player.ui.name
import me.onvo.feature.player.ui.photo
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.contract.RoomPerson

/** The field below the log. It says itself why nothing can be written. */
@Composable
internal fun ChatComposer(
    state: PlayerState,
    onIntent: (PlayerIntent) -> Unit,
) {
    val chat = state.chat
    val target = chat.target
    val isReady = chat.availability == ChatAvailability.Ready
    // Another conversation is another field, so nothing typed for one goes to the other.
    key(target) {
        val typed = rememberTyped(chat.draft) { onIntent(PlayerIntent.Draft(it)) }
        val send = {
            if (isReady && typed.text.isNotBlank()) {
                onIntent(PlayerIntent.Send(typed.text))
                typed.clear()
            }
        }
        val suggestions =
            if (isReady) {
                RoomMentions.suggestions(
                    typed.text,
                    state.session.people.values,
                    state.session.me?.id,
                )
            } else {
                emptyList()
            }
        Column(
            Modifier.fillMaxWidth().padding(vertical = OnvoSpacing.sm),
            Arrangement.spacedBy(6.dp),
        ) {
            AnimatedVisibility(suggestions.isNotEmpty(), enter = OnvoTheme.motion.unfold, exit = OnvoTheme.motion.fold) {
                MentionRow(suggestions) { typed.type(RoomChatModel.clipped(RoomMentions.insert(typed.text, it))) }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = OnvoSpacing.page), Arrangement.spacedBy(6.dp)) {
                val hidden = (target as? RoomChatTarget.Direct)?.seat?.takeIf { it in chat.hiddenSeats }
                if (hidden != null) {
                    Hint(tr("player.chat.hidePlayer") + " · " + state.name(hidden), icon = OnvoIcon.EyeOff)
                    OnvoButton(
                        tr("player.chat.showPlayer"),
                        { onIntent(PlayerIntent.HideMessages(hidden, false)) },
                        kind = ButtonKind.Secondary,
                        size = ButtonSize.Small,
                    )
                }
                val left = RoomChatModel.MAX_LENGTH - typed.text.length
                if (left < 40) {
                    Text(
                        tr("player.chat.left", "count" to left),
                        color = OnvoTheme.colors.textSecondary,
                        style = OnvoTheme.type.caption.tabular(),
                    )
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(OnvoSpacing.sm), Alignment.Bottom) {
                    Box(
                        Modifier
                            .weight(1f)
                            .heightIn(min = OnvoSize.touch)
                            .background(OnvoTheme.colors.fill, OnvoShape.xxl)
                            .padding(horizontal = OnvoSpacing.lg, vertical = 11.dp),
                        Alignment.CenterStart,
                    ) {
                        GrowingTextField(
                            typed.text,
                            { typed.type(RoomChatModel.clipped(it)) },
                            PlayerText.placeholder(chat.availability, target),
                            Modifier.fillMaxWidth(),
                            maxLines = 4,
                            enabled = isReady,
                            style = OnvoTheme.type.callout,
                            onSend = send,
                        )
                    }
                    IconButton(
                        OnvoIcon.ArrowUp,
                        tr("player.chat.send"),
                        send,
                        surface = IconButtonSurface.Action,
                        enabled = isReady && typed.text.isNotBlank(),
                        size = OnvoSize.touch,
                    )
                }
            }
        }
    }
}

/** People of the room whose name fits what is typed after an at sign. */
@Composable
private fun MentionRow(
    people: List<RoomPerson>,
    onPick: (RoomPerson) -> Unit,
) {
    val label = tr("player.chat.mentions")
    ChipRow(Modifier.semantics { contentDescription = label }) {
        for (person in people) {
            key(person.id) {
                Row(
                    Modifier
                        .pressable({ onPick(person) }, shape = OnvoShape.pill)
                        .background(OnvoTheme.colors.cardRaised, OnvoShape.pill)
                        .heightIn(min = 40.dp)
                        .padding(start = 6.dp, end = 14.dp),
                    Arrangement.spacedBy(8.dp),
                    Alignment.CenterVertically,
                ) {
                    Avatar(person.photo, person.name, Modifier.size(28.dp), size = 28.dp)
                    Label(PlayerText.handle(person.username), color = OnvoTheme.colors.text)
                }
            }
        }
    }
}
