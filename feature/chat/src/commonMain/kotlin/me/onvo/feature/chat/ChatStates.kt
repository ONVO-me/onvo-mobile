package me.onvo.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import me.onvo.design.components.SkeletonBox
import me.onvo.design.components.skeleton
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.glass.glass
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.media.AvatarStack
import me.onvo.design.media.StackPerson
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoRadius
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatLock
import me.onvo.domain.chats.ChatThreadState
import me.onvo.domain.people.Author
import me.onvo.shared.people.AuthorName
import me.onvo.shared.people.FollowButton
import me.onvo.shared.people.FollowStyle
import me.onvo.shared.people.rememberPeopleActions

/** The shape of a conversation while it loads. */
@Composable
internal fun ChatSkeleton(
    padding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .widthIn(max = ChatLayout.column)
                .fillMaxWidth()
                .padding(OnvoSpacing.page)
                .skeleton(),
        ) {
            for ((isMine, width, lines) in shapes) {
                Box(
                    Modifier.fillMaxWidth().padding(top = if (lines > 0) ChatLayout.gap else ChatLayout.run),
                    contentAlignment = if (isMine) Alignment.CenterEnd else Alignment.CenterStart,
                ) {
                    SkeletonBox(
                        Modifier
                            .padding(start = if (isMine) 0.dp else ChatLayout.face + OnvoSpacing.sm)
                            .width(width.dp)
                            .height(if (lines > 1) 62.dp else 40.dp),
                        radius = OnvoRadius.bubble,
                    )
                }
            }
        }
    }
}

/** Whose, how wide, how many lines. 0 lines continues the run above with one line. */
private val shapes =
    listOf(
        Triple(false, 210, 1),
        Triple(false, 150, 0),
        Triple(true, 180, 1),
        Triple(false, 240, 2),
        Triple(true, 120, 1),
        Triple(true, 220, 0),
        Triple(false, 170, 1),
    )

/** The start of a chat: who it is with, and who can read it. */
@Composable
internal fun ChatIntro(
    thread: ChatThreadState,
    modifier: Modifier = Modifier,
) {
    val colors = OnvoTheme.colors
    val isDirect = !thread.chat.isGroup
    Column(
        modifier.fillMaxWidth().padding(OnvoSpacing.xl).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm),
    ) {
        val person = thread.person
        val group = thread.group
        if (person != null) {
            Avatar(person.avatarUrlLarge ?: person.avatarUrl, person.name, size = 88.dp, fallbackUrl = person.avatarUrl)
            AuthorName(person, Modifier.padding(top = OnvoSpacing.xs), OnvoTheme.type.title2, wraps = true)
        } else if (group != null) {
            AvatarStack(group.members.map { StackPerson(it.id, it.name, it.avatarUrl) }, max = 4, size = 56.dp)
            Text(
                group.name,
                Modifier.padding(top = OnvoSpacing.xs),
                style = OnvoTheme.type.title2,
                textAlign = TextAlign.Center,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(OnvoIcon.Lock, null, size = 15.dp, tint = colors.textSecondary)
            Text(
                tr(if (isDirect) "inbox.chat.private" else "inbox.group.private"),
                style = OnvoTheme.type.meta,
                color = colors.textSecondary,
            )
        }
        if (thread.lines.isEmpty()) {
            Text(
                tr(if (isDirect) "inbox.chat.startDirect" else "inbox.chat.startGroup"),
                Modifier.widthIn(max = 320.dp),
                style = OnvoTheme.type.callout,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** Nothing was written yet: who is here, and a few words to begin with. A tap only fills the field. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmptyChat(
    thread: ChatThreadState,
    padding: PaddingValues,
    onIdea: (String) -> Unit,
    onGame: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(padding)
            .padding(horizontal = OnvoSpacing.page),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ChatIntro(thread)
        if (!thread.isOpen) return@Column
        val ideas =
            if (thread.chat.isGroup) {
                listOf("chat.idea.tonight", "chat.idea.favorite", "chat.idea.hello.group")
            } else {
                listOf("chat.idea.hello", "chat.idea.play", "chat.idea.playing")
            }
        FlowRow(
            Modifier.widthIn(max = 420.dp),
            horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
        ) {
            for (key in ideas) {
                val words = tr(key)
                OnvoButton(words, { onIdea(words) }, kind = ButtonKind.Secondary, size = ButtonSize.Small)
            }
            OnvoButton(tr("chat.idea.game"), onGame, icon = OnvoIcon.Games, kind = ButtonKind.Secondary, size = ButtonSize.Small)
        }
    }
}

/** What stands in the place of the composer when nobody can write here, with the way out if there is one. */
@Composable
internal fun ChatLockBar(
    lock: ChatLock,
    person: Author?,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val people = rememberPeopleActions()
    Column(
        modifier.fillMaxWidth().glass(shape = OnvoShape.card).padding(OnvoSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(OnvoSpacing.md),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Icon(OnvoIcon.Lock, null, size = 18.dp, tint = OnvoTheme.colors.textSecondary)
            Text(lock.text(), Modifier.weight(1f, fill = false), style = OnvoTheme.type.meta, color = OnvoTheme.colors.textSecondary)
        }
        when (lock) {
            is ChatLock.Alone ->
                if (lock.canAdd) {
                    OnvoButton(tr("inbox.group.add"), onAdd, icon = OnvoIcon.PersonPlus, kind = ButtonKind.Secondary)
                }
            ChatLock.Blocked ->
                if (person != null) {
                    OnvoButton(tr("profile.unblock"), { people.setBlocked(person, false) }, kind = ButtonKind.Secondary)
                }
            ChatLock.MustFollow -> if (person != null) FollowButton(person, style = FollowStyle.Profile)
            ChatLock.MustBeFollowed, ChatLock.Closed -> Unit
        }
    }
}

@Composable
private fun ChatLock.text(): String = tr(
    when (this) {
        is ChatLock.Alone -> "inbox.chat.lockedGroup"
        ChatLock.Blocked -> "inbox.chat.lockedBlocked"
        ChatLock.MustFollow -> "inbox.chat.lockedFollow"
        ChatLock.MustBeFollowed -> "inbox.chat.lockedFollowing"
        ChatLock.Closed -> "inbox.chat.lockedOther"
    },
)
