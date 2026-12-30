package me.onvo.feature.player.notices

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.dp
import me.onvo.core.text.Strings
import me.onvo.feature.player.session.PlayerPanel
import me.onvo.feature.player.session.PlayerWords
import me.onvo.feature.player.ui.PlayerState
import me.onvo.feature.player.ui.PlayerText
import me.onvo.play.contract.RoomChatTarget
import me.onvo.play.voice.VoiceMachine

/** What TalkBack should say because of a change, or null. Only one thing is worth it at a time. */
internal object PlayerNews {
    fun between(
        old: PlayerState,
        new: PlayerState,
        is24Hour: Boolean,
    ): String? {
        val before = old.session
        val now = new.session
        val issue = new.voice.micIssue
        val link = new.voice.link
        return when {
            now.notice !== before.notice && now.notice != null -> now.notice.text
            now.hostReturn != before.hostReturn && now.hostReturn != null ->
                Strings.text(if (now.hostReturn.isMine) "player.host.yours" else "player.host.away")
            now.release?.version != before.release?.version && now.release != null ->
                Strings.text("player.release.available", "version" to now.release.version)
            issue != old.voice.micIssue && issue != null -> Strings.text(PlayerWords.voiceIssue(issue))
            link != old.voice.link && link is VoiceMachine.Link.Failed -> Strings.text(PlayerWords.voiceIssue(link.issue))
            new.voice.mic != old.voice.mic && new.voice.mic == VoiceMachine.Mic.Live -> Strings.text("player.voice.micOn")
            new.voice.mic != old.voice.mic && old.voice.mic == VoiceMachine.Mic.Live -> Strings.text("player.voice.micOff")
            else -> message(old, new, is24Hour)
        }
    }

    /** What is on the screen, or would float over the game. Private messages only in their open conversation. */
    private fun message(
        old: PlayerState,
        new: PlayerState,
        is24Hour: Boolean,
    ): String? {
        val entry = new.chat.entries.lastOrNull() ?: return null
        if (entry.id ==
            old.chat.entries
                .lastOrNull()
                ?.id ||
            entry.isMine ||
            new.chat.isHidden(entry)
        ) {
            return null
        }
        val isOpen = new.panel == PlayerPanel.Chat && new.chat.target == entry.conversation
        val floats = new.chrome.showsFloatingChat && entry.conversation !is RoomChatTarget.Direct
        if (!isOpen && !floats) return null
        return Strings.text(
            "player.a11y.message",
            "name" to entry.senderName,
            "text" to entry.message.text,
            "time" to PlayerText.time(entry.sentAtMillis, is24Hour),
        )
    }
}

/** Says out loud what other people see happen: messages of the player, chat and voice. */
@Composable
internal fun PlayerAnnouncer(
    state: PlayerState,
    is24Hour: Boolean,
) {
    var last by remember(state.key) { mutableStateOf(state) }
    var words by remember(state.key) { mutableStateOf("") }
    if (last !== state) {
        PlayerNews.between(last, state, is24Hour)?.let { words = it }
        last = state
    }
    Box(
        Modifier.size(1.dp).clearAndSetSemantics {
            contentDescription = words
            liveRegion = LiveRegionMode.Polite
        },
    )
}
