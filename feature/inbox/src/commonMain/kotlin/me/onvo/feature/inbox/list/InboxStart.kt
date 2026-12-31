package me.onvo.feature.inbox.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import me.onvo.design.brand.OnvoMark
import me.onvo.design.components.EmptyArt
import me.onvo.design.components.EmptyState
import me.onvo.design.controls.ButtonKind
import me.onvo.design.controls.ButtonSize
import me.onvo.design.controls.OnvoButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.InboxFilter
import me.onvo.domain.people.Author

/** What the empty places of the inbox lead to. */
data class InboxDoors(
    val onWrite: () -> Unit = {},
    val onNewGroup: () -> Unit = {},
    val onShareLink: () -> Unit = {},
    val onCopyLink: () -> Unit = {},
    val onProfile: () -> Unit = {},
    val onShareGame: () -> Unit = {},
)

/** What a chip says before there is anything to list, and the way to change that. */
@Composable
internal fun InboxStart(
    filter: InboxFilter,
    viewer: Author?,
    doors: InboxDoors,
) {
    val modifier = Modifier.padding(top = OnvoSpacing.xxl)
    when (filter) {
        InboxFilter.All -> FirstConversation(viewer, doors)
        InboxFilter.Chats ->
            EmptyState(art = EmptyArt.Inbox, title = tr("inbox.start.title"), modifier = modifier) {
                OnvoButton(tr("inbox.list.new"), doors.onWrite, icon = OnvoIcon.Compose)
            }
        InboxFilter.Requests ->
            EmptyState(
                art = EmptyArt.Inbox,
                title = tr("inbox.filter.requests"),
                message = tr("inbox.start.requests"),
                modifier = modifier,
            )
        InboxFilter.Groups ->
            EmptyState(art = EmptyArt.People, title = tr("inbox.filter.groups"), message = tr("inbox.start.groups"), modifier = modifier) {
                OnvoButton(tr("inbox.list.newGroup"), doors.onNewGroup, icon = OnvoIcon.PersonPlus)
            }
        InboxFilter.Games ->
            EmptyState(art = EmptyArt.Games, title = tr("inbox.filter.gamesLong"), message = tr("inbox.start.games"), modifier = modifier) {
                OnvoButton(tr("inbox.composer.attach"), doors.onShareGame, icon = OnvoIcon.Games)
            }
        InboxFilter.Anonymous ->
            EmptyState(
                icon = OnvoIcon.Incognito,
                title = tr("inbox.filter.anonymous"),
                message = tr("inbox.start.anonymous"),
                modifier = modifier,
            ) {
                OnvoButton(tr("inbox.link.share"), doors.onShareLink, icon = OnvoIcon.Link)
            }
    }
}

/** The whole inbox is empty: you, somebody without a name, and ONVO between you. */
@Composable
private fun FirstConversation(
    viewer: Author?,
    doors: InboxDoors,
) {
    val colors = OnvoTheme.colors
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 380.dp).padding(horizontal = OnvoSpacing.xl, vertical = OnvoSpacing.xxl),
            verticalArrangement = Arrangement.spacedBy(OnvoSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (LocalDensity.current.fontScale < 1.6f) Faces(viewer)
            Column(verticalArrangement = Arrangement.spacedBy(OnvoSpacing.sm), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    tr("inbox.start.title"),
                    Modifier.semantics { heading() },
                    style = OnvoTheme.type.largeTitle.copy(fontSize = OnvoTheme.type.title2.fontSize * 1.2f),
                    textAlign = TextAlign.Center,
                )
                Text(tr("inbox.start.text"), style = OnvoTheme.type.callout, color = colors.textSecondary, textAlign = TextAlign.Center)
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                OnvoButton(tr("inbox.list.new"), doors.onWrite, icon = OnvoIcon.Compose, size = ButtonSize.Large, fullWidth = true)
                OnvoButton(
                    tr("inbox.start.copyLink"),
                    doors.onCopyLink,
                    icon = OnvoIcon.Link,
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Large,
                    fullWidth = true,
                )
                if (!viewer?.username.isNullOrEmpty()) {
                    OnvoButton(tr("inbox.start.viewProfile"), doors.onProfile, kind = ButtonKind.Plain)
                }
            }
        }
    }
}

@Composable
private fun Faces(viewer: Author?) {
    val colors = OnvoTheme.colors
    Row(
        Modifier.clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy((-18).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CutOut(80.dp) { Avatar(viewer?.avatarUrlLarge ?: viewer?.avatarUrl, viewer?.name.orEmpty(), size = 72.dp) }
        CutOut(100.dp, Modifier.zIndex(1f)) {
            Box(Modifier.size(92.dp).clip(CircleShape).background(colors.action), contentAlignment = Alignment.Center) {
                OnvoMark(height = 34.dp, tint = colors.onAction)
            }
        }
        CutOut(80.dp) { Avatar(null, "", size = 72.dp, isGuest = true) }
    }
}

/** A gap in the color of the page around a face that lies over another. */
@Composable
private fun CutOut(
    size: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier.size(size).background(OnvoTheme.colors.canvas, CircleShape), contentAlignment = Alignment.Center) { content() }
}
