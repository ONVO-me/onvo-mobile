package me.onvo.design.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoTheme

/** A face in an [AvatarStack]. */
@Immutable
data class StackPerson(
    val id: String,
    val name: String,
    val avatarUrl: String?,
    val isGuest: Boolean = false,
)

/**
 * Overlapping faces of a room, a group or the people who liked something, with "+3" for the ones
 * that do not fit.
 *
 * @param max how many faces are drawn.
 * @param total how many people there are, when [people] holds only the first ones.
 * @param border the color behind the stack, which separates the faces.
 */
@Composable
fun AvatarStack(
    people: List<StackPerson>,
    modifier: Modifier = Modifier,
    max: Int = 3,
    total: Int = people.size,
    size: Dp = 28.dp,
    border: Color = OnvoTheme.colors.canvas,
) {
    val shown = people.take(max)
    val hidden = maxOf(total, people.size) - shown.size
    val spoken = (shown.map { it.name } + if (hidden > 0) listOf("+$hidden") else emptyList()).joinToString(", ")
    Row(
        modifier.clearAndSetSemantics { contentDescription = spoken },
        horizontalArrangement = Arrangement.spacedBy(-size * OVERLAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        shown.forEachIndexed { index, person ->
            key(person.id) {
                // The first face is on top, so it is the one that is seen in full.
                Avatar(person.avatarUrl, person.name, Modifier.zIndex((shown.size - index).toFloat()).rim(border), size, person.isGuest)
            }
        }
        if (hidden > 0) HiddenCount(hidden, size, border)
    }
}

@Composable
private fun HiddenCount(
    count: Int,
    size: Dp,
    border: Color,
) {
    Box(
        Modifier
            .capsuleRim(border)
            .background(border, OnvoShape.pill)
            .background(OnvoTheme.colors.fillPressed, OnvoShape.pill)
            .defaultMinSize(minWidth = size, minHeight = size)
            // The face before it covers the start.
            .padding(start = size * OVERLAP + 4.dp, end = size * 0.2f),
        contentAlignment = Alignment.Center,
    ) {
        val font = with(LocalDensity.current) { (size * 0.38f).toSp() }
        Text(
            // The plus stays in front of the number, also in Arabic.
            "\u2066" + (if (count > 99) "99+" else "+$count") + "\u2069",
            color = OnvoTheme.colors.textSecondary,
            maxLines = 1,
            style = OnvoTheme.type.caption.copy(fontSize = font, lineHeight = font, fontFeatureSettings = "tnum"),
        )
    }
}

/** How much of a face lies under the one before it. */
private const val OVERLAP = 0.28f

private fun Modifier.capsuleRim(color: Color): Modifier = drawBehind {
    val rim = 2.dp.toPx()
    drawRoundRect(
        color,
        topLeft = Offset(-rim, -rim),
        size = Size(size.width + 2 * rim, size.height + 2 * rim),
        cornerRadius = CornerRadius(size.height / 2 + rim),
    )
}

/** Two faces in the room of one, or people when nobody has a picture. */
@Composable
fun GroupAvatar(
    urls: List<String>,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    border: Color = OnvoTheme.colors.canvas,
) {
    Box(modifier.size(size).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        if (urls.size > 1) {
            Avatar(urls[1], "", Modifier.align(Alignment.TopEnd), size * 0.68f)
            Avatar(urls[0], "", Modifier.align(Alignment.BottomStart).rim(border), size * 0.68f)
        } else {
            Box(Modifier.size(size).background(OnvoTheme.colors.fill, CircleShape), contentAlignment = Alignment.Center) {
                Icon(OnvoIcon.People, null, isSolid = true, size = size * 0.5f, tint = OnvoTheme.colors.text)
            }
        }
    }
}
