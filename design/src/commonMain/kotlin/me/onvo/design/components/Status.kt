package me.onvo.design.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import me.onvo.core.format.OnvoFormat
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.theme.OnvoColors
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSpacing
import me.onvo.design.theme.OnvoTheme

enum class PillSurface {
    /** Icon and text only, for a line of facts under a title. */
    Plain,
    Fill,

    /** A dark capsule that stays readable over any cover. */
    OnArt,
}

/** One short fact with an icon: "1–8 players", "43 plays", "5/8". */
@Composable
fun FactPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: OnvoIcon? = null,
    surface: PillSurface = PillSurface.Fill,
) {
    val colors = OnvoTheme.colors
    val type = OnvoTheme.type
    val ink = if (surface == PillSurface.OnArt) Color.White else colors.text
    val style = if (surface == PillSurface.Plain) type.meta else type.caption.copy(fontWeight = FontWeight.SemiBold)
    val back =
        when (surface) {
            PillSurface.Plain -> Modifier
            PillSurface.Fill -> Modifier.pill(colors.fill)
            PillSurface.OnArt -> Modifier.pill(artScrim)
        }
    Row(modifier.then(back), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, Modifier.alpha(0.8f), isSolid = true, size = 15.dp.besideText(), tint = ink)
        Label(text, style = style.tabular(), color = ink)
    }
}

private val artScrim = Color.Black.copy(alpha = 0.62f)

private fun Modifier.pill(surface: Color): Modifier =
    clip(OnvoShape.pill).background(surface).heightIn(min = 26.dp).padding(horizontal = 10.dp, vertical = 4.dp)

/** The state of a game, a room or an invitation. */
enum class StatusKind(
    internal val key: String,
) {
    Draft("draft"),
    InReview("inReview"),
    ChangesRequested("changesRequested"),
    Approved("approved"),
    Live("live"),
    Unpublished("unpublished"),
    New("new"),
    Full("full"),
    Closed("closed"),
    Ended("ended"),
    Expired("expired"),
    Pending("pending"),
}

/** [isOnArt] is for a chip that sits on a cover. */
@Composable
fun StatusChip(
    kind: StatusKind,
    modifier: Modifier = Modifier,
    isOnArt: Boolean = false,
) {
    val colors = OnvoTheme.colors
    val (ink, surface) = kind.colors(colors, isOnArt)
    Row(
        modifier.pill(surface),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        if (kind == StatusKind.Live) LiveDot(color = if (isOnArt) OnvoColors.Lemon else colors.ring)
        Label(
            tr("ui.status.${kind.key}"),
            style = OnvoTheme.type.caption.copy(fontWeight = FontWeight.SemiBold),
            color = ink,
            maxLines = if (isLargeText()) 2 else 1,
        )
    }
}

private fun StatusKind.colors(
    colors: OnvoColors,
    isOnArt: Boolean,
): Pair<Color, Color> = when {
    this == StatusKind.New -> colors.onAction to colors.action
    isOnArt -> Color.White to artScrim
    this == StatusKind.Live || this == StatusKind.Approved -> colors.accent to colors.accentSoft
    this == StatusKind.InReview || this == StatusKind.Pending -> colors.warning to colors.warning.copy(alpha = 0.14f)
    this == StatusKind.ChangesRequested -> colors.danger to colors.dangerSoft
    else -> colors.textSecondary to colors.fill
}

/** A dot that breathes while something is happening right now. It holds still when the system asks for that. */
@Composable
fun LiveDot(
    modifier: Modifier = Modifier,
    color: Color = OnvoTheme.colors.ring,
    size: Dp = 7.dp,
) {
    val lifecycleState = LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (OnvoTheme.motion.isReduced || !lifecycleState.value.isAtLeast(Lifecycle.State.STARTED)) {
        Spacer(modifier.size(size).drawBehind { dot(color, 0.6f) })
        return
    }
    val breath =
        rememberInfiniteTransition().animateFloat(
            0f,
            1f,
            infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        )
    Spacer(modifier.size(size).drawBehind { dot(color, breath.value) })
}

private fun DrawScope.dot(
    color: Color,
    breath: Float,
) {
    val radius = size.minDimension / 2
    drawCircle(color, radius * (1.2f + 0.9f * breath), alpha = 0.42f - 0.30f * breath)
    drawCircle(color, radius)
}

/** Taken and free seats of a room. Small rooms show one dot per seat. */
@Composable
fun SeatMeter(
    used: Int,
    total: Int,
    modifier: Modifier = Modifier,
    showsText: Boolean = true,
) {
    val colors = OnvoTheme.colors
    val seats = total.coerceAtLeast(0)
    val taken = used.coerceIn(0, seats)
    val label = tr("ui.seats", "used" to taken, "total" to seats)
    // A full room is not something to act on, so it loses the live color.
    val color = if (taken == seats) colors.textTertiary else colors.ring
    Row(
        modifier.clearAndSetSemantics { contentDescription = label },
        Arrangement.spacedBy(OnvoSpacing.sm),
        Alignment.CenterVertically,
    ) {
        if (seats <= 8) SeatDots(taken, seats, color) else SeatBar(taken / seats.toFloat(), color)
        if (showsText) {
            // A fraction reads used/total in both writing directions.
            Label(
                OnvoFormat.leftToRight("$taken/$seats"),
                style =
                    OnvoTheme.type.caption
                        .copy(fontWeight = FontWeight.SemiBold)
                        .tabular(),
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun SeatDots(
    used: Int,
    total: Int,
    color: Color,
) {
    val empty = OnvoTheme.colors.fillPressed
    if (total == 0) return
    Spacer(
        Modifier.size(11.dp * total - 3.dp, 8.dp).drawBehind {
            val radius = size.height / 2
            for (seat in 0 until total) {
                val x = radius + seat * 11.dp.toPx()
                val center = Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - x else x, radius)
                drawCircle(if (seat < used) color else empty, radius, center)
            }
        },
    )
}

@Composable
private fun SeatBar(
    share: Float,
    color: Color,
) {
    val empty = OnvoTheme.colors.fillPressed
    val filled by animateFloatAsState(share, OnvoTheme.motion.control())
    Spacer(
        Modifier.size(72.dp, 6.dp).drawBehind {
            val corner = CornerRadius(size.height / 2)
            drawRoundRect(empty, cornerRadius = corner)
            val width = size.width * filled
            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
            drawRoundRect(color, Offset(x, 0f), Size(width, size.height), corner)
        },
    )
}
