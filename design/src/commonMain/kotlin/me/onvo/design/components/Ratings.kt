package me.onvo.design.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.collections.immutable.ImmutableList
import me.onvo.core.format.OnvoFormat
import me.onvo.design.haptics.rememberHaptics
import me.onvo.design.icons.Icon
import me.onvo.design.icons.OnvoIcon
import me.onvo.design.icons.vector
import me.onvo.design.text.Label
import me.onvo.design.text.tabular
import me.onvo.design.text.tr
import me.onvo.design.text.trPlural
import me.onvo.design.theme.OnvoShape
import me.onvo.design.theme.OnvoSize
import me.onvo.design.theme.OnvoTheme

/** Five stars filled to a value, for showing a rating. */
@Composable
fun RatingStars(
    value: Double,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
) {
    val colors = OnvoTheme.colors
    val star = rememberVectorPainter(remember { OnvoIcon.Star.vector(isSolid = true) })
    // The same rounding as the printed number, so the two never disagree.
    val average = OnvoFormat.average(value.coerceIn(0.0, 5.0))
    val filled = average.toFloat()
    val label = tr("ui.rating.value", "average" to average)
    Spacer(
        modifier
            .clearAndSetSemantics { contentDescription = label }
            .size(size * (5 + 4 * STAR_GAP), size)
            .drawBehind {
                val side = this.size.height
                val step = side * (1 + STAR_GAP)
                val isRtl = layoutDirection == LayoutDirection.Rtl
                for (index in 0 until 5) {
                    // In Arabic the first star is on the right, and a half star fills from there.
                    val x = if (isRtl) this.size.width - side - step * index else step * index
                    val share = (filled - index).coerceIn(0f, 1f) * side
                    translate(x) {
                        with(star) { draw(Size(side, side), colorFilter = ColorFilter.tint(colors.fillPressed)) }
                        if (share > 0f) {
                            clipRect(if (isRtl) side - share else 0f, 0f, if (isRtl) side else share, side) {
                                with(star) { draw(Size(side, side), colorFilter = ColorFilter.tint(colors.star)) }
                            }
                        }
                    }
                }
            },
    )
}

private const val STAR_GAP = 0.14f

/** One star and a number, for cards and lines of facts: ★ 4.7. [count] is how many people rated, in brackets. */
@Composable
fun RatingLabel(
    average: Double,
    modifier: Modifier = Modifier,
    count: Int? = null,
) {
    val colors = OnvoTheme.colors
    val type = OnvoTheme.type
    val number = OnvoFormat.average(average)
    val spoken =
        listOfNotNull(
            tr("ui.rating.value", "average" to number),
            count?.let { trPlural("ui.rating.count", it) },
        ).joinToString(", ")
    Row(
        modifier.clearAndSetSemantics { contentDescription = spoken },
        Arrangement.spacedBy(4.dp),
        Alignment.CenterVertically,
    ) {
        Icon(OnvoIcon.Star, null, isSolid = true, size = 15.dp.besideText(), tint = colors.star)
        Label(number, style = type.meta.copy(fontWeight = FontWeight.SemiBold).tabular(), color = colors.text)
        if (count != null) {
            Label(OnvoFormat.leftToRight("(${OnvoFormat.compact(count)})"), style = type.meta.tabular(), color = colors.textSecondary)
        }
    }
}

/**
 * Stars to rate with. Tap one, or slide across them. Tapping the current rating clears it, which
 * calls [onRate] with null. Nothing is sent before the finger lifts.
 */
@Composable
fun RatingInput(
    rating: Int?,
    onRate: (Int?) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    enabled: Boolean = true,
) {
    val haptics = rememberHaptics()
    val direction = LocalLayoutDirection.current
    val own = rating ?: 0
    var preview by remember { mutableStateOf<Int?>(null) }
    val shown = preview ?: own
    val current by rememberUpdatedState(own)
    val rate by rememberUpdatedState(onRate)
    val label = tr("ui.rating.yours")
    val state = if (own > 0) trPlural("ui.rating.stars", own) else tr("ui.rating.none")
    Row(
        modifier
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .clearAndSetSemantics {
                contentDescription = label
                stateDescription = state
                progressBarRangeInfo = ProgressBarRangeInfo(own.toFloat(), 0f..5f, 4)
                if (enabled) {
                    setProgress { wanted ->
                        val stars = wanted.roundToInt().coerceIn(0, 5)
                        if (stars != own) onRate(stars.takeIf { it > 0 })
                        stars != own
                    }
                } else {
                    disabled()
                }
            }.pointerInput(enabled, direction) {
                if (!enabled) return@pointerInput
                detectTapGestures { place ->
                    val star = starAt(place.x, this.size.width, direction)
                    haptics.tap()
                    rate(star.takeIf { it != current })
                }
            }.pointerInput(enabled, direction) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragCancel = { preview = null },
                    onDragEnd = {
                        val star = preview
                        preview = null
                        if (star != null && star != current) rate(star)
                    },
                ) { change, _ ->
                    change.consume()
                    val star = starAt(change.position.x, this.size.width, direction)
                    if (star != preview) haptics.select()
                    preview = star
                }
            },
    ) {
        for (star in 1..5) StarMark(star <= shown, isTouched = preview == star, size)
    }
}

private fun starAt(
    x: Float,
    width: Int,
    direction: LayoutDirection,
): Int {
    val distance = if (direction == LayoutDirection.Rtl) width - x else x
    return (distance / (width / 5f)).toInt().coerceIn(0, 4) + 1
}

@Composable
private fun StarMark(
    isOn: Boolean,
    isTouched: Boolean,
    size: Dp,
) {
    val colors = OnvoTheme.colors
    val scale by animateFloatAsState(if (isTouched && !OnvoTheme.motion.isReduced) 1.18f else 1f, OnvoTheme.motion.control())
    Box(
        Modifier.size(maxOf(size + 10.dp, OnvoSize.touch), maxOf(size, OnvoSize.touch)).graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
        Alignment.Center,
    ) { Icon(OnvoIcon.Star, null, isSolid = isOn, size = size, tint = if (isOn) colors.star else colors.textTertiary) }
}

/** How the ratings are spread. [distribution] holds the counts from 5 stars down to 1, as the server sends it. */
@Composable
fun RatingBars(
    distribution: ImmutableList<Int>,
    modifier: Modifier = Modifier,
) {
    val counts = distribution.take(5)
    val total = counts.sum().coerceAtLeast(1)
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(7.dp)) {
        counts.forEachIndexed { index, count -> RatingBar(5 - index, count, count / total.toFloat()) }
    }
}

@Composable
private fun RatingBar(
    stars: Int,
    count: Int,
    share: Float,
) {
    val colors = OnvoTheme.colors
    val label = trPlural("ui.rating.stars", stars)
    val state = trPlural("ui.rating.count", count)
    val filled by animateFloatAsState(share, OnvoTheme.motion.layout())
    Row(
        Modifier.clearAndSetSemantics {
            contentDescription = label
            stateDescription = state
        },
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Label("$stars", Modifier.widthIn(min = 10.dp), OnvoTheme.type.caption.tabular(), colors.textSecondary)
        Spacer(
            Modifier.weight(1f).height(5.dp).clip(OnvoShape.pill).background(colors.fillPressed).drawBehind {
                if (count == 0) return@drawBehind
                // Even one rating among thousands leaves a visible mark.
                val width = (size.width * filled).coerceAtLeast(size.height)
                val x = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                drawRoundRect(colors.text, Offset(x, 0f), Size(width, size.height), CornerRadius(size.height / 2))
            },
        )
    }
}
