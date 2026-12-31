package me.onvo.feature.chat.messages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlinx.coroutines.delay
import me.onvo.design.controls.pressable
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.RemoteImage
import me.onvo.design.media.artScrim
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.chats.ChatStoryCard
import me.onvo.feature.chat.themes.LocalChatLook

/**
 * Live 86x136dp story-reply preview card matching ONVO 4.0.1 `StoryAnswer.swift`.
 * Automatically transitions to the expired state once `expiresAt` passes.
 */
@Composable
internal fun StoryAnswerCard(
    story: ChatStoryCard,
    isMine: Boolean,
    onOpenStory: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var isExpired by remember(story.id, story.expiresAt) { mutableStateOf(story.expiresAt <= Clock.System.now()) }
    LaunchedEffect(story.id, story.expiresAt) {
        val remainingMs = (story.expiresAt - Clock.System.now()).inWholeMilliseconds
        if (remainingMs <= 0L) {
            isExpired = true
        } else if (remainingMs < 86_400_000L) {
            delay(remainingMs)
            isExpired = true
        }
    }
    val look = LocalChatLook.current
    val accent = look?.accent ?: OnvoTheme.colors.ring
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isMine) {
            Box(Modifier.width(3.dp).height(112.dp).background(accent.copy(alpha = 0.7f), OnvoShape.pill))
        }
        if (isExpired) {
            Row(
                Modifier
                    .background(OnvoTheme.colors.fill, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(OnvoIcon.Clock, null, size = 14.dp, tint = OnvoTheme.colors.textTertiary)
                Text(
                    tr("inbox.message.storyExpired"),
                    style = OnvoTheme.type.caption,
                    color = OnvoTheme.colors.textTertiary,
                )
            }
        } else {
            Box(
                Modifier
                    .size(width = 86.dp, height = 136.dp)
                    .clip(shape)
                    .background(OnvoTheme.colors.cardRaised)
                    .pressable(onClick = { onOpenStory(story.id) }, label = tr("inbox.message.story"), shape = shape),
            ) {
                val imageUrl = story.imageUrl
                val storyTitle = story.title
                if (!imageUrl.isNullOrBlank()) {
                    RemoteImage(imageUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().artScrim())
                }
                Column(
                    Modifier.align(Alignment.BottomStart).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (!storyTitle.isNullOrBlank()) {
                        Text(
                            storyTitle,
                            style = OnvoTheme.type.caption,
                            color = if (!imageUrl.isNullOrBlank()) Color.White else OnvoTheme.colors.text,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        tr("inbox.message.story"),
                        style = OnvoTheme.type.caption,
                        color = if (!imageUrl.isNullOrBlank()) Color.White.copy(alpha = 0.8f) else OnvoTheme.colors.textSecondary,
                        maxLines = 1,
                    )
                }
            }
        }
        if (isMine) {
            Box(Modifier.width(3.dp).height(112.dp).background(accent.copy(alpha = 0.7f), OnvoShape.pill))
        }
    }
}
