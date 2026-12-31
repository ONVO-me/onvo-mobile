package me.onvo.feature.stories.row

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.media.Avatar
import me.onvo.design.media.StoryRingState
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoMotion
import me.onvo.design.theme.OnvoTheme
import me.onvo.domain.games.GameRef
import me.onvo.domain.games.GameShareKind
import me.onvo.domain.people.Author
import me.onvo.domain.stories.StoryPerson

/** A face with the ring of its stories, and a mark when there is a game in them. */
@Composable
internal fun StoryRingFace(
    user: Author,
    ring: StoryRingState,
    modifier: Modifier = Modifier,
    game: GameRef? = null,
    size: Dp = 72.dp,
    /** From 0 to 1 while the own story is on its way. Null when nothing is. */
    progress: Float? = null,
) {
    Box(modifier) {
        Avatar(
            url = user.avatarUrlLarge ?: user.avatarUrl,
            name = user.name,
            size = size,
            isBusiness = user.isBusiness,
            ring = if (progress == null) ring else StoryRingState.Seen,
            fallbackUrl = user.avatarUrl,
        )
        when {
            progress != null -> UploadRing(progress, size)
            game != null -> GameMark(game.isRoom, ring == StoryRingState.Seen, size * 0.32f)
        }
    }
}

private val GameRef.isRoom: Boolean get() = kind == GameShareKind.Room

/** How far the own story is. */
@Composable
private fun UploadRing(
    progress: Float,
    size: Dp,
) {
    // Something is there from the start: the first bytes take the longest.
    val shown by animateFloatAsState(progress.coerceIn(0.05f, 1f), OnvoMotion.layout())
    val color = OnvoTheme.colors.ring
    Canvas(Modifier.size(size)) {
        val line = 3.dp.toPx()
        drawArc(
            color,
            startAngle = -90f,
            sweepAngle = 360f * shown,
            useCenter = false,
            topLeft = Offset(line / 2, line / 2),
            size = Size(this.size.width - line, this.size.height - line),
            style = Stroke(line, cap = StrokeCap.Round),
        )
    }
}

/** A game waits in the stories. A room that is open now has the sign of people. */
@Composable
private fun BoxScope.GameMark(
    isRoom: Boolean,
    isSeen: Boolean,
    size: Dp,
) {
    Box(
        Modifier
            .align(Alignment.BottomEnd)
            .background(OnvoTheme.colors.canvas, CircleShape)
            .padding(3.dp)
            .size(size)
            .background(if (isSeen) Color(0xFF202020) else OnvoTheme.colors.action, CircleShape),
        Alignment.Center,
    ) {
        Icon(
            if (isRoom) OnvoIcon.People else OnvoIcon.Games,
            null,
            isSolid = true,
            size = size * 0.62f,
            tint = if (isSeen) Color.White else OnvoTheme.colors.onAction,
        )
    }
}

/** What TalkBack says about a ring, because colors and marks say nothing there. */
@Composable
internal fun spokenRing(
    person: StoryPerson,
    isOwn: Boolean,
    isMuted: Boolean = false,
): String = buildList {
    if (!isOwn) add(tr(if (person.isSeen) "stories.row.a11y.seen" else "stories.row.a11y.unseen"))
    if (isMuted) add(tr("stories.mute.state"))
    when (person.game?.kind) {
        GameShareKind.Game -> add(tr("stories.row.a11y.game"))
        GameShareKind.Invite -> add(tr("stories.row.a11y.invite"))
        GameShareKind.Room -> add(tr("stories.row.a11y.room"))
        null -> Unit
    }
}.joinToString(", ")
