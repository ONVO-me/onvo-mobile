package me.onvo.feature.stories.viewer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.onvo.design.components.CappedText
import me.onvo.design.controls.IconButton
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.text.relativeTime
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.stories.Story
import me.onvo.feature.stories.logic.namedButton

/** White text and icons over any picture keep an edge. */
internal val StoryTextShadow = Shadow(Color.Black.copy(alpha = 0.4f), blurRadius = 8f)

/** The bars, who shared the story and when, and the two buttons that hold it. */
@Composable
internal fun StoryHeader(
    story: Story,
    playback: StoryPlayback,
    isOwn: Boolean,
    clock: () -> Long,
    onProfile: () -> Unit,
    onPause: (Boolean) -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) = CappedText(1.35f) {
    // Larger names would push the buttons out of the picture.
    Column(
        modifier.fillMaxWidth().padding(start = OnvoSpacing.lg, end = OnvoSpacing.sm, top = OnvoSpacing.md),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        StoryProgress(playback, story.id, clock, Modifier.padding(end = OnvoSpacing.sm))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f)) { StoryAuthor(story, isOwn, onProfile) }
            val isPaused = StoryPause.Button in playback.pauses
            IconButton(
                icon = if (isPaused) OnvoIcon.Play else OnvoIcon.Pause,
                label = tr(if (isPaused) "stories.viewer.play" else "stories.viewer.pause"),
                onClick = { onPause(!isPaused) },
                size = 40.dp,
            )
            IconButton(OnvoIcon.More, tr("stories.viewer.options"), onMenu, size = 40.dp)
        }
    }
}

@Composable
private fun StoryAuthor(
    story: Story,
    isOwn: Boolean,
    onProfile: () -> Unit,
) {
    val time = relativeTime(story.createdAt)
    val name = story.user.name
    Row(
        Modifier
            .namedButton("$name, $time", action = tr("stories.viewer.profile"), onClick = onProfile)
            .heightIn(min = OnvoSize.touch),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(story.user.avatarUrl, name, size = 34.dp, isGuest = story.user.isGuest)
        Text(
            if (isOwn) tr("stories.your") else name,
            Modifier.weight(1f, fill = false).clearAndSetSemantics {},
            style = OnvoTheme.type.label.copy(shadow = StoryTextShadow),
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            time,
            Modifier.clearAndSetSemantics {},
            style = OnvoTheme.type.meta.copy(shadow = StoryTextShadow),
            color = Color.White.copy(alpha = 0.76f),
            maxLines = 1,
        )
    }
}

/** One bar for each story of this person. They fill in the direction of reading. */
@Composable
internal fun StoryProgress(
    playback: StoryPlayback,
    id: String,
    clock: () -> Long,
    modifier: Modifier = Modifier,
) {
    val series = remember(playback.order, id) { playback.seriesOf(id) }
    val place = series.indexOf(id)
    val isCurrent = id == playback.current
    var now by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(playback.run, isCurrent) {
        now = clock()
        while (isCurrent && playback.isRunning) withFrameNanos { now = clock() }
    }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.fillMaxWidth().height(3.dp)) {
        val gap = (if (series.size > 10) 2.dp else 4.dp).toPx()
        val width = (size.width - gap * (series.size - 1)) / series.size
        val corner = CornerRadius(size.height / 2)
        for (index in series.indices) {
            val start = index * (width + gap)
            val left = if (isRtl) size.width - start - width else start
            drawRoundRect(Color.White.copy(alpha = 0.33f), Offset(left, 0f), Size(width, size.height), corner)
            val filled =
                when {
                    index < place -> 1f
                    index == place && isCurrent -> playback.progress(now)
                    else -> 0f
                }
            if (filled <= 0f) continue
            val shown = maxOf(size.height, width * filled)
            drawRoundRect(Color.White, Offset(if (isRtl) left + width - shown else left, 0f), Size(shown, size.height), corner)
        }
    }
}
