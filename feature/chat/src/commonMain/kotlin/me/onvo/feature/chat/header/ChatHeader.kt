package me.onvo.feature.chat.header

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.onvo.core.format.OnvoFormat
import me.onvo.design.controls.IconButton
import me.onvo.design.controls.MenuEntry
import me.onvo.design.controls.OnvoMenu
import me.onvo.design.controls.OnvoTopBar
import me.onvo.design.controls.TopBarState
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.GroupAvatar
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatThreadState
import me.onvo.feature.chat.ChatState
import me.onvo.shared.people.AuthorAvatar
import me.onvo.shared.people.AuthorName
import me.onvo.shared.people.AuthorRing

/** What the top of a chat can start. */
internal interface ChatHeaderActions {
    fun back()

    /** The profile, or the members of the group. */
    fun openInfo()

    fun openPreferences()

    fun openThemes()

    fun setMuted(isMuted: Boolean)

    fun report()

    fun block()

    fun unblock()

    fun leave()

    fun deleteChat()

    /** Opens a room and sends its invitation here. */
    fun openRoom()

    /** A call for players, without a room yet. */
    fun inviteToGame()

    /** The room this device sits in. */
    fun inviteToCurrentRoom()
}

/** Whom the chat is with, a game together, and everything else in a menu. */
@Composable
internal fun ChatHeader(
    state: ChatState,
    scroll: TopBarState,
    currentRoom: String?,
    actions: ChatHeaderActions,
) {
    val thread = state.thread
    val isKnown = thread != null && (thread.person != null || thread.group != null) && state.stage != ChatState.Stage.Gone
    OnvoTopBar(
        title = thread?.name.orEmpty(),
        onBack = actions::back,
        state = scroll,
        isLarge = false,
        titleContent = { if (thread != null && isKnown) Title(thread, actions::openInfo) },
    ) {
        if (thread == null || !isKnown) return@OnvoTopBar
        if (state.hasComposer) PlayMenu(currentRoom, thread.isOpen, actions)
        MoreMenu(state, thread, actions)
    }
}

@Composable
private fun Title(
    thread: ChatThreadState,
    onOpen: () -> Unit,
) {
    val person = thread.person
    val group = thread.group
    val label = if (thread.chat.isGroup) tr("inbox.group.members") else tr("shell.viewProfile")
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(onClick = onOpen, label = label)
            .heightIn(min = OnvoSize.touch)
            .semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (person != null) {
            AuthorAvatar(person, size = 38.dp, ring = AuthorRing.Story, opens = false)
        } else {
            GroupAvatar(thread.others.mapNotNull { it.avatarUrl }.take(2), size = 38.dp)
        }
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                if (person != null) {
                    AuthorName(person, Modifier.weight(1f, fill = false))
                } else {
                    Text(
                        thread.name,
                        Modifier.weight(1f, fill = false),
                        style = OnvoTheme.type.headline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (thread.isMuted) Icon(OnvoIcon.BellOff, tr("inbox.row.muted"), size = 15.dp, tint = OnvoTheme.colors.textTertiary)
            }
            Text(
                when {
                    person != null -> OnvoFormat.leftToRight("@${person.username}")
                    else -> trPlural("inbox.group.memberCount", group?.members?.size ?: 0)
                },
                style = OnvoTheme.type.caption,
                color = OnvoTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The shortest way from a chat into a game together. */
@Composable
private fun PlayMenu(
    currentRoom: String?,
    isEnabled: Boolean,
    actions: ChatHeaderActions,
) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(OnvoIcon.Games, tr("chat.play"), { isOpen = true }, enabled = isEnabled)
        OnvoMenu(
            isOpen = isOpen,
            onDismiss = { isOpen = false },
            header = tr("chat.play"),
            items =
                listOfNotNull(
                    currentRoom?.let {
                        MenuEntry(tr("chat.play.current", "name" to it), OnvoIcon.Radio, onClick = actions::inviteToCurrentRoom)
                    },
                    MenuEntry(tr("chat.play.room"), OnvoIcon.Door, onClick = actions::openRoom),
                    MenuEntry(tr("chat.play.choose"), OnvoIcon.Party, onClick = actions::inviteToGame),
                ),
        )
    }
}

@Composable
private fun MoreMenu(
    state: ChatState,
    thread: ChatThreadState,
    actions: ChatHeaderActions,
) {
    var isOpen by remember { mutableStateOf(false) }
    val person = thread.person
    val mute =
        MenuEntry(
            title = tr(if (thread.isMuted) "inbox.row.unmute" else "inbox.row.mute"),
            icon = if (thread.isMuted) OnvoIcon.Bell else OnvoIcon.BellOff,
            onClick = { actions.setMuted(!thread.isMuted) },
        )
    val theme = MenuEntry(tr("inbox.theme.title"), OnvoIcon.Palette, onClick = actions::openThemes)
    val preferences = MenuEntry(tr("settings.inboxPrefs.title"), OnvoIcon.Sliders, onClick = actions::openPreferences)
    val items =
        if (thread.chat.isGroup) {
            listOfNotNull(
                MenuEntry(tr("inbox.group.members"), OnvoIcon.People, onClick = actions::openInfo),
                MenuEntry(tr("inbox.group.add"), OnvoIcon.PersonPlus, onClick = actions::openInfo).takeIf { state.canAdd },
                theme,
                mute,
                preferences,
                MenuEntry(tr("inbox.group.leave"), OnvoIcon.SignOut, isDestructive = true, startsSection = true, onClick = actions::leave),
            )
        } else {
            listOfNotNull(
                MenuEntry(tr("shell.viewProfile"), OnvoIcon.PersonCircle, onClick = actions::openInfo),
                theme,
                // The server can only mute a chat that has messages.
                mute.takeIf { state.stage == ChatState.Stage.Ready },
                preferences,
                MenuEntry(
                    tr("inbox.row.delete"),
                    OnvoIcon.Trash,
                    isDestructive = true,
                    startsSection = true,
                    onClick = actions::deleteChat,
                ).takeIf { state.stage == ChatState.Stage.Ready },
                person?.let { MenuEntry(tr("inbox.report"), OnvoIcon.Flag, startsSection = state.stage != ChatState.Stage.Ready, onClick = actions::report) },
                person?.let {
                    if (thread.isBlocked) {
                        MenuEntry(tr("postMenu.unblock", "username" to it.username), OnvoIcon.Ban, onClick = actions::unblock)
                    } else {
                        MenuEntry(
                            tr("postMenu.block", "username" to it.username),
                            OnvoIcon.Ban,
                            isDestructive = true,
                            onClick = actions::block,
                        )
                    }
                },
            )
        }
    Box {
        IconButton(OnvoIcon.More, tr("inbox.more"), { isOpen = true })
        OnvoMenu(isOpen, { isOpen = false }, items)
    }
}
